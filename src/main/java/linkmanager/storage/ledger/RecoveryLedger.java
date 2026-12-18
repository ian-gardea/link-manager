package linkmanager.storage.ledger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.UUID;
import static linkmanager.storage.ledger.SaveLedger.hash;

/** Durable capture publication and retirement under the same SQLite gate as Save. */
public final class RecoveryLedger {
    private final SaveLedger ledger;

    /** One program directory is one recovery origin. */
    public RecoveryLedger(Path program) {
        ledger = new SaveLedger(program, program.resolve("session.xml"));
    }

    /** Add recovery tables without rewriting Phase 2 transactions or interrupted images. */
    static void migrate(Statement sql) throws SQLException {
        sql.execute("CREATE TABLE origin (id TEXT PRIMARY KEY)");
        sql.execute("INSERT INTO origin VALUES(lower(hex(randomblob(16))))");
        sql.execute("CREATE TABLE generations (generation TEXT PRIMARY KEY, owner TEXT NOT NULL,"
                + " source TEXT NOT NULL, identity TEXT NOT NULL, base BLOB NOT NULL, model BLOB NOT NULL,"
                + " saved INTEGER NOT NULL DEFAULT 0, seen INTEGER NOT NULL DEFAULT 0)");
        sql.execute("CREATE TABLE captures (sequence INTEGER PRIMARY KEY AUTOINCREMENT, id TEXT UNIQUE,"
                + " generation TEXT UNIQUE, revision INTEGER, published INTEGER, size INTEGER,"
                + " snapshot BLOB NOT NULL, digest BLOB NOT NULL, model BLOB NOT NULL)");
        sql.execute("PRAGMA user_version=2");
    }

    /** Compare XML produced by our serializer without its per-serialization random commit UUID. */
    private static byte[] model(byte[] generated) {
        String xml = new String(generated, StandardCharsets.UTF_8);
        return hash(xml.replaceFirst("commitId=\"[0-9a-f-]{36}\"", "").getBytes(StandardCharsets.UTF_8));
    }

    /** Bind a fresh generation to an exclusively owned source and its confirmed baseline. */
    public void register(String owner, String generation, Path path, String identity,
            byte[] saved, byte[] encoded) throws IOException {
        byte[] base = hash(saved);
        byte[] content = model(encoded);
        ledger.execute(db -> {
            try (PreparedStatement insert = db.prepareStatement(
                    "INSERT INTO generations(generation,owner,source,identity,base,model) VALUES(?,?,?,?,?,?)")) {
                insert.setString(1, generation);
                insert.setString(2, owner);
                insert.setString(3, path.toAbsolutePath().toString());
                insert.setString(4, identity);
                insert.setBytes(5, base);
                insert.setBytes(6, content);
                insert.executeUpdate();
            }
            return null;
        });
    }

    /** Absence of the generation permanently rejects delayed workers for that UUID. */
    public void discard(String generation) throws IOException {
        ledger.execute(db -> {
            remove(db, generation);
            try (PreparedStatement delete = db.prepareStatement("DELETE FROM generations WHERE generation=?")) {
                delete.setString(1, generation);
                delete.executeUpdate();
            }
            return null;
        });
    }

    private static void remove(Connection db, String generation) throws SQLException {
        try (PreparedStatement delete = db.prepareStatement("DELETE FROM captures WHERE generation=?")) {
            delete.setString(1, generation);
            delete.executeUpdate();
        }
    }

    /** Advance the baseline and retire only covered or now-clean images in the commit decision. */
    static void committed(Connection db, SaveLedger.Entry saved) throws SQLException {
        byte[] content = model(saved.after);
        try (PreparedStatement update = db.prepareStatement(
                "UPDATE generations SET saved=?,base=?,model=? WHERE generation=?")) {
            update.setLong(1, saved.revision);
            update.setBytes(2, hash(saved.after));
            update.setBytes(3, content);
            update.setString(4, saved.generation);
            update.executeUpdate();
        }
        try (PreparedStatement retire = db.prepareStatement(
                "DELETE FROM captures WHERE generation=? AND (revision<=? OR model=?)")) {
            retire.setString(1, saved.generation);
            retire.setLong(2, saved.revision);
            retire.setBytes(3, content);
            retire.executeUpdate();
        }
    }

    /** Use the latest eligible image on restart. Legacy transactions retain the Phase 2 handoff. */
    static boolean interrupted(Connection db, SaveLedger.Entry entry) throws SQLException {
        return publish(db, entry.generation, entry.revision, entry.after, hash(entry.after), model(entry.after));
    }

    /** Publish only a completely validated staged image. Replacement is a single SQLite decision. */
    public void publish(String generation, long revision, byte[] image) throws IOException {
        byte[] digest = hash(image);
        byte[] content = model(image);
        ledger.execute(db -> publish(db, generation, revision, image, digest, content));
    }

    private static boolean publish(Connection db, String generation, long revision, byte[] image,
            byte[] digest, byte[] content) throws SQLException {
        boolean clean;
        try (PreparedStatement query = db.prepareStatement(
                "SELECT saved,seen,model FROM generations WHERE generation=?")) {
            query.setString(1, generation);
            try (ResultSet row = query.executeQuery()) {
                if (!row.next()) {
                    return false;
                }
                if (revision <= row.getLong(1) || revision < row.getLong(2)) {
                    return true;
                }
                clean = Arrays.equals(content, row.getBytes(3));
            }
        }
        try (PreparedStatement update = db.prepareStatement("UPDATE generations SET seen=? WHERE generation=?")) {
            update.setLong(1, revision);
            update.setString(2, generation);
            update.executeUpdate();
        }
        remove(db, generation);
        if (!clean) {
            try (PreparedStatement insert = db.prepareStatement(
                    "INSERT INTO captures(id,generation,revision,published,size,snapshot,digest,model)"
                            + " VALUES(?,?,?,?,?,?,?,?)")) {
                insert.setString(1, UUID.randomUUID().toString());
                insert.setString(2, generation);
                insert.setLong(3, revision);
                insert.setLong(4, System.currentTimeMillis());
                insert.setInt(5, image.length);
                insert.setBytes(6, image);
                insert.setBytes(7, digest);
                insert.setBytes(8, content);
                insert.executeUpdate();
            }
        }
        return true;
    }

    /** Owner and capture identifiers are hints only until the lease and row are rechecked. */
    public static final class Candidate {
        public final String owner;
        public final String id;

        private Candidate(String owner, String id) {
            this.owner = owner;
            this.id = id;
        }
    }

    /** Pending transactions must reconcile before their associated recovery data is offered. */
    private static final String ELIGIBLE = " FROM captures c JOIN generations g USING(generation)"
            + " CROSS JOIN origin o WHERE c.revision>g.saved AND c.revision=g.seen"
            + " AND NOT EXISTS (SELECT 1 FROM saves s WHERE s.generation=g.generation)";

    /** Newest first. Callers must acquire the corresponding owner lease outside SQLite. */
    public java.util.List<Candidate> candidates() throws IOException {
        return ledger.execute(db -> {
            java.util.List<Candidate> result = new java.util.ArrayList<>();
            try (Statement sql = db.createStatement(); ResultSet rows = sql.executeQuery(
                    "SELECT g.owner,c.id" + ELIGIBLE + " ORDER BY c.sequence DESC,c.id")) {
                while (rows.next()) {
                    result.add(new Candidate(rows.getString(1), rows.getString(2)));
                }
            }
            return result;
        });
    }

    /** Detached recovery record. The consumer must still validate XML before presenting it. */
    public static final class Image {
        public final String origin, owner, generation, id, source, identity;
        public final long revision, published;
        public final byte[] base, xml;

        private Image(ResultSet row) throws SQLException, IOException {
            origin = row.getString("origin");
            owner = row.getString("owner");
            generation = row.getString("generation");
            id = row.getString("id");
            source = row.getString("source");
            identity = row.getString("identity");
            revision = row.getLong("revision");
            published = row.getLong("published");
            base = row.getBytes("base");
            xml = row.getBytes("snapshot");
            if (xml.length != row.getInt("size") || base.length != 32 || revision <= 0
                    || !Arrays.equals(hash(xml), row.getBytes("digest"))
                    || !Arrays.equals(model(xml), row.getBytes("model"))) {
                throw new IOException("Invalid recovery snapshot " + id);
            }
        }
    }

    /** Recheck the exact publication after claiming its owner. Null means it was superseded. */
    public Image read(Candidate candidate) throws IOException {
        return ledger.execute(db -> {
            try (PreparedStatement query = db.prepareStatement(
                    "SELECT c.*,g.owner,g.source,g.identity,g.base,o.id AS origin" + ELIGIBLE
                            + " AND g.owner=? AND c.id=?")) {
                query.setString(1, candidate.owner);
                query.setString(2, candidate.id);
                try (ResultSet row = query.executeQuery()) {
                    return row.next() ? new Image(row) : null;
                }
            }
        });
    }
}

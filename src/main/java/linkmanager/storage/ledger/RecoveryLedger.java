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
    private final Path program;

    /** One program directory is one recovery origin. */
    public RecoveryLedger(Path program) {
        this.program = program;
        ledger = new SaveLedger(program, program.resolve("session.xml"));
    }

    /** Add recovery tables without rewriting Phase 2 transactions or interrupted images. */
    static void migrate(Statement sql) throws SQLException {
        sql.execute("CREATE TABLE origin (id TEXT PRIMARY KEY)");
        sql.execute("INSERT INTO origin VALUES(lower(hex(randomblob(16))))");
        sql.execute("CREATE TABLE generations (generation TEXT PRIMARY KEY, owner TEXT NOT NULL,"
                + " source TEXT NOT NULL, identity TEXT NOT NULL, base BLOB NOT NULL, model BLOB NOT NULL,"
                + " saved INTEGER NOT NULL DEFAULT 0, seen INTEGER NOT NULL DEFAULT 0)");
        sql.execute("CREATE TABLE discarded (generation TEXT PRIMARY KEY)");
        sql.execute("CREATE TABLE startup_patch (slot INTEGER PRIMARY KEY, path TEXT NOT NULL)");
        sql.execute("CREATE TABLE captures (sequence INTEGER PRIMARY KEY AUTOINCREMENT, id TEXT UNIQUE,"
                + " generation TEXT UNIQUE, revision INTEGER, published INTEGER, size INTEGER,"
                + " snapshot BLOB NOT NULL, digest BLOB NOT NULL, model BLOB NOT NULL, envelope BLOB NOT NULL)");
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
        discard(generation, null);
    }

    /** Commit a successful switch and its startup path in the same decision as discard. */
    public void discard(String generation, Path next) throws IOException {
        if (!ledger.exists()) {
            throw new IOException("Recovery ledger unavailable. Restore the program directory before discarding.");
        }
        ledger.execute(db -> {
            fence(db, generation);
            remove(db, generation);
            try (PreparedStatement delete = db.prepareStatement("DELETE FROM generations WHERE generation=?")) {
                delete.setString(1, generation);
                if (delete.executeUpdate() != 1) {
                    throw new IOException("Recovery generation unavailable. Check the original program ledger.");
                }
            }
            if (next != null) {
                try (PreparedStatement patch = db.prepareStatement(
                        "INSERT OR REPLACE INTO startup_patch VALUES(1,?)")) {
                    patch.setString(1, next.equals(program.resolve("session.xml")) ? "default" : next.toString());
                    patch.executeUpdate();
                }
            }
            return null;
        });
    }

    /** Apply one program-local INI change under the metadata gate. Never acquire session handles here. */
    public interface SettingsWriter {
        void write(Path path) throws IOException;
    }

    /** Serialize preference edits with startup-path publication without consuming pending patches. */
    public void updateSettings(SettingsWriter writer) throws IOException {
        ledger.execute(db -> {
            writer.write(program);
            return null;
        });
    }

    /** A durable switch remains effective even if publishing the INI was interrupted. */
    public Path pendingPath() throws IOException {
        return ledger.exists() ? ledger.execute(this::pendingPath) : null;
    }

    /** Read the outstanding startup selection within the caller's transaction. */
    private Path pendingPath(Connection db) throws SQLException, IOException {
        try (Statement sql = db.createStatement(); ResultSet row = sql.executeQuery("SELECT path FROM startup_patch")) {
            if (!row.next()) {
                return null;
            }
            String value = row.getString(1);
            Path path = "default".equals(value) ? program.resolve("session.xml") : java.nio.file.Paths.get(value);
            if (!path.isAbsolute()) {
                throw new IOException("Invalid startup path in the transaction ledger.");
            }
            return path;
        }
    }

    /** Replay the latest patch, or replace it with a newly validated startup choice. */
    public void materialize(Path choice, SettingsWriter writer) throws IOException {
        ledger.execute(db -> {
            Path selection = choice == null ? pendingPath(db) : choice;
            if (selection != null) {
                writer.write(selection);
                try (Statement sql = db.createStatement()) {
                    sql.executeUpdate("DELETE FROM startup_patch");
                }
            }
            return null;
        });
    }

    /** Suppress recovery if an unresolved old save is reconciled after a successful switch. */
    private static void fence(Connection db, String generation) throws SQLException {
        try (PreparedStatement fence = db.prepareStatement(
                "INSERT OR IGNORE INTO discarded SELECT generation FROM saves WHERE generation=?")) {
            fence.setString(1, generation);
            fence.executeUpdate();
        }
    }

    /** Remove this generation's capture while retaining its revision tracking. */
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
        try (PreparedStatement fence = db.prepareStatement("DELETE FROM discarded WHERE generation=?")) {
            fence.setString(1, entry.generation);
            if (fence.executeUpdate() == 1) {
                return true;
            }
        }
        return publish(db, entry.generation, entry.revision, entry.after, hash(entry.after), model(entry.after));
    }

    /** Publish only a completely validated staged image. Replacement is a single SQLite decision. */
    public boolean publish(String generation, long revision, byte[] image) throws IOException {
        byte[] digest = hash(image);
        byte[] content = model(image);
        return ledger.execute(db -> publish(db, generation, revision, image, digest, content));
    }

    /**
     * Replace the capture atomically. A missing generation rejects the worker, while superseded revisions need no retry.
     */
    private static boolean publish(Connection db, String generation, long revision, byte[] image,
            byte[] digest, byte[] content) throws SQLException {
        boolean clean;
        String origin, owner, source, identity;
        try (PreparedStatement query = db.prepareStatement(
                "SELECT saved,seen,model,o.id,owner,source,identity FROM generations CROSS JOIN origin o"
                        + " WHERE generation=?")) {
            query.setString(1, generation);
            try (ResultSet row = query.executeQuery()) {
                if (!row.next()) {
                    return false;
                }
                // A slow worker must never replace a newer capture or resurrect a revision already saved.
                if (revision <= row.getLong(1) || revision < row.getLong(2)) {
                    return true;
                }
                clean = Arrays.equals(content, row.getBytes(3));
                origin = row.getString(4);
                owner = row.getString(5);
                source = row.getString(6);
                identity = row.getString(7);
            }
        }
        // Advance the watermark even for a clean image, which may leave no capture row.
        try (PreparedStatement update = db.prepareStatement("UPDATE generations SET seen=? WHERE generation=?")) {
            update.setLong(1, revision);
            update.setString(2, generation);
            update.executeUpdate();
        }
        remove(db, generation);
        // An Undo back to the old baseline can become pending when an earlier Save commits.
        // Keep that image hidden until the decision can compare it to the new baseline.
        if (!clean || savingEarlierRevision(db, generation, revision)) {
            String id = UUID.randomUUID().toString();
            long time = System.currentTimeMillis();
            try (PreparedStatement insert = db.prepareStatement(
                    "INSERT INTO captures(id,generation,revision,published,size,snapshot,digest,model,envelope)"
                            + " VALUES(?,?,?,?,?,?,?,?,?)")) {
                insert.setString(1, id);
                insert.setString(2, generation);
                insert.setLong(3, revision);
                insert.setLong(4, time);
                insert.setInt(5, image.length);
                insert.setBytes(6, image);
                insert.setBytes(7, digest);
                insert.setBytes(8, content);
                insert.setBytes(9, envelope(origin, owner, source, identity, id, generation, revision, time, digest));
                insert.executeUpdate();
            }
        }
        return true;
    }

    /** Check whether an in-flight save could move the baseline behind this revision. */
    private static boolean savingEarlierRevision(Connection db, String generation, long revision)
            throws SQLException {
        try (PreparedStatement query = db.prepareStatement(
                "SELECT 1 FROM saves WHERE generation=? AND revision<? AND state='PREPARED'")) {
            query.setString(1, generation);
            query.setLong(2, revision);
            try (ResultSet row = query.executeQuery()) {
                return row.next();
            }
        }
    }

    /** Bind source and capture identity to the payload. The saved base can advance independently. */
    private static byte[] envelope(String origin, String owner, String source, String identity,
            String id, String generation, long revision, long published, byte[] digest) {
        return hash(String.join("\0", origin, owner, source, identity, id, generation, Long.toString(revision),
                Long.toString(published), Arrays.toString(digest)).getBytes(StandardCharsets.UTF_8));
    }

    /** Owner and capture identifiers are hints only until the lease and row are rechecked. */
    public static final class Candidate {
        public final String owner;
        public final String id;
        public final boolean legacyRecord;

        private Candidate(String owner, String id, boolean legacyRecord) {
            this.owner = owner;
            this.id = id;
            this.legacyRecord = legacyRecord;
        }
    }

    /** Pending transactions must reconcile before their associated recovery data is offered. */
    private static final String ELIGIBLE = " FROM captures c JOIN generations g USING(generation)"
            + " CROSS JOIN origin o WHERE c.revision>g.saved AND c.revision=g.seen AND c.model<>g.model"
            + " AND NOT EXISTS (SELECT 1 FROM saves s WHERE s.generation=g.generation)";

    /** Newest first. Callers must acquire the corresponding owner lease outside SQLite. */
    public java.util.List<Candidate> candidates() throws IOException {
        return ledger.execute(db -> {
            java.util.List<Candidate> result = new java.util.ArrayList<>();
            try (Statement sql = db.createStatement(); ResultSet rows = sql.executeQuery(
                    "SELECT g.owner,c.id" + ELIGIBLE + " ORDER BY c.sequence DESC,c.id")) {
                while (rows.next()) {
                    result.add(new Candidate(rows.getString(1), rows.getString(2), false));
                }
            }
            // Phase 2 stored no publication time or owner. Use its transaction UUID as a lease key.
            try (Statement sql = db.createStatement(); ResultSet rows = sql.executeQuery(
                    "SELECT id FROM interrupted ORDER BY rowid DESC")) {
                while (rows.next()) {
                    result.add(new Candidate(rows.getString(1), rows.getString(1), true));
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

        private Image(ResultSet row, Path program) throws SQLException, IOException {
            origin = row.getString("origin");
            owner = id = row.getString("id");
            generation = row.getString("generation");
            source = "default".equals(row.getString("path"))
                    ? program.resolve("session.xml").toString() : row.getString("path");
            identity = row.getString("identity");
            revision = row.getLong("revision");
            published = 0;
            base = null;
            xml = row.getBytes("snapshot");
            if (xml == null || !Arrays.equals(hash(xml), row.getBytes("digest"))) {
                throw new IOException("Damaged interrupted save " + id);
            }
        }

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
            byte[] digest = hash(xml);
            if (xml.length != row.getInt("size") || base.length != 32 || revision <= 0
                    || !Arrays.equals(digest, row.getBytes("digest"))
                    || !Arrays.equals(row.getBytes("envelope"), envelope(origin, owner, source, identity,
                            id, generation, revision, published, digest))
                    || !Arrays.equals(model(xml), row.getBytes("model"))) {
                throw new IOException("Invalid recovery snapshot " + id);
            }
        }
    }

    /** Recheck the exact publication after claiming its owner. Null means it was superseded. */
    public Image read(Candidate candidate) throws IOException {
        return ledger.execute(db -> {
            if (candidate.legacyRecord) {
                try (PreparedStatement query = db.prepareStatement(
                        "SELECT i.*,o.id AS origin FROM interrupted i CROSS JOIN origin o WHERE i.id=?")) {
                    query.setString(1, candidate.id);
                    try (ResultSet row = query.executeQuery()) {
                        return row.next() ? new Image(row, program) : null;
                    }
                }
            }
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

    /** A pending destination must be exclusively reconciled before disposing of this claim. */
    public Path pendingDestination(String id) throws IOException {
        return ledger.execute(db -> {
            try (PreparedStatement query = db.prepareStatement("SELECT path FROM saves WHERE generation=?")) {
                query.setString(1, SaveLedger.RECOVER + id);
                try (ResultSet row = query.executeQuery()) {
                    if (!row.next()) {
                        return null;
                    }
                    String path = row.getString(1);
                    if (row.next()) {
                        throw new IOException("Conflicting pending recovery destinations.");
                    }
                    return "default".equals(path) ? program.resolve("session.xml") : java.nio.file.Paths.get(path);
                }
            }
        });
    }

    /** Retire only the exact offered payload while its lease is still held. */
    public void decline(Image image) throws IOException {
        ledger.execute(db -> {
            try (PreparedStatement check = db.prepareStatement("SELECT 1 FROM saves WHERE generation=?")) {
                check.setString(1, SaveLedger.RECOVER + image.id);
                try (ResultSet row = check.executeQuery()) {
                    if (row.next()) {
                        throw new IOException("Resolve the interrupted recovery destination first.");
                    }
                }
            }
            consume(db, image.id, image.xml);
            return null;
        });
    }

    /** Called inside the same SQLite decision as COMMITTED, after target flush and verification. */
    static void destinationCommitted(Connection db, SaveLedger.Entry entry, Path program) throws SQLException {
        if (entry.generation.startsWith(SaveLedger.SWITCH)) {
            // Both generation IDs are protected by the transaction metadata digest. Keep the lease.
            String[] ids = entry.generation.substring(SaveLedger.SWITCH.length()).split("/");
            fence(db, ids[0]);
            remove(db, ids[0]);
            try (PreparedStatement change = db.prepareStatement(
                    "UPDATE generations SET generation=?,source=?,identity=?,base=?,model=?,saved=0,seen=0"
                            + " WHERE generation=?")) {
                change.setString(1, ids[1]);
                change.setString(2, "default".equals(entry.path)
                        ? program.resolve("session.xml").toString() : entry.path);
                change.setString(3, entry.identity);
                change.setBytes(4, hash(entry.after));
                change.setBytes(5, model(entry.after));
                change.setString(6, ids[0]);
                if (change.executeUpdate() != 1) {
                    throw new SQLException("Cannot retire the current recovery generation.");
                }
            }
        }
        if (entry.generation.startsWith(SaveLedger.RECOVER)) {
            consume(db, entry.generation.substring(SaveLedger.RECOVER.length()), entry.after);
        }
        try (PreparedStatement patch = db.prepareStatement("INSERT OR REPLACE INTO startup_patch VALUES(1,?)")) {
            patch.setString(1, entry.path);
            patch.executeUpdate();
        }
    }

    private static void consume(Connection db, String id, byte[] xml) throws SQLException {
        try (PreparedStatement delete = db.prepareStatement(
                "DELETE FROM generations WHERE generation IN (SELECT generation FROM captures WHERE id=? AND snapshot=?)")) {
            delete.setString(1, id);
            delete.setBytes(2, xml);
            if (delete.executeUpdate() == 1) {
                try (PreparedStatement remove = db.prepareStatement("DELETE FROM captures WHERE id=?")) {
                    remove.setString(1, id);
                    if (remove.executeUpdate() == 1) {
                        return;
                    }
                }
                throw new SQLException("Cannot retire the claimed recovery image.");
            }
        }
        try (PreparedStatement old = db.prepareStatement("DELETE FROM interrupted WHERE id=? AND snapshot=?")) {
            old.setString(1, id);
            old.setBytes(2, xml);
            if (old.executeUpdate() != 1) {
                throw new SQLException("Recovery image changed or was already consumed.");
            }
        }
    }
}

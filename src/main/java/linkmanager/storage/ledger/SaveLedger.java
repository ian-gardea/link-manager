package linkmanager.storage.ledger;

import java.io.IOException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.UUID;

/**
 * Program-local decision ledger. Each call uses a short SQLite transaction.
 * Never hold a database transaction across session I/O or interaction with Swing.
 */
public final class SaveLedger {
    /** Reserved operation namespaces. Normal generations are UUIDs. These IDs are checksummed
     * with the destination path and both images, including in version 2 databases. */
    public static final String RECOVER = "recover/";
    public static final String SWITCH = "switch/";
    public static final String CONVERT = "convert/";
    /** Only COMMITTED and ABORTED allow reclamation after target verification. */
    public enum State { INTENT, PREPARED, RESTORING, COMMITTED, ABORTED }

    /** Immutable transaction description. Image arrays belong exclusively to storage. */
    public static final class Entry {
        public final String id;
        public final String identity;
        public final String path;
        public final String generation;
        public final long revision;
        public final State state;
        public final byte[] before;
        public final byte[] after;

        private Entry(String id, String identity, String path, String generation, long revision,
                State state, byte[] before, byte[] after) {
            this.id = id;
            this.identity = identity;
            this.path = path;
            this.generation = generation;
            this.revision = revision;
            this.state = state;
            this.before = before;
            this.after = after;
        }

        /** Only CREATE has no prior image. */
        public boolean creation() {
            return before == null;
        }

        /** A Save As rollback preserves the source. It never creates a second candidate. */
        public boolean destination() {
            return generation.startsWith(SWITCH) || generation.startsWith(RECOVER) || generation.startsWith(CONVERT);
        }
    }

    private final Path database;
    private final String path;

    /** Use a logical path for the portable default so it can move with its program directory. */
    public SaveLedger(Path program, Path session) {
        database = program.resolve("link-manager-transactions.db");
        path = session.equals(program.resolve("session.xml")) ? "default" : session.normalize().toString();
    }

    interface Work<T> {
        T run(Connection connection) throws SQLException, IOException;
    }

    private static String scalar(Statement statement, String sql) throws SQLException {
        try (ResultSet result = statement.executeQuery(sql)) {
            if (!result.next()) {
                throw new SQLException("Missing SQLite configuration result");
            }
            return result.getString(1);
        }
    }

    /** Initialize schema atomically. Validate durable settings on every connection. */
    <T> T execute(Work<T> work) throws IOException {
        try {
            Class.forName("org.sqlite.JDBC");
            // Reserve the empty database atomically before JDBC performs its own creation probe.
            // Concurrent connections must never delete or truncate another creator's file.
            try (java.nio.channels.FileChannel ignored = java.nio.channels.FileChannel.open(database,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE)) {
                // SQLite initializes and migrates the schema inside BEGIN IMMEDIATE below.
            }
            java.util.Properties options = new java.util.Properties();
            options.setProperty("transaction_mode", "IMMEDIATE");
            try (Connection db = DriverManager.getConnection("jdbc:sqlite:" + database, options);
                    Statement statement = db.createStatement()) {
                statement.execute("PRAGMA busy_timeout=2000");
                statement.execute("PRAGMA synchronous=EXTRA");
                if (!"delete".equalsIgnoreCase(scalar(statement, "PRAGMA journal_mode=DELETE"))
                        || !"3".equals(scalar(statement, "PRAGMA synchronous"))) {
                    throw new IOException("Cannot establish durable SQLite settings for " + database);
                }
                db.setAutoCommit(false);
                try {
                    String version = scalar(statement, "PRAGMA user_version");
                    if ("0".equals(version)) {
                        if (!"0".equals(scalar(statement, "SELECT count(*) FROM sqlite_master"))) {
                            throw new IOException("Unrecognized database at " + database);
                        }
                        statement.execute("CREATE TABLE saves (id TEXT PRIMARY KEY, identity TEXT UNIQUE,"
                                + " path TEXT UNIQUE COLLATE NOCASE, generation TEXT, revision INTEGER,"
                                + " state TEXT, prior BLOB, proposed BLOB NOT NULL, priorHash BLOB,"
                                + " proposedHash BLOB NOT NULL, metadataHash BLOB NOT NULL)");
                        statement.execute("CREATE TABLE interrupted (id TEXT PRIMARY KEY, identity TEXT,"
                                + " path TEXT, generation TEXT, revision INTEGER, snapshot BLOB, digest BLOB)");
                        statement.execute("CREATE TABLE commits (generation TEXT PRIMARY KEY, revision INTEGER,"
                                + " id TEXT UNIQUE, identity TEXT, digest BLOB)");
                        version = "1";
                    }
                    if ("1".equals(version)) {
                        RecoveryLedger.migrate(statement);
                    } else if (!"2".equals(version)) {
                        throw new IOException("Unsupported transaction ledger version " + version);
                    }
                    T result = work.run(db);
                    db.commit();
                    return result;
                } catch (IOException | SQLException | RuntimeException failure) {
                    try {
                        db.rollback();
                    } catch (SQLException rollback) {
                        failure.addSuppressed(rollback);
                    }
                    throw failure;
                }
            }
        } catch (ClassNotFoundException | SQLException | LinkageError failure) {
            throw new IOException("Cannot verify transaction ledger " + database + ". " + failure, failure);
        }
    }

    /** A first open of an existing session need not initialize a writable database. */
    public boolean exists() throws IOException {
        try {
            java.nio.file.Files.readAttributes(database, java.nio.file.attribute.BasicFileAttributes.class);
            return true;
        } catch (java.nio.file.NoSuchFileException absent) {
            if (!java.nio.file.Files.isDirectory(database.getParent())) {
                throw new IOException("Program directory unavailable: " + database.getParent(), absent);
            }
            return false;
        }
    }

    /** Refuse conflicting records and validate metadata and both payloads before use. */
    public Entry find(String identity) throws IOException {
        if (!exists()) {
            return null;
        }
        return execute(db -> {
            try (PreparedStatement query = db.prepareStatement(
                    "SELECT s.*, c.id AS decision, c.digest AS committedDigest FROM saves s "
                            + "LEFT JOIN commits c ON c.generation=s.generation AND c.revision=s.revision "
                            + "WHERE s.identity=? OR s.path=?")) {
                query.setString(1, identity);
                query.setString(2, path);
                try (ResultSet rows = query.executeQuery()) {
                    if (!rows.next()) {
                        return null;
                    }
                    Entry entry;
                    try {
                        entry = new Entry(rows.getString("id"), rows.getString("identity"),
                                rows.getString("path"), rows.getString("generation"), rows.getLong("revision"),
                                State.valueOf(rows.getString("state")), rows.getBytes("prior"),
                                rows.getBytes("proposed"));
                    } catch (IllegalArgumentException | NullPointerException corrupt) {
                        throw new IOException("Invalid transaction state in " + database, corrupt);
                    }
                    String decision = rows.getString("decision");
                    boolean committed = entry.state == State.COMMITTED;
                    if (committed != (decision != null)
                            || (committed && (!decision.equals(entry.id)
                            || !Arrays.equals(hash(entry.after), rows.getBytes("committedDigest"))))
                            || entry.after == null || !Arrays.equals(hash(entry.before), rows.getBytes("priorHash"))
                            || !Arrays.equals(hash(entry.after), rows.getBytes("proposedHash"))
                            || !Arrays.equals(metadata(entry), rows.getBytes("metadataHash")) || rows.next()) {
                        throw new IOException("Damaged or conflicting transaction in " + database);
                    }
                    return entry;
                }
            }
        });
    }

    /** Persist complete images before opening a new destination or mutating an owned one. */
    public Entry begin(String identity, byte[] prior, byte[] proposed, String generation, long revision)
            throws IOException {
        Entry entry = new Entry(UUID.randomUUID().toString(), identity, path, generation, revision,
                prior == null ? State.INTENT : State.PREPARED, prior, proposed);
        return execute(db -> {
            try (PreparedStatement insert = db.prepareStatement(
                    "INSERT INTO saves VALUES(?,?,?,?,?,?,?,?,?,?,?)")) {
                insert.setString(1, entry.id);
                insert.setString(2, identity);
                insert.setString(3, path);
                insert.setString(4, generation);
                insert.setLong(5, revision);
                insert.setString(6, entry.state.name());
                insert.setBytes(7, prior);
                insert.setBytes(8, proposed);
                insert.setBytes(9, hash(prior));
                insert.setBytes(10, hash(proposed));
                insert.setBytes(11, metadata(entry));
                insert.executeUpdate();
                return entry;
            }
        });
    }

    /** Compare and advance one decision. Publish a restart candidate atomically with rollback. */
    public Entry transition(Entry old, String identity, State state, boolean capture) throws IOException {
        boolean allowed = (old.state == State.INTENT && state == State.PREPARED)
                || (old.state == State.PREPARED && state == State.COMMITTED)
                || (old.state == State.PREPARED && !old.creation() && state == State.RESTORING)
                || (old.state == State.PREPARED && old.creation() && state == State.ABORTED)
                || (old.state == State.RESTORING && state == State.ABORTED);
        if (!allowed || identity == null || (old.identity != null && !identity.equals(old.identity))
                || (capture && (state != State.ABORTED || old.creation()))) {
            throw new IOException("Invalid decision for transaction " + old.id);
        }
        Entry next = new Entry(old.id, identity, old.path, old.generation, old.revision,
                state, old.before, old.after);
        return execute(db -> {
            try (PreparedStatement update = db.prepareStatement(
                    "UPDATE saves SET identity=?, state=?, metadataHash=? WHERE id=? AND metadataHash=?")) {
                update.setString(1, identity);
                update.setString(2, state.name());
                update.setBytes(3, metadata(next));
                update.setString(4, old.id);
                update.setBytes(5, metadata(old));
                requireOne(update);
            }
            if (state == State.COMMITTED) {
                if (old.destination()) {
                    RecoveryLedger.destinationCommitted(db, old, database.getParent());
                }
                RecoveryLedger.committed(db, old);
                // Keep the latest decision per owner even after checkpointing the large XML images.
                try (PreparedStatement watermark = db.prepareStatement(
                        "INSERT INTO commits VALUES(?,?,?,?,?) ON CONFLICT(generation) DO UPDATE SET "
                                + "revision=excluded.revision,id=excluded.id,identity=excluded.identity,"
                                + "digest=excluded.digest WHERE excluded.revision>commits.revision")) {
                    watermark.setString(1, old.generation);
                    watermark.setLong(2, old.revision);
                    watermark.setString(3, old.id);
                    watermark.setString(4, identity);
                    watermark.setBytes(5, hash(old.after));
                    requireOne(watermark);
                }
                try (PreparedStatement retire = db.prepareStatement(
                        "DELETE FROM interrupted WHERE generation=? AND revision<=?")) {
                    retire.setString(1, old.generation);
                    retire.setLong(2, old.revision);
                    retire.executeUpdate();
                }
            } else if (capture && !old.destination() && !RecoveryLedger.interrupted(db, old)) {
                try (PreparedStatement insert = db.prepareStatement(
                        "INSERT INTO interrupted SELECT id,identity,path,generation,revision,proposed,"
                                + "proposedHash FROM saves WHERE id=?")) {
                    insert.setString(1, old.id);
                    requireOne(insert);
                }
            }
            return next;
        });
    }

    /** Reclaim only a verified terminal decision or a known unsuccessful exclusive create. */
    public void forget(Entry entry) throws IOException {
        if (entry.state == State.PREPARED || entry.state == State.RESTORING) {
            throw new IOException("Refusing to remove unresolved transaction " + entry.id);
        }
        execute(db -> {
            try (PreparedStatement delete = db.prepareStatement(
                    "DELETE FROM saves WHERE id=? AND metadataHash=?")) {
                delete.setString(1, entry.id);
                delete.setBytes(2, metadata(entry));
                requireOne(delete);
                return null;
            }
        });
    }

    /** Require a single affected row so a lost or ambiguous state transition cannot silently succeed. */
    private static void requireOne(PreparedStatement operation) throws SQLException {
        if (operation.executeUpdate() != 1) {
            throw new SQLException("Transaction changed or missing. Preserve the ledger.");
        }
    }

    private static byte[] metadata(Entry entry) {
        String fields = String.join("\0", entry.id, entry.identity, entry.path, entry.generation,
                Long.toString(entry.revision), entry.state.name(),
                Integer.toString(entry.before == null ? -1 : entry.before.length),
                Integer.toString(entry.after.length), Arrays.toString(hash(entry.before)),
                Arrays.toString(hash(entry.after)));
        return hash(fields.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** Compute the digest used when checking stored transaction images. */
    static byte[] hash(byte[] data) {
        try {
            return data == null ? null : MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}

package linkmanager.storage.session;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import linkmanager.platform.windows.SessionFileLock;

/** One prepared save per owned file. Never interpret a rollback image as a recovery snapshot. */
final class RollbackJournal {
    private final SessionFileLock file;
    private final Path prepared;

    RollbackJournal(Path program, SessionFileLock file) {
        this.file = file;
        prepared = program.resolve("rollback-" + file.identity() + ".prepared");
    }

    /** The write-through rename is the decision. Cleanup failure cannot undo it. */
    private void finish(String outcome) throws IOException {
        Path decided = prepared.resolveSibling(prepared.getFileName() + "." + outcome + "-" + java.util.UUID.randomUUID());
        file.publish(prepared, decided);
        try {
            Files.deleteIfExists(decided);
        } catch (IOException ignored) {
            // Terminal records are inert. Keep them for later maintenance.
        }
    }

    /** Restore only a matching transaction, including a complete but undecided after image. */
    void reconcile() throws IOException {
        byte[] record;
        try {
            record = Files.readAllBytes(prepared);
        } catch (NoSuchFileException absent) {
            if (!Files.isDirectory(prepared.getParent())) {
                throw new IOException("Cannot verify rollback data at " + prepared, absent);
            }
            return;
        }
        int end = record.length - 32;
        if (end < 0 || !Arrays.equals(hash(Arrays.copyOf(record, end)),
                Arrays.copyOfRange(record, end, record.length))) {
            throw new IOException("Damaged rollback record: " + prepared);
        }
        DataInputStream data = new DataInputStream(new ByteArrayInputStream(record, 0, end));
        if (!data.readUTF().equals("LM1-" + file.identity())) {
            throw new IOException("Rollback identity mismatch: " + prepared);
        }
        int length = data.readInt();
        if (length <= 0 || length >= data.available()) {
            throw new IOException("Invalid rollback lengths: " + prepared);
        }
        byte[] before = new byte[length];
        data.readFully(before);
        byte[] after = new byte[data.available()];
        data.readFully(after);
        byte[] actual = file.read();
        if (!consistent(actual, before, after)) {
            throw new IOException("Unexpected changes. Preserve the session and inspect " + prepared);
        }
        file.writeVerified(before);
        finish("aborted");
    }

    /** A sequential overwrite or interrupted restoration can leave old/new/old byte ranges. */
    static boolean consistent(byte[] actual, byte[] before, byte[] after) {
        if (actual.length < Math.min(before.length, after.length)
                || actual.length > Math.max(before.length, after.length)) {
            return false;
        }
        int phase = 0;
        for (int i = 0; i < actual.length; i++) {
            boolean old = i < before.length && actual[i] == before[i];
            boolean next = i < after.length && actual[i] == after[i];
            if (phase == 0 && !old) {
                phase = 1;
            }
            if (phase == 1 && !next) {
                phase = 2;
            }
            if (phase == 2 && !old) {
                return false;
            }
        }
        return true;
    }

    /** Recompute the legacy checksum for comparison with the prepared record. */
    private static byte[] hash(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}

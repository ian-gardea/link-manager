package linkmanager.storage.session;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import linkmanager.platform.windows.SessionFileLock;

/** Simulates the prepared records written by earlier releases. */
final class LegacyRollbackFixture {
    private LegacyRollbackFixture() {}

    /** Reproduce a legacy prepared record for the owned file with both transaction images. */
    static void prepare(Path program, SessionFileLock file, byte[] before, byte[] after) throws IOException {
        Path prepared = program.resolve("rollback-" + file.identity() + ".prepared");
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        DataOutputStream record = new DataOutputStream(buffer);
        record.writeUTF("LM1-" + file.identity());
        record.writeInt(before.length);
        record.write(before);
        record.write(after);
        record.write(hash(buffer.toByteArray()));
        Path staging = Files.createTempFile(prepared.getParent(), "rollback-", ".stage");
        try {
            try (FileChannel channel = FileChannel.open(staging, StandardOpenOption.WRITE)) {
                ByteBuffer data = ByteBuffer.wrap(buffer.toByteArray());
                while (data.hasRemaining()) {
                    if (channel.write(data) <= 0) {
                        throw new IOException("Incomplete rollback record: " + staging);
                    }
                }
                channel.force(true);
            }
            file.publish(staging, prepared);
        } finally {
            Files.deleteIfExists(staging);
        }
    }

    /** Match the checksum format expected by the legacy reader. */
    private static byte[] hash(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}

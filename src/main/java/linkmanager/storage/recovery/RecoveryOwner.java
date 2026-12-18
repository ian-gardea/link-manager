package linkmanager.storage.recovery;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;
import linkmanager.platform.windows.SessionFileLock;
import linkmanager.storage.ledger.RecoveryLedger;
import linkmanager.storage.session.SessionReader;

/** Instance lifetime and orphan claims use the same Windows sharing restrictions as active files. */
public final class RecoveryOwner implements AutoCloseable {
    private final String id = UUID.randomUUID().toString();
    private final SessionFileLock lease;

    /** Reserve a fresh lease in the program directory, off the EDT. */
    public RecoveryOwner(Path program) throws IOException {
        lease = new SessionFileLock(path(program, id), true);
    }

    private static Path path(Path program, String id) throws IOException {
        try {
            if (UUID.fromString(id).toString().equals(id)) {
                return program.resolve("recovery-" + id + ".lease");
            }
        } catch (IllegalArgumentException malformed) {
            throw new IOException("Invalid recovery owner", malformed);
        }
        throw new IOException("Invalid recovery owner");
    }

    /** Stable across successful switches within this instance. */
    public String id() {
        return id;
    }

    /** Release only after successful retirement. A crash leaves the lease file for claimants. */
    @Override
    public void close() throws IOException {
        try {
            lease.deleteCreated();
        } finally {
            lease.close();
        }
    }

    /** Retain ownership until the future prompt completes. Closing alone preserves eligibility. */
    public static final class Claim implements AutoCloseable {
        public final RecoveryLedger.Image image;
        private final SessionFileLock lease;

        private Claim(RecoveryLedger.Image image, SessionFileLock lease) {
            this.image = image;
            this.lease = lease;
        }

        @Override
        public void close() throws IOException {
            lease.close();
        }
    }

    /** After configured ownership and reconciliation, claim the newest complete orphan if any. */
    public static Claim claimNext(Path program) throws IOException {
        RecoveryLedger ledger = new RecoveryLedger(program);
        for (RecoveryLedger.Candidate candidate : ledger.candidates()) {
            SessionFileLock acquired;
            try {
                acquired = new SessionFileLock(path(program, candidate.owner), false);
            } catch (SessionFileLock.SharingViolation busy) {
                continue;
            }
            boolean transfer = false;
            try {
                RecoveryLedger.Image image = ledger.read(candidate);
                if (image != null) {
                    SessionReader.read(new ByteArrayInputStream(image.xml));
                    Claim claim = new Claim(image, acquired);
                    transfer = true;
                    return claim;
                }
            } finally {
                if (!transfer) {
                    acquired.close();
                }
            }
        }
        return null;
    }
}

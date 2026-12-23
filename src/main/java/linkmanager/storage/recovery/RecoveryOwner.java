package linkmanager.storage.recovery;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;
import linkmanager.application.port.RecoveryService;
import linkmanager.platform.windows.SessionFileLock;
import linkmanager.storage.ledger.RecoveryLedger;
import linkmanager.storage.xml.SessionReader;

/** Instance lifetime and orphan claims use the same Windows sharing restrictions as active files. */
public final class RecoveryOwner implements RecoveryService.Owner {
    private final String id = UUID.randomUUID().toString();
    private final SessionFileLock lease;

    /** Reserve a fresh lease in the program directory, off the EDT. */
    public RecoveryOwner(Path program) throws IOException {
        lease = new SessionFileLock(path(program, id), true);
    }

    /** Validate the lease identifier before using it as part of a program-local filename. */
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

    /** Retain ownership through the prompt and retries. Closing alone preserves eligibility. */
    public static final class Claim implements AutoCloseable {
        public final RecoveryLedger.Image image;
        private final SessionFileLock lease;
        private boolean retired;

        private Claim(RecoveryLedger.Image image, SessionFileLock lease) {
            this.image = image;
            this.lease = lease;
        }

        /** Call only after the ledger decision has retired this image. */
        public void retired() {
            retired = true;
        }

        @Override
        public void close() throws IOException {
            try {
                if (retired) {
                    lease.deleteCreated();
                }
            } finally {
                lease.close();
            }
        }
    }

    /** After configured ownership and reconciliation, claim the newest complete orphan if any. */
    public static Claim claimNext(Path program) throws IOException {
        RecoveryLedger ledger = new RecoveryLedger(program);
        for (RecoveryLedger.Candidate candidate : ledger.candidates()) {
            SessionFileLock acquired;
            try {
                Path name = path(program, candidate.owner);
                try {
                    acquired = new SessionFileLock(name, false, true);
                } catch (java.nio.file.NoSuchFileException absent) {
                    if (ledger.read(candidate) == null) {
                        continue;
                    }
                    if (!candidate.legacyRecord) {
                        throw absent;
                    }
                    try {
                        acquired = new SessionFileLock(name, true);
                    } catch (java.nio.file.FileAlreadyExistsException raced) {
                        continue;
                    }
                }
            } catch (SessionFileLock.SharingViolation busy) {
                continue;
            }
            boolean transfer = false;
            try {
                // Enumeration happened before the lease was acquired. Recheck the exact candidate under ownership.
                RecoveryLedger.Image image = ledger.read(candidate);
                if (image != null) {
                    // A matching envelope alone cannot establish that the payload is usable session XML.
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

package linkmanager.storage.recovery;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import linkmanager.application.port.RecoveryService;
import linkmanager.model.Tab;
import linkmanager.storage.ledger.RecoveryLedger;
import linkmanager.storage.xml.SessionReader;
import linkmanager.storage.xml.SessionWriter;

/** Stages one immutable XML image independently of the locked session and the Save worker. */
public final class RecoveryStore implements RecoveryService {
    private final Path program;
    private final RecoveryLedger ledger;

    /** Use the same portable directory for owner leases and the recovery ledger. */
    public RecoveryStore(Path program) {
        this.program = program;
        ledger = new RecoveryLedger(program);
    }

    /** Reserve a new live-owner token before accepting edits. */
    @Override
    public Owner acquire() throws IOException {
        return new RecoveryOwner(program);
    }

    /** Adapt the claimed image to the application interface while retaining the native lease. */
    @Override
    public Claim claimNext() throws IOException {
        RecoveryOwner.Claim claim = RecoveryOwner.claimNext(program);
        if (claim == null) return null;
        return new Claim() {
            public String id() { return claim.image.id; }
            public String source() { return claim.image.source; }
            public long published() { return claim.image.published; }
            public byte[] xml() { return claim.image.xml; }
            public void decline() throws IOException {
                ledger.decline(claim.image);
                claim.retired();
            }
            public void retired() { claim.retired(); }
            public void close() throws IOException { claim.close(); }
        };
    }

    /** Register before the editor is exposed. The supplied bytes are its exact opening baseline. */
    public void register(String owner, String generation, Path source, String identity,
            byte[] baseline, List<Tab> tabs) throws IOException {
        ledger.register(owner, generation, source, identity, baseline, SessionWriter.encode(tabs));
    }

    /** Force and reread the entire stage. Windows cleans the temporary handle on termination. */
    public byte[] stage(List<Tab> tabs) throws IOException {
        byte[] xml = SessionWriter.encode(tabs);
        Path stage = program.resolve("capture-" + UUID.randomUUID() + ".tmp");
        try (FileChannel channel = FileChannel.open(stage, StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE, StandardOpenOption.READ, StandardOpenOption.DELETE_ON_CLOSE)) {
            ByteBuffer output = ByteBuffer.wrap(xml);
            while (output.hasRemaining()) {
                if (channel.write(output) <= 0) {
                    throw new IOException("Incomplete recovery write in " + program);
                }
            }
            channel.force(true);
            channel.position(0);
            ByteBuffer input = ByteBuffer.allocate(xml.length);
            while (input.hasRemaining()) {
                if (channel.read(input) <= 0) {
                    throw new IOException("Incomplete recovery read in " + program);
                }
            }
            if (channel.size() != xml.length || !Arrays.equals(xml, input.array())
                    || !tabs.equals(SessionReader.read(new ByteArrayInputStream(input.array())))) {
                throw new IOException("Recovery snapshot failed validation in " + program);
            }
            return input.array();
        }
    }

    /** Late work for a closed generation cannot recreate its publication. */
    public void publish(String generation, long revision, byte[] image) throws IOException {
        if (!ledger.publish(generation, revision, image)) {
            throw new IOException("Missing recovery generation. Verify the program ledger in " + program);
        }
    }

    /** Close the generation and retire its capture atomically. */
    public void discard(String generation, Path next) throws IOException {
        ledger.discard(generation, next);
    }

    /** Flush a startup selection or a durable pending switch to the local INI. */
    public void materialize(Path selection) throws IOException {
        ledger.materialize(selection, path -> linkmanager.storage.settings.StartupSettings.remember(program, path));
    }
}

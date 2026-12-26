package linkmanager.platform.windows;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.win32.StdCallLibrary;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Arrays;
import linkmanager.application.port.SessionLimits;

/** One synchronous, non-inheritable Windows disk handle. Confine to serialized storage operations. */
public final class SessionFileLock implements AutoCloseable {
    /** A live owner is the only circumstance in which recovery may silently skip a lease. */
    public static final class SharingViolation extends IOException {
        private static final long serialVersionUID = 2338536414969893744L;

        private SharingViolation(String message) {
            super(message);
        }
    }
    /** Native signatures mirror Win32 widths. Keep handle lifetime and error translation in this adapter. */
    private interface Kernel extends StdCallLibrary {
        Pointer CreateFileW(WString path, int access, int share, Pointer security, int disposition,
                int flags, Pointer template);
        boolean CloseHandle(Pointer file);
        int GetFileType(Pointer file);
        boolean GetFileInformationByHandle(Pointer file, Pointer info);
        boolean GetFileSizeEx(Pointer file, LongByReference size);
        boolean SetFilePointerEx(Pointer file, long offset, Pointer position, int origin);
        boolean ReadFile(Pointer file, byte[] data, int length, IntByReference count, Pointer async);
        boolean WriteFile(Pointer file, byte[] data, int length, IntByReference count, Pointer async);
        boolean SetEndOfFile(Pointer file);
        boolean SetFileInformationByHandle(Pointer file, int type, Pointer info, int length);
        boolean FlushFileBuffers(Pointer file);
        boolean MoveFileExW(WString source, WString destination, int flags);
    }

    private static final int READ = 0x80000000, WRITE = 0x40000000, DELETE = 0x10000;
    private static final int CREATE_NEW = 1, OPEN_EXISTING = 3, SHARE_ALL = 7;
    private static final int SHARING_VIOLATION = 32;
    /** Test seam for deterministic faults at actual handle I/O boundaries. */
    public interface WriteProbe {
        /** Observe a named persistence boundary or inject a failure there. */
        void at(String boundary) throws IOException;

        /** Allow tests to simulate a short native write without changing the expected byte count. */
        default int length(int requested) {
            return requested;
        }
    }

    private final Kernel api;
    private final Path path;
    /** Owned handle shared by reads, verification and writes until close releases the reservation. */
    private Pointer handle;
    private final String identity;

    /** Opens without truncation. Creation is exclusive and only for an explicitly requested new file. */
    public SessionFileLock(Path path, boolean create) throws IOException {
        this(path, create, create);
    }

    /** Request delete access only when cleanup of a newly created default may be necessary. */
    public SessionFileLock(Path path, boolean create, boolean deleteAccess) throws IOException {
        this.path = path;
        if (!path.isAbsolute() || !System.getProperty("os.name").startsWith("Windows")) {
            throw new IOException("Exclusive access requires an absolute Windows disk path: " + path);
        }
        try {
            api = Native.load("kernel32", Kernel.class);
        } catch (LinkageError | RuntimeException failure) {
            throw new IOException("Cannot load Windows file support for " + path, failure);
        }
        handle = open(READ | WRITE | (deleteAccess ? DELETE : 0), 0, create ? CREATE_NEW : OPEN_EXISTING);
        if (invalid(handle)) {
            int code = Native.getLastError();
            if (code == 2) {
                throw new NoSuchFileException(path.toString(), null, "File not found");
            }
            if (code == 80 || code == 183) {
                throw new FileAlreadyExistsException(path.toString());
            }
            throw error("Open", code);
        }
        try {
            identity = identify(handle);
            verify();
        } catch (IOException | RuntimeException | Error failure) {
            try {
                close();
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    /** Open the stored path with the requested access, sharing and creation disposition. */
    private Pointer open(int access, int share, int disposition) {
        return api.CreateFileW(new WString(path.toString()), access, share, null, disposition, 0, null);
    }

    /** Recognize both a null pointer and the Windows invalid-handle sentinel. */
    private static boolean invalid(Pointer value) {
        return value == null || Pointer.nativeValue(value) == -1L
                || (Native.POINTER_SIZE == 4 && Pointer.nativeValue(value) == 0xffffffffL);
    }

    /** Volume serial, file index and creation time from BY_HANDLE_FILE_INFORMATION. */
    private String identify(Pointer file) throws IOException {
        try (Memory info = new Memory(52)) {
            check(api.GetFileType(file) == 1, "Verify disk file");
            check(api.GetFileInformationByHandle(file, info), "Query file identity");
            int high = info.getInt(44);
            int low = info.getInt(48);
            if ((high | low) == 0 || info.getInt(28) == 0) {
                throw new IOException(path + ": storage does not provide a verifiable file identity.");
            }
            return String.format("%08x-%08x%08x-%016x", info.getInt(28), high, low, info.getLong(4));
        }
    }

    /** Stable key for same-origin rollback discovery across hard links and path aliases. */
    public String identity() {
        return identity;
    }

    /** Require the same named object and explicit sharing violations, even on redirected storage. */
    public void verify() throws IOException {
        if (handle == null) {
            throw new IOException(path + ": session closed.");
        }
        if (!matches(path)) {
            throw new IOException(path + ": cannot verify the selected file. Check its location and permissions.");
        }
        verifySharing();
    }

    /** Compare a candidate by metadata only. A failed probe cannot authorize handle reuse. */
    public boolean matches(Path candidate) throws IOException {
        Pointer metadata = api.CreateFileW(new WString(candidate.toString()), 0, SHARE_ALL,
                null, OPEN_EXISTING, 0, null);
        if (invalid(metadata)) {
            return false;
        }
        try {
            return identity.equals(identify(metadata));
        } finally {
            check(api.CloseHandle(metadata), "Close identity probe");
        }
    }

    /** Probe conflicting access explicitly so unsupported sharing semantics fail before mutation. */
    private void verifySharing() throws IOException {
        for (int access : new int[]{READ, WRITE, DELETE}) {
            Pointer probe = open(access, SHARE_ALL, OPEN_EXISTING);
            if (!invalid(probe)) {
                check(api.CloseHandle(probe), "Close sharing probe");
                throw new IOException(path + ": storage allowed a conflicting open (" + access + "). Choose another location.");
            }
            int code = Native.getLastError();
            if (code != SHARING_VIOLATION) {
                throw error("Cannot verify exclusive access. Check permissions or choose another location", code);
            }
        }
    }

    /** Reads exact contents from offset zero without opening a second content stream. */
    public byte[] read() throws IOException {
        verify();
        LongByReference size = new LongByReference();
        check(api.GetFileSizeEx(handle, size), "Get length");
        SessionLimits.checkBytes(size.getValue());
        byte[] data = new byte[(int) size.getValue()];
        check(api.SetFilePointerEx(handle, 0, null, 0), "Seek");
        IntByReference count = new IntByReference();
        if (data.length > 0) {
            check(api.ReadFile(handle, data, data.length, count, null), "Read");
            if (count.getValue() != data.length) {
                throw new IOException(path + ": incomplete session read.");
            }
        }
        return data;
    }

    /** Caller must journal existing data first. Reject short writes and verify flushed bytes. */
    public void writeVerified(byte[] data) throws IOException {
        writeVerified(data, boundary -> { });
    }

    /** A short native write is always a failure, even if the partial image parses. */
    public void writeVerified(byte[] data, WriteProbe probe) throws IOException {
        SessionLimits.checkBytes(data.length);
        verify();
        probe.at("before-write");
        check(api.SetFilePointerEx(handle, 0, null, 0), "Seek");
        if (data.length == 0) {
            check(api.SetEndOfFile(handle), "Restore empty destination");
            flushAndVerify(data);
            return;
        }
        IntByReference count = new IntByReference();
        int length = probe.length(data.length);
        if (length <= 0 || length > data.length) {
            throw new IOException("Invalid write length");
        }
        // Make the XML unreadable to a second portable origin before changing its body.
        writeFirstByte((byte) 0);
        check(api.FlushFileBuffers(handle), "Flush incomplete XML marker");
        probe.at("marked");
        byte[] incomplete = data.clone();
        incomplete[0] = 0;
        check(api.SetFilePointerEx(handle, 0, null, 0), "Seek");
        check(api.WriteFile(handle, incomplete, length, count, null), "Write");
        probe.at("written");
        if (count.getValue() != data.length) {
            throw new IOException(path + ": incomplete write.");
        }
        // Discard any tail from a longer previous document before checking the staged body.
        check(api.SetEndOfFile(handle), "Truncate");
        probe.at("body-flush");
        flushAndVerify(incomplete);
        // Restore the XML opening byte only after the entire marked body has survived a flush and reread.
        writeFirstByte(data[0]);
        probe.at("flush");
        flushAndVerify(data);
        probe.at("verified");
    }

    /** Replace the marker at offset zero without disturbing the document body. */
    private void writeFirstByte(byte value) throws IOException {
        check(api.SetFilePointerEx(handle, 0, null, 0), "Seek to XML prefix");
        IntByReference count = new IntByReference();
        check(api.WriteFile(handle, new byte[]{value}, 1, count, null), "Write XML prefix");
        if (count.getValue() != 1) {
            throw new IOException(path + ": incomplete XML prefix write.");
        }
    }

    /** Synchronize and compare even when restoration finds the prior bytes already present. */
    public void flushAndVerify(byte[] data) throws IOException {
        verify();
        check(api.FlushFileBuffers(handle), "Flush");
        if (!Arrays.equals(data, read())) {
            throw new IOException(path + ": readback mismatch.");
        }
    }

    /** Mark a proven incomplete creation for deletion when this handle closes. */
    public void deleteCreated() throws IOException {
        verify();
        try (Memory disposition = new Memory(4)) {
            disposition.setInt(0, 1);
            check(api.SetFileInformationByHandle(handle, 4, disposition, 4), "Remove incomplete default");
        }
    }

    /** Publish a program-local journal transition without replacing any outstanding record. */
    public void publish(Path from, Path to) throws IOException {
        check(api.MoveFileExW(journalPath(from), journalPath(to), 8),
                "Publish rollback record " + to);
    }

    /** A generated decision suffix may exceed the Win32 limit even for a short session name. */
    private static WString journalPath(Path value) {
        String path = value.toAbsolutePath().normalize().toString();
        if (path.length() >= 260 && !path.startsWith("\\\\?\\")) {
            path = path.startsWith("\\\\") ? "\\\\?\\UNC\\" + path.substring(2) : "\\\\?\\" + path;
        }
        return new WString(path);
    }

    /** Translate a failed native operation before another call can overwrite its error code. */
    private void check(boolean success, String action) throws IOException {
        if (!success) {
            throw error(action, Native.getLastError());
        }
    }

    /** Attach the operation and path to a Windows error for the caller. */
    private IOException error(String action, int code) {
        String reason = code == SHARING_VIOLATION ? "Close other programs using the session."
                : code == 5 ? "Access denied. Check permissions." : "Check the path and storage availability.";
        String message = path + "\n" + action + " failed (Windows " + code + "). " + reason;
        return code == SHARING_VIOLATION ? new SharingViolation(message) : new IOException(message);
    }

    /** Releases Windows sharing restrictions. Safe to call again after success. */
    @Override
    public void close() throws IOException {
        if (handle != null) {
            check(api.CloseHandle(handle), "Close session");
            handle = null;
        }
    }
}

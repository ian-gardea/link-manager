package linkmanager.platform.windows;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.WString;
import com.sun.jna.win32.StdCallLibrary;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import linkmanager.application.port.FileDialogs;

/** Native Unicode common dialogs for startup and runtime. Invoke on a non-EDT worker. */
public final class SessionDialogs {
    private SessionDialogs() {
    }

    /** Keep open, save and extended-error calls together so cancellation can be distinguished from failure. */
    private interface Common extends StdCallLibrary {
        boolean GetOpenFileNameW(Options options);
        boolean GetSaveFileNameW(Options options);
        int CommDlgExtendedError();
    }

    /** Balance apartment initialization and cleanup on the picker thread. */
    private interface Ole extends StdCallLibrary {
        int OleInitialize(Pointer reserved);
        void OleUninitialize();
    }

    /** Exact OPENFILENAMEW layout. Pointer-sized hook and application fields stay null. */
    @Structure.FieldOrder({"size", "owner", "instance", "filter", "customFilter", "customSize",
            "filterIndex", "file", "capacity", "fileTitle", "titleSize", "directory", "title", "flags",
            "fileOffset", "extensionOffset", "defaultExtension", "data", "hook", "template",
            "reserved", "reservedSize", "flagsEx"})
    public static final class Options extends Structure {
        public int size;
        public Pointer owner, instance, filter, customFilter;
        public int customSize, filterIndex;
        public Pointer file;
        public int capacity;
        public Pointer fileTitle;
        public int titleSize;
        public Pointer directory;
        public WString title;
        public int flags;
        public short fileOffset, extensionOffset;
        public WString defaultExtension;
        public Pointer data, hook, template, reserved;
        public int reservedSize, flagsEx;
    }

    /** Capture a displayed window's handle on the EDT. Startup has no parent. */
    public static FileDialogs bind(java.awt.Window parent) {
        Pointer owner = parent == null ? null : Native.getWindowPointer(parent);
        return (save, title, directory) -> choose(save, title, owner, directory);
    }

    /** Return null on cancellation. The dialog must never create a test file or approve an overwrite. */
    public static Path choose(boolean save, String title) throws IOException {
        return choose(save, title, null, null);
    }

    /** Use the live frame HWND for native modality and start near the current session. */
    private static Path choose(boolean save, String title, Pointer owner, Path directory) throws IOException {
        Options options = new Options();
        options.owner = owner;
        options.capacity = 32768;
        String directoryName = directory == null ? null : directory.toString();
        byte[] filters = "XML sessions (*.xml)\0*.xml\0All files (*.*)\0*.*\0\0".getBytes(StandardCharsets.UTF_16LE);
        try (Memory folder = directoryName == null ? null : new Memory((directoryName.length() + 1L) * 2);
                Memory buffer = new Memory(options.capacity * 2L);
                Memory filter = new Memory(filters.length)) {
            if (folder != null) {
                folder.setWideString(0, directoryName);
                options.directory = folder;
            }
            options.size = options.size();
            options.title = new WString(title);
            buffer.clear();
            options.file = buffer;
            filter.write(0, filters, 0, filters.length);
            options.filter = filter;
            options.filterIndex = 1;
            options.defaultExtension = new WString("xml");
            // EXPLORER, NOCHANGEDIR, HIDEREADONLY, PATHMUSTEXIST, SHAREAWARE, NOTESTFILECREATE.
            options.flags = 0x80000 | 8 | 4 | 0x800 | 0x4000 | 0x10000 | 0x02000000; // DONTADDTORECENT
            if (!save) {
                options.flags |= 0x1000; // FILEMUSTEXIST
            }
            Ole ole = Native.load("ole32", Ole.class);
            Common dialogs = Native.load("comdlg32", Common.class);
            int result = ole.OleInitialize(null);
            if (result < 0) {
                throw new IOException("Windows dialog initialization failed: " + Integer.toHexString(result));
            }
            try {
                if (save ? dialogs.GetSaveFileNameW(options) : dialogs.GetOpenFileNameW(options)) {
                    return Paths.get(buffer.getWideString(0));
                }
                int code = dialogs.CommDlgExtendedError();
                if (code != 0) {
                    throw new IOException("Windows file dialog failed: " + code);
                }
                return null;
            } finally {
                ole.OleUninitialize();
            }
        } catch (LinkageError | RuntimeException failure) {
            throw new IOException("Cannot open the Windows file dialog. " + failure, failure);
        }
    }
}

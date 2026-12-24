# Link Manager 2.0.0-rc.1

**Draft for local testing.** Public distribution is on hold while the
runtime licensing review and Windows acceptance tests are open.

Link Manager 2.0 groups the links you use together into reusable XML
sessions. Open a project folder, its website and an editor in one batch.
Link Manager follows the visible order and continues if one launch fails.

## What to try

- Drag files or lines of text into a tab. Organize them with named
  sections, sort within a section or move selected links to another tab.
- Edit a link, save and try Undo. Save again to keep the restored state.
- Choose **Edit > Settings** to adjust the theme, font size or logging.
  Press **F1** for offline instructions.
- Close and reopen the app to check your saved session. If recovery is
  offered after an interruption, save the recovered copy under a new name.

## Candidate files

| File | Purpose |
| --- | --- |
| `LinkManager-2.0.0-rc.1-windows-x64.zip` | 64-bit Windows candidate |
| `LinkManager-2.0.0-rc.1-windows-x86.zip` | 32-bit Windows candidate |
| `SHA256SUMS.txt` | SHA-256 hashes for this pair of archives |

Compare the ZIP's SHA-256 hash with the matching entry in the checksum
file. Extract the complete archive to a new writable folder and run
**LinkManager.exe**. Java 8 is bundled. The executable is unsigned.

## Upgrading

Save, exit and back up your sessions before testing. Keep your existing
installation intact. Choose **Import** at first launch or **File > Open**
to open a copy of your XML file.

For 1.0 files, confirm conversion and choose a separate destination.
Separators become sections. Review the summary for skipped `CUSTOM_VAR`
entries. Check program arguments and commands before running imported links.
See `README.txt` in the archive for settings migration and troubleshooting.

## Known limitations

- Use a short ASCII extraction path. Some characters outside the Windows
  system character set can prevent the launcher or Java 8 from starting.
- Both architectures have been exercised on a 64-bit Windows development
  host. Windows 7, native 32-bit Windows and clean-machine testing remain
  outstanding.

Link Manager is licensed under GNU GPL version 3. The package includes
`LICENSE.txt`, `THIRD-PARTY-NOTICES.txt` and component license files.

<!-- Maintainers: Before publication, resolve the Phase 13B and 13E holds,
confirm the tested OS matrix, link matching application and runtime sources,
and update version, filenames and status for the actual release. -->

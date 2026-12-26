# Link Manager

![Link Manager icon](src/main/resources/icons/link-manager-64.png)

Link Manager is a portable Windows desktop app for opening groups of websites,
folders, files, programs and commands. For example, put your project folder,
issue tracker and editor in a **Work** tab. Select all three and click **Run**
to open them in the order you see.

**2.0.0-rc.1 is an unpublished test candidate.** Testing is limited to one
Windows 11 Home x64 workstation. The x64 package ran natively and the x86
package ran under WoW64. Other Windows versions, native 32-bit Windows and
clean systems without Java remain unverified. Startup or Windows integration
may differ on those systems. See the [compatibility matrix](docs/COMPATIBILITY_MATRIX.md)
and [distribution review](docs/PHASE_14_DISTRIBUTION.md).

## Start with a local build

1. Choose the **x64** ZIP for 64-bit Windows or **x86** for 32-bit Windows.
   [Build instructions](BUILD.md) cover creating and verifying the ZIPs.
2. Extract the entire ZIP to a new writable folder. Use a short ASCII path.
   Some folder names outside the Windows system character set prevent
   startup. Keep the bundled Java 8 runtime and application folders together.
3. Run **LinkManager.exe**. No installer or system Java is required.
   The candidate executable is unsigned.
4. Choose **Create** to start with a blank tab. Right-click the list, select
   **Add Link**, enter `https://example.com` and confirm the **WEB** type.
   Select the link and click **Run**. Press **Ctrl+S** and confirm to save.

Press **F1** for the offline guide. **Edit > Settings** controls appearance,
logging and the startup session. Check the notification pane for launch
results. A failed launch does not stop the rest of a batch.

| Link type | Action |
| --- | --- |
| PATH | Open a file, folder, network share or shortcut with Windows |
| WEB | Open an HTTP or HTTPS address in the default browser |
| APP | Start a program with optional arguments and a working directory |
| CMD | Run a command in Command Prompt |

**Review shared sessions before running links.** Check program arguments,
command text and destinations. A session can contain commands that change
files on your computer.

## Keep your data when upgrading

Save and exit before copying files. Back up the old folder and any external
XML sessions. Extract an update into a fresh folder and keep the old version
until you have reopened and checked the new copy.

- **From 2.x** — Copy the default `session.xml` beside the new executable,
  or use **Import** to select a copy of a custom session. To keep preferences,
  copy `link-manager.ini` while the app is closed. Check its startup path
  first so you do not edit the original session by accident.
- **From 1.0** — Open a copy of the old XML file, confirm conversion and
  save to a separate destination. Separators become sections. Review the
  summary for skipped `CUSTOM_VAR` entries. Version 2 uses its own settings.
- **After an interruption** — Keep the original folder intact. If prompted,
  accept recovery and save to a new filename for comparison. Declining
  recovery discards the recovery copy.

See the [portable guide](packaging/windows/README.txt) for troubleshooting,
the [change history](CHANGELOG.md) for this candidate and the
[test strategy](docs/TEST_STRATEGY.md) for acceptance scenarios.

## License

Link Manager uses the [GNU General Public License version 3](LICENSE).
The [third-party notices](packaging/windows/THIRD-PARTY-NOTICES.txt)
identify the separate terms for the launcher, libraries and runtime.

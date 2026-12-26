Link Manager for Windows
========================

Local release candidate for testing. Do not redistribute this build.
See Help > About for the version and CHANGELOG.txt for recent changes.

Start Link Manager
------------------

1. Use x64 on the tested Windows 11 Home x64 workstation. The x86 package
   also ran there under WoW64. Other Windows versions, native 32-bit Windows
   and clean machines without Java have not been verified. Startup, file
   dialogs and opening links may behave differently on other systems.
2. Extract the entire ZIP into a new folder you can write to. Use a short
   path with basic Latin letters and digits. Some other characters can
   prevent the bundled Java 8 runtime from starting.
3. Open the extracted LinkManager folder and run LinkManager.exe.
   Keep app and runtime beside the executable. No installer or separate
   Java installation is needed. This test executable is unsigned.
4. Choose Create for an empty session or Import to select an existing
   session file. Cancel exits without creating a session.

Try a first link
----------------

Right-click the empty list, choose Add Link and enter https://example.com.
Check the WEB type, accept the link, select it and click Run. Press Ctrl+S
and confirm to save. Press F1 for instructions and keyboard shortcuts.

Before running links from someone else's session, inspect the targets.
APP entries can start programs with arguments and CMD entries can run
commands on your computer. Only run entries you trust.

Back up or upgrade
------------------

1. Finish any recovery, save your work and close Link Manager. Keep a
   backup of the old folder and any sessions stored elsewhere.
2. Extract each update into a new folder. Keep the new executable,
   libraries and runtime together. Do not extract over your working copy.
3. For a 2.x session, copy session.xml into the new LinkManager folder
   before first launch, or choose Import and select a copy of your custom
   XML file. To retain preferences, copy link-manager.ini while the app is
   closed. Check its startup path first. It may reopen the original file.
4. Review your links and save a test change. Reopen the file to verify it
   before retiring the old folder. Updates are manual.

Moving from 1.0? Open a backup copy of the old file, confirm conversion
and choose a separate destination. Separators become sections. Review the
conversion report and recreate any skipped CUSTOM_VAR entries you need.
Keep the original for use with 1.0.

If something goes wrong
-----------------------

- Startup failure or missing Java or library message: extract the complete
  archive again in a fresh writable folder with a simple path.
- Session unavailable: close other instances using it, reconnect any
  missing drive and choose Open Existing File if prompted.
- Interrupted save: preserve the original folder and recovery files.
  Accept recovery when offered and save to a new name for comparison.
  Declining recovery discards the recovery copy.
- Save failed: keep the window open, check free space and permissions,
  then retry. Avoid moving files until you have saved your changes.
- Launch failed: check the notification pane. For details, use Edit >
  Settings > Logging > Open Log Folder. Logging defaults to ERROR.
  Review logs and XML for private paths or arguments before sharing.

License and project
-------------------

Link Manager is distributed under GNU GPL version 3. See LICENSE.txt.
Third-party terms are in THIRD-PARTY-NOTICES.txt, licenses and runtime.
Project and source repository: https://github.com/ian-gardea/link-manager

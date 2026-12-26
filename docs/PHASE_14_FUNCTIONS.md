# Phase 14E functional results

**2026-12-24 · 042f993ad1 · Automated pass complete, manual acceptance open**

Both [RC1 ZIPs](PHASE_14_BUILD.md) were tested on Windows Core 26300.10251
amd64 with installed Java present. The driver used JDK 8u101 to compile
only test sources and the smoke driver. Each extracted package supplied
its own application JAR, dependencies and Zulu 8u514-b01 runtime. x86 ran
under WoW64. For native EXE evidence see [14D](COMPATIBILITY_MATRIX.md).
No candidate binary or application source changed.

## Reproduce

Verify the ZIP hashes independently against the 14B record. From the
repository root in PowerShell 7 on an interactive desktop, run

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk1.8.0_101'
.\scripts\Test-PackagedFunctions.ps1 -ReleaseDirectory target\releases\2.0.0-rc.1-042f993ad1
```

Use a short ASCII checkout path with writable NTFS temporary storage.
Keep the desktop available for native picker and Swing focus tests.
The runner writes a fresh target/func-* tree with CSV and per-process
stdout and stderr. It runs four portable workflow steps in order and
discovers functional checks from the test tree. It excludes the dedicated
Ownership, Recovery and Transaction matrices reserved for 14G.

## Results

| Cases and checks | x86 | x64 |
| --- | --- | --- |
| START, PORT, SAVE, HISTORY, VIEW · create, reopen, history, moved | 4/4 | 4/4 |
| START, SAVE, SWITCH · Startup, Lifecycle, Dialog, FileMenu, PortableRuntime | 5/5 | 5/5 |
| INPUT, DROP, MENU, SORT, MOVE, DELETE, HISTORY, KEYS · Model, SessionEditing, Xml, Editing, LinkOrder | 5/5 | 5/5 |
| TYPES, BATCH, QUEUE · BatchLauncher, TargetLauncher, MixedRun | 3/3 | 3/3 |
| PREF, LOG, HELP · Settings, Diagnostics, Help | 3/3 | 3/3 |
| **Total process checks** | **20/20** | **20/20** |

The local record `target/func-6249891b93/results.csv` contains 19 checks
per architecture. MixedRunCheck was added after discovery and run separately
on both of those same extractions with assertions enabled. Both exited zero.
See `x86/linkmanager.ui.swing.MixedRunCheck.out` and its x64 counterpart
under that directory. No final .err file contained output. Future runs
discover MixedRunCheck automatically. Counts describe test processes,
not individual requirements or manual acceptance.

### Cross-feature observations

- Created the default session, renamed the tab, saved on exit and reopened.
  Hid Type, renamed the tab again and canceled New, Open, Save and Exit in
  succession. Verified the pending name after each, used Undo and Redo
  previews, confirmed Save and observed the notification. Canceled then
  confirmed Undo All, verified both histories disabled and discarded the
  restored opening state on exit.
- Moved the closed application directory to Relocated LinkManager. On restart
  the tab was Saved café and the Type and Target visibility choices were
  false and true respectively. Both runtimes completed five editing trials.
  These development-host observations do not replace the 14H timing record.
- MixedRunCheck used the list's R action on six individual rows and a
  sorted two-section selection. A recording adapter received the URL,
  missing path, file, folder, UNC share and command in visible order.
  Dispatch continued after the injected failure. The summary reported five
  accepted, one failed and zero skipped. Selection, clean history and saved
  XML bytes were preserved. TargetLauncher separately exercised native
  application, shortcut, shell executable and console behavior.

### Attempts and limits

The initial runner duplicated the package prefix in `target/func-dbc75b794c`.
Exclude those class-loading errors. The corrected run in
`target/func-7751ae6fe0` passed 32 of 34 executions. Both EditingCheck
processes failed looking up a list command. See [E01](DEFECT_REGISTER.md)
for the focus precondition and retest. No production defect was confirmed.

Continue with [the manual checklist](MANUAL_REGRESSION.md). The controlled
adapter did not contact a share, display a file or open a browser. C4
requires an authorized real test share. Check physical focus, gestures,
denied settings writes, actual destination behavior and offline Help
independently. No human sign-off or clean-machine coverage is implied.
The [14D blockers](DEFECT_REGISTER.md) remain open. Proceed to authentic
legacy conversion in 14F using isolated copies.

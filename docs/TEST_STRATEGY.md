# Link Manager 2.0 Test Strategy

Use the [functional requirements](FUNCTIONAL_REQUIREMENTS.md) for expected behavior, the [release gates](NON_FUNCTIONAL_REQUIREMENTS.md) for pass criteria, and the [technical design](TECHNICAL_DESIGN.md) for fault boundaries and test interfaces.

## First prototype

### Phase 1 through Phase 5 checks

From the repository root in PowerShell, set JAVA_HOME to the Java 8 JDK. These are standalone assertion harnesses. Maven test compilation alone does not execute them. Use the actual local repository path if Maven is configured to use another location.

```powershell
.\mvnw.cmd test-compile
if ($LASTEXITCODE) { throw "Build failed" }
$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
$jna = Join-Path $HOME '.m2\repository\net\java\dev\jna\jna\5.18.1\jna-5.18.1.jar'
$sqlite = Join-Path $HOME '.m2\repository\org\xerial\sqlite-jdbc\3.49.1.0\sqlite-jdbc-3.49.1.0.jar'
$cp = "target\classes;target\test-classes;$jna;$sqlite"
& $java -ea -cp $cp linkmanager.ui.swing.LinkOrderCheck
if ($LASTEXITCODE) { throw "Editing regression" }
& $java -ea -cp $cp linkmanager.storage.session.OwnershipCheck
if ($LASTEXITCODE) { throw "Ownership regression" }
& $java -ea -cp $cp linkmanager.storage.session.TransactionCheck
if ($LASTEXITCODE) { throw "Transaction regression" }
& $java -ea -cp $cp linkmanager.storage.session.RecoveryCheck
if ($LASTEXITCODE) { throw "Recovery regression" }
& $java -ea -cp $cp linkmanager.storage.session.StartupCheck --aliases
if ($LASTEXITCODE) { throw "Startup regression" }
& $java -ea -cp $cp linkmanager.storage.session.LifecycleCheck --aliases
if ($LASTEXITCODE) { throw "Runtime lifecycle regression" }
# Interactive desktop only. Opens an isolated frame and drives three owned pickers.
& $java -ea -cp $cp linkmanager.platform.windows.FileMenuCheck
if ($LASTEXITCODE) { throw "File menu regression" }
# Interactive Windows desktop only. Briefly displays four self-driven native dialogs.
& $java -ea -cp $cp linkmanager.platform.windows.DialogCheck
if ($LASTEXITCODE) { throw "Native dialog regression" }
```

Initial passing environment was Windows build 26300, amd64 Java 1.8.0_101-b13, JNA 5.18.1 and local NTFS. Use an isolated writable temporary directory that allows hard links and child JVMs. The parent exercises competing opens, mapping via a new channel, deletion, rename and atomic replacement around a child save. It also kills the owner after a simulated partial overwrite and a complete undecided write. Reopening via a hard link must restore the exact original. Windows may need a short interval to release a killed process's file objects. Additional cases cover pending edits, failed switches, pre-existing readers and writers, custom paths, startup prompts through scripted answers, broken rollback data, denied staging, successful retries and independent sessions.

Phase 2 adds 36 isolated transaction trials. The harness shortens an actual write, raises exceptions at I/O boundaries including immediately before flush, and halts child JVMs without shutdown hooks. It compares prior bytes, checks pending edits and retry, verifies a single interrupted candidate after repeated reopen, and verifies committed bytes and the decision watermark. It interrupts initial creation, normal write and rollback, blocks repair, tests concurrent owners and delays checkpoint. Independent storage simulations remove the ledger, corrupt a digest, replace a file, or revert a committed target. A second program directory rejects partial marked XML and demonstrates the complete undecided XML limitation.

Phase 3 uses RecoveryCheck to measure publication from the first edit with two 20-tab, 100-section, 5,000-link sessions. Keep editing every 100 ms until the first durable image appears. Require the first and final samples within ten seconds, validate the decoded final state and compare saved XML and startup settings. Check successful and rejected switches, failed retirement, deferred INI publication, Undo, Undo All, stale worker fencing, a failed capture and automatic retry. Exercise v1 migration and six commit/rollback cases with and without newer edits or Undo. Hold independent leases in two JVMs. Halt one with a capture deletion still uncommitted, claim and release its last complete image and verify the other owner's capture survives.

Phase 4 scripts the prompt interface with real handles, SQLite, Unicode destinations and halted child JVMs. StartupCheck covers portable directory moves, missing defaults, repeated import, contention, suppression of recovery, retry, cancellation, recovery before parsing, decline into fallback, exact consumption with concurrent orphans, Phase 2 handoff, confirmed replacement of empty and populated files, same-handle reuse and synthetic legacy conversion. Interrupt a recovery write before commit on existing and new targets, and after commit before INI publication. Verify prior bytes or prior absence, one eligible offer after rollback, and the committed path without a repeat offer after commit. Omit --aliases only on systems where hard links are unavailable. DialogCheck uses only its own uniquely titled test windows and verifies native Open, Save As without file creation, selection of a held name, Unicode paths and cancellation.

Repeat with the packaged UI, the real 1.0 fixtures, existing mapped views, alternate drives, removable media, junctions, symlinks, synced directories and two SMB clients. Test parent renames and disconnects. Repeat on each target Windows version and architecture. Inject driver-level flush failures, disk exhaustion, torn sectors, loss of directory entries and power cuts on each volume separately. Process termination and simulated device divergence alone cannot establish media durability. Qualify the ten-second bound on the reference workstation under sustained launch and Save load. Exercise the complete interactive Swing sequence, including keyboard navigation and modal focus, separately from the scripted prompt and native dialog checks.

On Windows 11 x64 with Java 8u101 (`1.8.0_101-b13`), build a two-process console harness against synthetic session files on local storage. Probe JNA in `platform.windows` with a read/write `CreateFileW` handle and share mode zero. Hold that actual file handle through write, truncate, flush and readback. From a second process, test pre-existing content handles, competing reads and writes, mapped access, rename and replacement, including through aliases. Verify that access resumes after release or process termination.

Extend the harness in `storage.session` to stage exact prior bytes in a program-local ledger before mutation. Probe SQLite JDBC behind the internal `storage.ledger` contract. Inject denial before mutation, short writes, failures during flush and rollback, and termination immediately before and after durable commit. Verify byte equality, identity, restart outcome and recovery eligibility. Repeat from a second portable origin with the original ledger unavailable, including a complete uncommitted XML image. Record which states that origin can actually detect. Keep native and ledger types inside their adapters so either candidate can be replaced independently.

### Runtime File coverage

LifecycleCheck uses scripted answers, synthetic sessions, real Windows ownership and SQLite failure triggers. It checks failed Save before each command, blocked discard, rollback after failed generation exchange, provisional discard, conversion, alias reopen and replacement, history and shutdown. Child JVMs halt before and after destination commit. Verify the startup selection, restored or committed bytes and recovery eligibility together. Omit --aliases only on hosts that prohibit hard links.

FileMenuCheck invokes menu items on the EDT, checks accelerator assignments, drives New and repeated Open including the held file, sends a conflicting close event, verifies tab refresh and Undo, and closes the window. Manually verify physical keystrokes, focus restoration, prompt dismissal, drag and drop after switching, and multi-monitor behavior. Repeat the storage and timing gates on the supported release matrix.

## Verification coverage

| Layer | Cases and evidence |
| --- | --- |
| Model and application | Mirror the proposed Java packages. Use immutable snapshots, fake ports and a controllable clock for ordering, section edits, undo after Save, pending edits, transition failures and stale callbacks. Verify that startup errors show the path and reason, lock failure suppresses recovery, Cancel aborts, and only a successfully opened replacement changes settings. |
| XML and 1.0 conversion | Round-trip all four target types, Unicode, duplicate names, empty sections and quoted arguments. Reject incomplete, unsupported and structurally invalid XML and external entity resolution. Check blank and populated 1.0 conversion, separator boundaries, retained tabs, ordered CUSTOM_VAR reporting and exact preservation of original bytes. Use the private 1.0 source and samples only as local references. Use synthetic or sanitized fixtures in the repository and controlled targets for launch tests. |
| Windows storage and recovery | Exercise each confirmed-write boundary with process kills and simulated sudden power loss, including separate program and session volumes. Verify exact prior bytes before reopening an affected uncommitted file, and verify durable committed bytes and replay of settings and retirement effects after commit. Exercise the startup error flow when reconciliation is blocked. Test Save As cancellation and denial, and verify successful recovery retires the exact backup at its origin while independent backups remain eligible. |
| Capture and responsiveness | Use 20 tabs, 100 sections and 5,000 links. During continuous editing and concurrent Save and launch, record edit, sampling and durable publication times. Require a complete usable capture covering each still-pending revision within 10 seconds. Verify capture leaves saved bytes and the startup path intact. Run five trials per NFR-05 action and record every timing. |
| Swing and launch | Check menus, focus, shortcuts, drag-and-drop, Undo, offline Help, and notifications across logging levels. Right-click a section header and verify that **Add Link** inserts into the clicked section, including when it is empty or another section is selected. Verify that the active sort is preserved. Verify name-only link rows, interactive selection checkboxes if present, and a prefilled **Edit Link Target** dialog from the link context menu. Verify that accepting edits updates the target and canceling preserves it. Use controlled PATH, WEB, APP and CMD entries to verify visible-order dispatch, continuation after failures, and per-link activity guards. WEB goes to the default browser, which controls tab or window placement. Multiple CMD entries share one visible console and pause once after the last command. |

## Release qualification

Test the actual portable ZIP as a standard user on clean systems without a separately installed Java runtime. Verify first run, Save, restart, legacy conversion and representative launches. With default startup and no local session, exercise Create, Import, and Cancel. Verify a blank local session and unchanged default setting after Create, and verify that successful import via the Windows file picker remembers the opened path across restart. Try an invalid or locked file and cancel the picker, checking that both return to the prompt with settings intact. Extract to a path with spaces and Unicode, inventory persistent files, and move the closed program directory to check local defaults and settings. Verify that quoted and unquoted custom startup paths containing spaces resolve to the same file, and that unmatched quotes produce a settings diagnostic. Repeat ownership and durability tests on representative local, removable, synced and network storage, including a second SMB client. Record revision, package checksum, exact runtime and dependency builds, OS and architecture, storage, fixture revision, timings and evidence by gate.

Windows 11 is the initial environment. Windows 7 SP1, 8, 8.1 and 10 remain targets pending qualification. Prioritize x64 and assess x86 feasibility, recording native x86 results separately from WoW64. The public runtime and exact JNA and SQLite JDBC versions remain subject to qualification.

## Editing regression

Compile both Java source trees into a fresh directory using Java 8 and UTF-8. Run linkmanager.ui.swing.EditingCheck with assertions enabled, the project dependencies and an interactive Windows desktop. This standalone check creates a disposable program directory and synthetic session. It exercises XML round trips, atomic undo, selection and menus, inline actions, folder enumeration and five trials with 20 tabs, 100 sections and 5,000 links. It uses the actual File Save prompt, observes the success notification and checks the recovery ledger before saving.

Run alongside LinkOrderCheck, OwnershipCheck, TransactionCheck, RecoveryCheck, StartupCheck, LifecycleCheck --aliases, DialogCheck and FileMenuCheck. See PHASE_6.md for observed development results and outstanding interaction checks. During manual verification use disposable sessions only. Never run the synthetic commands.

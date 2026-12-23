# Link Manager 2.0 Test Strategy

Use the [functional requirements](FUNCTIONAL_REQUIREMENTS.md) for expected behavior, the [release gates](NON_FUNCTIONAL_REQUIREMENTS.md) for pass criteria, and the [technical design](TECHNICAL_DESIGN.md) for fault boundaries and test interfaces.

## Automated checks

Run the first three checks on a headless JVM. They need no Windows session handles. The remaining nine checks require a Windows development machine. Use a desktop session for Swing and native dialogs. The [manual checklist](#manual-editing-acceptance) covers physical interactions, accessibility and workflow evidence.

| Suite | Coverage |
| --- | --- |
| ModelCheck | Immutable snapshots, typed targets, argument boundaries and stable display order |
| SessionEditingCheck | Individual commands, stale revisions, Undo and Redo, clean and pending states |
| XmlCheck | XML round trips of the same edits, current classification and blank legacy conversion |
| LinkOrderCheck and EditingCheck | Drop behavior, persistence, menu labels, shortcuts, notification scrollback, inline editing, folder enumeration and timed Swing trials |
| OwnershipCheck, TransactionCheck, RecoveryCheck, StartupCheck and LifecycleCheck | Real file handles, crash recovery, committed effects, startup and session switching |
| DialogCheck and FileMenuCheck | Native picker behavior, file menu transitions and cancellation |

### Running the checks

From the repository root in PowerShell, set JAVA_HOME to the Java 8 JDK. These are standalone assertion harnesses. Maven test compilation alone does not execute them. Use the actual local repository path if Maven is configured to use another location.

```powershell
.\mvnw.cmd test-compile
if ($LASTEXITCODE) { throw "Build failed" }
$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
$jna = Join-Path $HOME '.m2\repository\net\java\dev\jna\jna\5.18.1\jna-5.18.1.jar'
$sqlite = Join-Path $HOME '.m2\repository\org\xerial\sqlite-jdbc\3.49.1.0\sqlite-jdbc-3.49.1.0.jar'
$slf4j = Join-Path $HOME '.m2\repository\org\slf4j\slf4j-api\1.7.36\slf4j-api-1.7.36.jar'
$cp = "target\classes;target\test-classes;$jna;$sqlite;$slf4j"
foreach ($check in 'model.ModelCheck','application.session.SessionEditingCheck','storage.xml.XmlCheck') {
    & $java -ea '-Djava.awt.headless=true' -cp $cp "linkmanager.$check"
    if ($LASTEXITCODE) { throw "Regression in $check" }
}
# Windows checks use disposable sessions.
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
& $java -ea -cp $cp linkmanager.ui.swing.EditingCheck
if ($LASTEXITCODE) { throw "Swing editing regression" }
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
| Swing and launch | Check menus, focus, shortcuts, drag-and-drop, Undo, offline Help, and notifications across logging levels. Right-click a section header and verify that **Add Link** inserts into the clicked section, including when it is empty or another section is selected. Verify that the active sort is preserved. Verify name-only link rows, interactive selection checkboxes if present, and a prefilled **Edit Link** dialog from the link context menu. Verify that one undo restores both name and target after editing them together and canceling preserves both. Use controlled PATH, WEB, APP and CMD entries to verify visible-order dispatch, continuation after failures, and per-link activity guards. WEB goes to the default browser, which controls tab or window placement. Multiple CMD entries share one visible console and pause once after the last command. |

## Release qualification

Test the actual portable ZIP as a standard user on clean systems without a separately installed Java runtime. Verify first run, Save, restart, legacy conversion and representative launches. With default startup and no local session, exercise Create, Import, and Cancel. Verify a blank local session and unchanged default setting after Create, and verify that successful import via the Windows file picker remembers the opened path across restart. Try an invalid or locked file and cancel the picker, checking that both return to the prompt with settings intact. Extract to a path with spaces and Unicode, inventory persistent files, and move the closed program directory to check local defaults and settings. Verify that quoted and unquoted custom startup paths containing spaces resolve to the same file, and that unmatched quotes produce a settings diagnostic. Repeat ownership and durability tests on representative local, removable, synced and network storage, including a second SMB client. Record revision, package checksum, exact runtime and dependency builds, OS and architecture, storage, fixture revision, timings and evidence by gate.

Windows 11 is the initial environment. Windows 7 SP1, 8, 8.1 and 10 remain targets pending qualification. Prioritize x64 and assess x86 feasibility, recording native x86 results separately from WoW64. The public runtime and exact JNA and SQLite JDBC versions remain subject to qualification.

## Editing development evidence

These are historical results for the initial editing implementation. Later checks added Redo, action descriptions and separate model and XML suites. Physical input and accessibility still require manual evidence.

| Area | Implemented behavior | Evidence and remaining checks |
| --- | --- | --- |
| Tabs | Add Tab, Rename Tab, Delete Tab, Delete All Sections and Links, automatic names, Default replacement, confirmation for populated tabs and clearing | Creation and undo through Swing, model clear/delete/rename. Manually check all tab popup confirmation paths. |
| Sections | Add Section after manual anchor, Rename Section, Delete Section and Merge, Delete Section and Links | Model splits, adjacent and nonadjacent deletion, leading repair and undo. Exercise both popup choices manually. |
| Links | Add Link, Edit Link, PATH/WEB/APP/CMD, browsing, ordered literal arguments | Target model edits, Unicode, XML, invalid addresses, empty and quoted arguments. Manually check picker navigation and all target-type transitions. |
| Selection | Ctrl/Shift selection, same-kind filtering, right-click targeting, section clicks select the header and its links, Ctrl+A selects the section then the entire tab including headers, Delete button and Delete Selected Links | Scripted mixed and staged selections, popup visibility and canceled deletion. Check physical modifier gestures, menu focus and text entry. |
| Movement | Move to Tab with optional section, same-tab link drops, header boundary relocation | Model cross-tab moves, Swing drop helper, atomic undo. Check pointer hit testing at edges and empty destinations under each sort. |
| Window layout | Move and resize the frame, drag the notification divider and reopen. Repeat maximized and with a disconnected monitor. | Check restored bounds, accessible title bar, divider position and unchanged session history. |
| Columns | Toggle Type and Target individually and together across tabs. Resize the dividers and hover over a clipped target. Hide both columns, exit immediately, reopen, then show both and verify restored widths and preserved INI settings. | Verify fixed headers, full-width section names, retained selection, and no pending edits from visibility changes. |
| Sorting | Per-tab Custom, Name, Type and Target, stable ties, PATH then WEB then APP then CMD, checked menu item | Projection, tie order, persisted mode, selection restoration and sorted manual reorder. |
| Folder drops | One folder, immediate files only, deterministic names, asynchronous enumeration, revision and destination guards, optional tab naming | Empty, nested, Unicode, shortcut, missing directory and 302-file fixtures. Check Explorer drops and slow-share cancellation across Open and New. |
| Inline rename | Tab and link name overlays, Enter commits, Escape cancels | Scripted link actions. Check physical click timing and tab geometry at multiple DPI settings. |
| History | Undo and confirmed Undo All, compound commands publish once, Save preserves history | Exact snapshot comparisons, no-op and stale rejection, multiple saves, undo across save, switch behavior. |
| Persistence | Existing confirmed transaction, ownership, rollback, capture and startup recovery | XML round trips per model command, real Save and reopen, recovery image equality, lifecycle and fault-injection suites. Full interruption matrix per gesture remains untested. |

The Edit menu and relevant popups share commands. The section popup and section buttons share both deletion commands. Ctrl+Z undoes one edit, Ctrl+R prompts for Undo All, Ctrl+A stages selection, Ctrl+G or S adds a section, Ctrl+L adds a link and Delete confirms link deletion. File retains Ctrl+N, Ctrl+O, Ctrl+S and Alt+F4. This evidence excludes execution and Help.

### Original verification environment

Windows x64 build 26300, local NTFS, Java 8u101-b13 x64, JNA 5.18.1 and SQLite JDBC 3.49.1.0. Compiled both source trees directly with javac in a fresh target subdirectory without Maven clean. Used temporary synthetic fixtures. No target was launched.

The original EditingCheck exercised model and scripted Swing behavior. LinkOrderCheck covers movement and persistence. FileMenuCheck and DialogCheck exercise Windows dialogs. OwnershipCheck, TransactionCheck, RecoveryCheck, StartupCheck and LifecycleCheck with aliases cover native locking, failure injection, recovery and switching. The initial classpath omitted SQLite and sandbox hard links were denied. The corrected run used the local Maven dependencies and an interactive Windows process. A second-trial Ctrl+A failure exposed dependence on tab focus. List bindings now resolve the active list directly.

### Five trials in milliseconds

| Trial | Switch | Sort | Insert | Rename | Move 50 | Boundary | Undo | Undo All | Confirmed Save | Recovery |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 1 | 7 | 5 | 2 | 1 | 1 | 1 | 0 | 0 | 153 | 2113 |
| 2 | 2 | 5 | 1 | 1 | 1 | 0 | 0 | 0 | 131 | 2081 |
| 3 | 3 | 2 | 0 | 0 | 0 | 0 | 0 | 0 | 127 | 2048 |
| 4 | 4 | 2 | 1 | 0 | 1 | 0 | 0 | 0 | 118 | 2089 |
| 5 | 2 | 2 | 0 | 0 | 0 | 0 | 0 | 0 | 133 | 2105 |

20 tabs × 5 sections × 50 links. Zero indicates less than one millisecond. Switch and sort include synchronous Swing painting. Other editing timings include synchronous listeners. Save runs from automated confirmation to insertion of the success notification. Recovery includes polling and decoding the published XML after a tab rename. All observed switch and sort trials were below 500 ms, saves below 2 seconds and captures below 10 seconds. These are single-host development results. They exclude cold launch, physical input latency, batch progress and concurrent launch testing.

## Manual editing acceptance

**Decision** — Can this build safely edit and preserve sessions before Phase 7 adds execution? Use this checklist against the working tree. The earlier [development results](#editing-development-evidence) are separate evidence. No manual result is prefilled.

## 1. Prepare a safe Windows lab

1. Close development instances normally. Leave existing project data, settings and databases alone. Use a standard Windows account, local writable NTFS storage, Explorer and PowerShell. Keep the same PowerShell window open. Do not launch the old JAR, run Maven clean, use real sessions or dispatch any link.
2. From the repository root run the following. The [setup script](../scripts/New-EditingLab.ps1) expects the installed JDK 8u101 and cached JNA 5.18.1, SQLite JDBC 3.49.1.0 and SLF4J API 1.7.36. Supply `-Jdk 'C:\path to JDK'` if needed. It creates a fresh GUID folder under the Windows temp directory, compiles only main sources and generates synthetic files. It does not launch the app or modify the repository.

```powershell
git status --short
git rev-parse HEAD
$lab = .\scripts\New-EditingLab.ps1
$lab | Format-List
& $lab.Java -version
function Start-EditingLab {
    param([ValidateSet('lab','blank','recovery','scale')][string]$Area = 'lab')
    $dir = Join-Path $lab.Root $Area
    $arguments = '"-Dlinkmanager.programDir={0}" -cp "{1}" linkmanager.LinkManagerApp' -f $dir,$lab.Classpath
    Start-Process -FilePath $lab.Java -ArgumentList $arguments -WorkingDirectory $dir -PassThru
}
$primary = Start-EditingLab
$primary.Id
```

3. If compilation fails, a dependency is missing or the startup path is outside the printed root, **stop**. Record Blocked. Never substitute an everyday session. Open the printed root in Explorer. Keep `baseline.xml` closed and untouched. Use only files under this root. Each startup area has its own settings and recovery ledger. Wait for each File command to finish before the next one unless explicitly testing a race. Do not move or edit open XML, ledger, settings or lock files.
4. Record tester, date, Git hash **and dirty status**, Java and OS build, local drive, display scaling, input device and lab path in your run notes. Copy `results.csv` and notes outside Temp before cleanup. Use one row per case and record each repeated variant in Actual. Run the interaction checks at normal scaling, then repeat inline and drop checks at a second available scale.
5. **Pass** requires every expected observation and repeat. **Fail** means an observed mismatch, even if intermittent. **Blocked** means an unmet prerequisite or a race you could not trigger. **Not run** means untouched. Never count Blocked as Pass. Record exact before/after, chosen command, active sort, screenshot or video, notification and issue ID. Stop dependent cases after data loss, unexpected writes or a broken baseline.

## Opening baseline and reset procedure

### A01 Verify opening state

1. Check Notifications for the absolute `lab\session.xml` under this run. Select Work. Open Edit and then File > Save.
2. Compare the entire list with the following table. Each bold name represents a header. Entries are shown in manual order unless specified.

| Tab | Sections and links |
|---|---|
| Work · Custom | **Alpha** Zulu, Bravo, Echo, Able, Charlie · **Beta** Mike, Foxtrot · **Gamma** Hotel · **Vacant** empty |
| Archive · Name | **Incoming** Kilo · **Later** empty |
| Tab 1 · Custom | No headers or links, automatically named |

**Pass:** Three tabs in this order, 4 Work headers, 8 Work links and 1 Archive link. Only link names appear. Undo and Undo All are disabled. Save reports no changes. No recovery, migration or creation prompt appears.

### A02 Establish the reset and undo rule

1. Rename Zulu to Probe via Edit. Cancel Ctrl+S. Verify Probe remains and Undo is available.
2. Press Ctrl+Z once. Confirm Zulu returns, Undo becomes unavailable and Ctrl+S reports no changes.
3. Check that Redo previews the rename. Press Ctrl+Y and verify Probe returns. Undo must preview the same rename. Check that both notifications describe the original action.
4. Undo again. Repeat using a canceled rename and an unchanged rename. Neither should enable Undo or remove Redo. Rename Zulu to Marker and check that Redo becomes unavailable. Undo the marker rename.

**Pass:** Only accepted edits created history. Disabled items have no action description. No save occurred.

**Reset between cases:** Start each independent case from A01 unless directed otherwise. After each accepted operation inspect the result, then undo **once** and verify the entire prior state, including memberships, selection where possible, sort and other tabs. For staged cases finish the sequence first and undo in reverse. Canceled, invalid and no-op attempts must preserve selection, pending state and history. Test this with a prior marker rename if uncertain. After an unsaved sequence Ctrl+R and confirmation restore opening state. After a save, Undo All can itself be pending. To obtain a clean baseline after persistence tests, copy the closed master `baseline.xml` to a **new** filename under lab in Explorer, Ctrl+O that copy and verify A01 with the new path. Never open the master. If a crash occurs preserve the run and create a fresh lab for unrelated cases.

## 2. Tabs and inline editing

### T01 Insert, append and name tabs

1. Right-click Work > Add Tab. Inspect the tab order, selected tab, sort and list.
2. Undo. Focus Archive on the tab strip and use Edit > Add Tab. Undo.
3. Right-click unused strip space and Add Tab. Widen the window if necessary. Undo.

**Pass:** New empty Custom tab named Tab 2 is selected after Work, after Archive, then at the end respectively. Existing Tab 1 is unchanged. Each Undo removes just that tab.

### T02 Rename tabs and handle duplicates

1. Right-click Archive while Work is active. Rename Archive to Work. Inspect both tabs by contents. Undo.
2. Select Archive, Edit > Rename Tab. Enter `Résumé & <雪>`. Undo.
3. Repeat with blank, spaces and Cancel. Try the existing explicit name Archive.

**Pass:** Only the intended tab changes. Duplicates and Unicode are accepted. Blank input is rejected. Cancel and unchanged explicit names create no edit.

### T03 Deliberate second click on both names

1. Single-click Archive. Wait over two seconds. Confirm no text field. Click its name twice about 800 ms apart, without dragging. Replace the text and press Escape.
2. Repeat and press Enter. Undo. Repeat with spaces only, then correct the name and commit. Undo.
3. Repeat on the **text** of Bravo in Work. Try a fast double-click and a second click on a different row. Check focus, field position and scrolling at both display scales.

**Pass:** Single clicks select normally. A deliberate second click on the same name opens a field containing the original text. Escape leaves no edit. Enter commits one valid rename. Whitespace cannot commit. No other item changes or launches. The field is usable and correctly positioned.

### T04 Delete an empty or populated tab

1. Delete Tab 1 via its popup. Undo.
2. Delete Archive via Edit with Archive active. Cancel. Repeat and confirm. Inspect Work and Tab 1. Undo.
3. Right-click a nonactive populated tab, request deletion and cancel.

**Pass:** Empty tab removal requires no populated-tab warning. Populated deletion always prompts. Cancel retains contents. Acceptance selects a surviving tab. Undo restores the original position, sort, name and links.

### T05 Clear a tab atomically

1. Right-click Work > Delete All Sections and Links. Cancel and recheck all rows.
2. Repeat and confirm. Inspect Archive. Undo once.

**Pass:** Work keeps its name and sort with zero rows. Archive remains intact. One Undo restores all four headers and eight links in order.

### T06 Delete the final tab

1. Start `$blank = Start-EditingLab blank`. Choose Create. Verify the path under blank and one empty Default tab. Rename it Last.
2. Add a PATH link named Only targeting `only.txt`. Check that a Default header appears. Delete Last, cancel, then repeat and confirm.
3. Undo once. Close this window using Discard for pending changes. Resume the primary lab.

**Pass:** Cancel retains Last and Only. Acceptance leaves exactly one empty Default tab with no headers. Undo restores Last, its header and Only together.

## 3. Selection, menus and keyboard

### K01 Select by kind and range

1. Click Zulu, Ctrl-click Echo, then Ctrl-click Zulu again. Shift-click Charlie from Echo after selecting Echo alone.
2. Ctrl-click Beta while links are selected. Ctrl-click Gamma. Select a link. Shift-select from Charlie through Hotel across headers.
3. Switch tabs and return. Try arrow keys and Shift+arrows. Observe focus and highlighted rows.

**Pass:** Ctrl toggles individual rows. Shift selects a range of the active kind. Selecting a header clears links and vice versa. No settled selection mixes kinds or points into another tab.

### K02 Check menus and right-click targeting

1. With Bravo and Echo selected, right-click Echo. Dismiss, then right-click Mike. Repeat with two headers. Right-click below the final row.
2. Compare Edit with each popup and with focus on the tab strip. Temporarily delete the two other tabs, confirming Archive deletion, inspect a single Work link, then Undo twice.

| Context | Required observations |
|---|---|
| One link | Add Link, Add Section, Edit Link, Move to Tab if possible, Select All and Delete Selected Links |
| Several links | Preserve selected group, omit Edit Link, retain eligible move and delete |
| Headers | Add Link, Add Section, Rename Section for clicked header, Select All and both section deletion choices in popup. No link target or move |
| Empty list space | Creation commands without stale selection actions |
| Tab | Add, Rename, Delete, clear contents and checked Sort mode |
| Only one tab | No Move to Tab |

**Pass:** Right-click on a selected row preserves its group. An unselected row becomes the sole target. No command acts on a previously selected row. Edit reflects focus and current selection. Ignore Run and Help behavior for this phase.

### K03 Staged Ctrl+A and reset

1. Click Echo and press Ctrl+A. Press Ctrl+A again. Click Beta and press Ctrl+A. In both Edit and the list popup, check Select Links in Section and Select All separately.
2. From a new first-stage selection, separately try clicking Mike, switching away and back, moving focus away and back, and invoking a canceled Add Link. Press Ctrl+A after each. Re-establish the starting selection before each variant.

**Pass** Ctrl+A selects the current header and its links, then every row. After reset it starts with the current section. Select Links in Section selects just its links. Select All selects every header and link immediately. Selection creates no history.

### K04 Shortcut routing and text safety

1. Focus the list. Invoke Ctrl+G, S and Ctrl+L individually. Cancel each prompt. Compare shortcut labels in menus. Verify Delete on links asks for confirmation. Press Delete on a header.
2. In a rename field and each link-dialog text field, use Ctrl+A, Delete, type `S R`, press Ctrl+G, Ctrl+L, Ctrl+Z, Ctrl+Y and Ctrl+R. Cancel the dialog. Repeat in an inline field.
3. Navigate dialogs using Tab, Shift+Tab and arrows. Use Ctrl+Tab to leave multiline text fields if needed.

**Pass:** Each list command fires once. Ctrl+G and S both add sections, Ctrl+L adds a link. Menus show the primary binding. Header Delete cannot remove links. Text selection and editing stay local. No session operation fires during text entry. All required controls can be reached and canceled by keyboard.

## 4. Section operations

### S01 Split at the manual anchor

1. Select Bravo. Press Ctrl+G and enter Split. Inspect Alpha and Split. Undo.
2. Select Alpha’s header. Press S and add Start. Undo. Right-click blank list space and add End. Undo.
3. Repeat the Bravo split under Name sort. Return to Custom to inspect stored order. Undo the sort changes and split in reverse.

**Pass:** Alpha retains Zulu and Bravo. Split receives Echo, Able and Charlie, displayed as Able, Charlie, Echo under Name. Start immediately follows Alpha and receives all five links. End is empty after Vacant. Other sections stay intact.

### S02 Rename one header and validate

1. Select Beta and Gamma together. Right-click Beta > Rename Section and enter Alpha. Undo.
2. Use Edit on Gamma to rename it `Δ & <Group>`. Undo. Try empty input, spaces and Cancel for both creation and rename.

**Pass:** Only the targeted header changes. Its links and position remain fixed. Duplicate names work. Invalid and canceled input produces no edit.

### S03 Merge headers without losing links

For each row below start from A01. Ctrl-click the specified headers, right-click one selected header > Delete Section and Merge. Cancel first, verify selection, then confirm. Check all counts and undo once.

| Selected | Expected in Custom |
|---|---|
| Beta | Alpha’s five, then Mike and Foxtrot. Gamma retains Hotel. Vacant remains |
| Alpha | New Default holds Alpha’s five. Beta, Gamma and Vacant unchanged |
| Beta + Gamma | Alpha holds all eight in original order. Vacant remains |
| Alpha + Gamma | Default holds five. Beta holds Mike, Foxtrot, Hotel. Vacant remains |
| All headers | One Default with all eight in original order |

**Pass:** Each row matches, with no missing or duplicate links. Repeat Beta under Name and verify its seven combined links sort together. Return to Custom to confirm manual order.

### S04 Delete headers with original memberships

1. Select Beta and Gamma. Choose Delete Section and Links. Cancel, then confirm. Undo.
2. Repeat with Alpha and Gamma, then only Vacant, then all headers. Undo once after each.

**Pass:** Respectively retain Alpha and Vacant with five links, Beta and Vacant with two, the first three headers with eight, then no rows. Cancellation preserves selection. No neighboring section is consumed.

## 5. Link creation, targets and deletion

### L01 Verify every insertion point

For each variant add a PATH link named New targeting `new file.txt`. Verify its position and undo. Use Edit after selecting Bravo, Ctrl+L after selecting Mike, the link popup on Echo, the header popup on Beta, the popup on Vacant, empty space below Vacant, then Ctrl+L on empty Tab 1.

**Pass:** New appears after Bravo, after Mike, after Echo, before Mike, alone in Vacant, at the tab end in Vacant, then under a newly created Default header. Undo of the final variant removes both link and header. Canceling any dialog adds neither.

### L02 Round-trip each target type

1. Use a fresh working copy of the baseline. Add the examples below into Vacant in order, selecting the previous link before the next addition. Enter values literally without Markdown backticks. Never launch them.
2. For each, reopen Edit Link and inspect every field. Cancel. Save with Ctrl+S and confirm. Close normally, restart with `$primary = Start-EditingLab` and inspect again.
3. Close normally before inspecting the saved XML read-only. Compare decoded values, including spaces and argument order. Relaunch and reset with a fresh baseline copy.

| Name and type | Input |
|---|---|
| Local & 雪 · PATH | `C:\Unavailable Folder\雪 & notes.txt` |
| Relative · PATH | `..\portable files\tool.lnk` |
| Network · PATH | `\\server.invalid\share\folder name\item.txt` |
| Site · WEB | `https://example.invalid/a%20b?x=1&y=2` |
| App · APP | Executable `tools\demo app.exe`. Add four arguments separately, in order — empty string, `"two words"` including quotes, `A&B`, then one space + `end` + one space. Working directory `work folder` |
| Shell · CMD | `echo "A & B" \| find "A" > "out file.txt"` with one additional space at each end |

**Pass:** Name-only list rows, exact type and decoded text after reopen, four distinct APP arguments including an empty first one. No existence check, normalization, network connection requirement or dispatch. XML escaping is expected.

### L03 Validate and browse

1. Try blank or whitespace-only names and targets, `ftp://example.invalid`, `https://`, `http://bad host` and a PATH with an illegal `?`. Correct each rejected value and cancel.
2. Try a valid HTTP URL and undo. Browse to Inbox’s A.txt and the Inbox folder separately. Cancel the picker after choosing a previous value. Try APP executable Browse and Choose directory using disposable files and folders. Leave the working directory blank once.
3. Add, edit and remove individual APP arguments, including a blank one. Cancel the entire form.

**Pass:** Invalid values prompt for correction without history. Valid syntactic values work offline. Cancel retains prior values. Blank optional directory and empty argument are allowed. Browse does not execute or open the selected target.

### L04 Change target types without changing identity

1. Inspect Echo via its popup. Verify executable, empty argument, quoted second argument and directory against A01’s fixture. Cancel.
2. Under Type sort, change Echo via Edit > Edit Link to WEB using L02’s URL. Confirm, inspect its position and reopen the dialog. Undo once.
3. Repeat APP → CMD, CMD → PATH, PATH → APP and WEB → PATH using suitable L02 examples. Cancel first, then accept each transition and undo it.
4. Rename Echo through the popup, then through Edit. Check the arguments and directory after each rename. Undo each.

**Pass:** Applicable controls change with type. No stale APP data remains on another type. Echo keeps its name during target edits and keeps its complete target during renames. Sorting and selection follow it. Undo restores the original fields and position. Verify stable IDs in P01.

### L05 Confirm link deletion through each entry point

1. Select Bravo. Click the Delete button, cancel, repeat and accept. Undo.
2. Ctrl-select Echo, Mike and Hotel. Use the popup Delete Selected Links. Cancel, verify all three still selected, then confirm and undo.
3. Repeat via keyboard Delete and Edit. Delete all Beta links with Ctrl+A from Mike. Undo. Select a header and check the button.

**Pass:** Every link deletion prompts exactly once. The three-link case leaves four Alpha links, Foxtrot in Beta, empty Gamma and empty Vacant. Beta remains when emptied. One Undo restores each entire deletion. Header-only selection disables link deletion.

## 6. Sorting and movement

### M01 Compare every projected order

1. On Work choose Sort through Edit, then through the tab popup. Check the active radio item. Cycle through the table. Inspect Archive after each change.
2. Undo each change. Choose the already active sort again. Under Name rename Zulu to Aaron, inspect selection, then undo.
3. Rename Charlie to `bravo` under Name. Inspect the case-insensitive tie with Bravo. Undo.

| Sort | Alpha | Beta |
|---|---|---|
| Custom | Zulu, Bravo, Echo, Able, Charlie | Mike, Foxtrot |
| Name | Able, Bravo, Charlie, Echo, Zulu | Foxtrot, Mike |
| Type | Able, Zulu, Bravo, Echo, Charlie | Mike, Foxtrot |

**Pass:** All orders match. Archive stays Name. Gamma and Vacant stay fixed. Aaron moves first and stays selected. Bravo precedes bravo by manual order. Active-sort reselection adds no history.

### M02 Drag within one section

1. In Custom drag Charlie into the gap directly below Alpha. Undo. Drag Zulu after Charlie and before Beta. Undo.
2. Under Name select Bravo and Echo using Ctrl. Drag the selected group after Zulu. Check Alpha, Beta and the checked mode. Undo once, then revert Name.
3. Try dropping a single link in its original gap, above the first header and outside the list.

**Pass:** Custom supports first and last positions. The Name drag produces Custom with Alpha ordered Able, Charlie, Zulu, Bravo, Echo. Beta returns to manual Mike, Foxtrot. Both moved links remain selected. One Undo restores Name and the prior manual order. Invalid or unchanged drops create no edit.

### M03 Drag between sections

1. Under each mode drag Zulu directly below Beta, then undo. Drag Hotel below Vacant at the final list gap and undo.
2. Ctrl-select Bravo and Mike, drag them together below Vacant. Inspect both source sections, then use Custom to verify stored destination order. Undo any sort change before undoing the move.

**Pass:** Destination membership changes without switching sort. Zulu is manually first in Beta, displayed according to that mode. Hotel leaves an empty Gamma. The group appears once in Vacant in source display order before sorting. Selection follows the links.

### M04 Move a boundary rather than a block

1. In each sort mode drag only the Beta header to the gap immediately **after Bravo**. Inspect Alpha and Beta, then choose Custom if needed. Undo the inspection sort first and the boundary second.
2. In Custom drag Beta after Foxtrot. Undo. Drag Alpha after Bravo. Undo.
3. Drop a header immediately before or after itself. Try dragging several selected headers as one block.

**Pass:** First move leaves Alpha with Zulu, Bravo and Beta with Echo, Able, Charlie, Mike, Foxtrot in manual order. The active sort remains in effect. Moving Beta after Foxtrot leaves Beta empty and adds Mike and Foxtrot to Alpha. Moving Alpha down creates a leading Default holding Zulu and Bravo. No orphaned links, unexpected block moves or history for unchanged drops.

### M05 Move to another tab

1. Select Bravo and Mike. Edit > Move to Tab. Choose Archive and Incoming. Cancel, inspect both tabs, then repeat and accept. Switch Archive to Custom to inspect stored order. Undo the inspection sort, then the move.
2. Repeat from the link popup using Archive and Tab end. Undo. Repeat using Tab 1 and Tab end. Undo.
3. Under Name select Able and Zulu in Alpha. Move them to Archive > Later, inspect in Custom, then undo in reverse.

**Pass:** Incoming displays Bravo, Kilo, Mike under Name and stores Kilo, Bravo, Mike. Tab end uses Later. Empty Tab 1 gains a Default section. The last pair stores Able before Zulu in source display order. Only moved rows leave the source. Targets remain intact. One Undo restores both tabs.

## 7. Explorer folder drops

### F01 Import into an empty automatic tab

1. Open Tab 1. Drag the **Inbox folder itself** from Explorer into its list. Wait for the notification.
2. Inspect all three links with Edit Link. Check the tab name and section. Undo once.

**Pass:** Tab becomes Inbox with Default containing A.txt, b two.txt, c☃.txt in that order. Each is an absolute PATH to the corresponding file. Neither Nested nor ignore.txt appears. The notification reports three imported links. One Undo restores empty automatic Tab 1.

### F02 Preserve explicit names and sorting

1. Rename Tab 1 to Personal. Drop Inbox. Undo only the drop. Repeat after explicitly renaming the tab to its current generated name in a fresh baseline.
2. Drop Inbox into populated Work directly below Beta under Name and Type separately. Inspect in Custom and undo back to baseline.
3. If available, copy a harmless test shortcut into Inbox, repeat F01 and inspect the fourth PATH. Use a fresh lab for subsequent runs if the fixture changed.

**Pass:** Explicit names survive, including an explicitly accepted generated name. Work never changes its name. Imported files belong to Beta, appear in deterministic manual order starting before Mike, and respect the active sort. A shortcut is stored as the .lnk file itself. Record the optional shortcut variant separately.

### F03 Reject empty, invalid and failed drops

1. Drop Empty into Tab 1. Try a single text file, then Inbox and Empty together.
2. If a controlled unavailable test folder exists, drop it and record the error. Do not change security permissions or disconnect a production share.

**Pass:** No links, section, rename or undo entry. Empty or unsupported drops produce useful feedback or a refused-drop cursor. An enumeration failure reports an error without a partial import. Record unavailable infrastructure separately.

### F04 Check responsiveness and stale results

1. Drop Large into empty Tab 1. Move the window and scroll while it loads. Wait for the count, inspect 0001.txt and 2000.txt, then undo once.
2. Retry, immediately switch to Work and stay there. Separately retry and commit a rename before enumeration finishes. If needed use a slower controlled test folder.
3. For a separate trial first create a disposable second session using Ctrl+N, then reopen the baseline working copy. Start another slow import and open the second session before it completes. Repeat with New. Inspect both sessions and Notifications after the worker finishes.

**Pass:** The successful batch imports 2,000 links once. The window remains interactive. A hidden destination at completion, changed revision or replaced session cannot receive a stale batch. A completed import **before** switching is a normal pending change and must trigger normal lifecycle handling. Mark a race Blocked if you cannot establish the order of events.

## 8. Persistence, history and lifecycle

### P01 Compare saved XML and identities

1. Start a fresh baseline copy, note its exact path, then rename Work to Projects, Beta to Queue and Bravo to `Web & 雪`. Edit Bravo’s URL to `https://example.invalid/new?a=1&b=2`. Move Hotel to Archive > Later. Set Projects to Type.
2. Ctrl+S > Cancel. Check all edits remain. To verify original bytes independently, exit using Discard, compare the closed working copy with baseline.xml using the commands below, then reopen and repeat step 1.
3. Confirm File > Save, wait for success, close normally and inspect the closed XML. Relaunch the same lab and compare the complete state. Reset with a new copy.

```powershell
# Replace the example with the actual closed file from Notifications.
$file = Join-Path $lab.Root 'lab\session.xml'
(Get-FileHash -LiteralPath $file).Hash -eq (Get-FileHash -LiteralPath "$($lab.Root)\baseline.xml").Hash
[xml]$saved = Get-Content -LiteralPath $file -Raw -Encoding UTF8
$saved.SelectNodes('//*[@id]') | Select-Object id,name,sort,targetType
```

**Pass:** Hash equality is True after canceled Save and Discard. Confirmed changes survive restart. IDs t1, d, b and h stay with Projects, Queue, Web & 雪 and Hotel respectively. Hotel is under Later, Gamma remains empty. The XML contains manual Alpha order z, b, e, p, c despite Type display. No duplicate IDs or changed unrelated targets. A new commit ID is expected.

### P02 Undo through multiple saves

1. From a newly opened baseline rename Zulu to First. Save and confirm. Rename First to Second. Save again. Rename Second to Third.
2. Ctrl+Z once. Try Ctrl+S. Ctrl+Z again. Try Save and cancel. Verify the current name.
3. Ctrl+R > Cancel, then Ctrl+R > OK. Inspect the opening state, history and pending status. Save and reopen.

**Pass:** First Undo restores Second and a clean state. Second Undo restores First and is pending relative to saved Second. Canceled Undo All leaves First. Confirmed Undo All restores Zulu, clears history and requires a confirmed save. Reopening after that save shows Zulu.

### P03 Switch, cancel, fail and switch again

1. Rename Zulu to Marker. Ctrl+N > Cancel at the pending prompt. Ctrl+O > Discard, then cancel the picker. Repeat Open > Discard choosing lab\invalid.xml. Dismiss any error or fallback without selecting another session.
2. Check Marker and Undo after every unsuccessful attempt. Alt+F4 > Cancel. Ctrl+Z once.
3. Ctrl+N to a new unused file in lab. Add a section, rename it and undo. Ctrl+O the previous copy. Repeat twice, alternating menu and keyboard. Test Add Link cancellation and a rename followed by Undo in each session.

**Pass:** Unsuccessful transitions retain the current path, original history and Marker. A successful New opens one empty Default tab. Successful switches clear prior history, update Notifications, and keep focus, menus and keyboard actions working exactly once. Restart loads the last successful path.

### P04 Verify ownership throughout editing

1. With the primary lab open and a pending rename, run `$other = Start-EditingLab` in the same shell. Verify the new process cannot acquire the same session. Cancel its fallback dialog.
2. Confirm Save in the original and try another second instance after save. Cancel it. Close the original normally, then restart and inspect the saved name.

**Pass:** No second writable owner while the first window is open. The original remains usable. After orderly close the session can reopen. Never select a production alternative. Continuous ownership during a write also relies on OwnershipCheck.

### P05 Save a revision while making a later edit

1. Start `$scale = Start-EditingLab scale`. Rename Page 1 to Saved. Confirm Ctrl+S. Before the success notification try an immediately available change such as Sort > Name.
2. If the later edit completed before success, invoke Save again and cancel. Exit using Discard, restart scale and inspect the stored tab and sort. Restore the initial fixture for performance testing by creating a fresh lab if necessary.

**Pass:** Saved persists, the later edit remains pending after the earlier success, and discarding it leaves Custom on restart. If Save finishes first, record the race as Blocked and reference RecoveryCheck’s save-race result. Never slow the disk by interfering with the transaction.

## 9. Recovery in an isolated process

**Safety:** Use only the separate recovery area. Do not interrupt a save, delete a ledger, power off the machine or terminate processes by image name. Run each interruption case with a fresh lab root by repeating `$lab = .\scripts\New-EditingLab.ps1`, preserving prior evidence. Use `$previous = $lab` before creating a new lab if you need to return to the old root. The launch function uses the current `$lab`.

### R01 Recover an unsaved compound edit

1. Run `$r = Start-EditingLab recovery`. Check `$r.Id` and Notifications for this run’s recovery\session.xml. Rename Work to Rescue, set Type and import Inbox into Tab 1. Verify three files. Do not save.
2. After the final edit wait 12 seconds. Check for recovery warnings. In Task Manager > Details match the **exact recorded PID** and command line containing this recovery directory. If uncertain stop the test. End only this disposable process without using the app’s Exit command.
3. Relaunch `$r = Start-EditingLab recovery`. Check source path and timestamp. Choose Cancel Startup, relaunch and choose Recover. Save As a fresh recovery\rescued.xml. Inspect the recovered tabs, links and sort. Exit normally.
4. Hash the closed recovery\session.xml against baseline.xml as in P01. Restart the recovery area and check the recovered selection.

**Pass:** Cancel Startup retains the offer. Recover opens Save As. The recovered copy contains the whole pending state. Original hash matches baseline. No repeat offer for that consumed snapshot. Waiting 12 seconds tests availability, not the ten-second deadline.

### R02 Decline an offered snapshot

1. In a fresh recovery lab repeat R01 with a single unsaved rename. Wait and terminate only its identified idle test PID.
2. Restart, choose Discard on the recovery prompt. Inspect the original and restart once more.

**Pass:** Original Work opens unchanged. The discarded snapshot is never offered again. Do this only with synthetic data.

### R03 Retire obsolete recovery after Undo and Save

1. In a fresh recovery area rename Work to Transient. Wait 12 seconds. Undo to Work. Verify Save reports no pending edits. Wait another 12 seconds and repeat the isolated idle interruption and restart.
2. In a separate fresh recovery area rename Work to Durable. Wait 12 seconds, save, wait for success and another 12 seconds. Repeat the idle interruption and restart.

**Pass:** Neither clean state offers stale recovery. The first shows Work and the second Durable. A stale offer, missing confirmed edit or invalid original is a blocking defect.

## 10. Scale, evidence and decision

### N01 Five daily-use trials

1. Use an untouched scale area. Verify 20 tabs, five headers per tab and 50 rows per header. Start a timestamped screen recording if permitted. Use a frame counter for subsecond measurements.
2. Time Page 1 → Page 2 from click to visible usable rows. Change Custom to Name and time to visible usable sorted rows. Confirm Group 1 begins Item 1, Item 10, Item 11. Restore Custom.
3. Insert a link, rename it, move several links, move a boundary, Undo and Undo All. Observe painting, focus, scrolling and keyboard response. Verify opening contents return.
4. Rename the first tab to a unique trial name. Confirm Save and time from confirmation to the success notification. Restore the opening snapshot, save if pending, select Page 1 and repeat for five total trials. Do not average misses away.

| Trial | Switch ms | Sort ms | Confirmed save ms | Interaction notes / evidence |
|---|---|---|---|---|
| 1 | | | | |
| 2 | | | | |
| 3 | | | | |
| 4 | | | | |
| 5 | | | | |

**Pass:** Each switch and sort ≤500 ms, each confirmed save ≤2,000 ms, no lost edits, duplicate actions or sustained UI stalls. Mark timing Blocked if measurement resolution is inadequate. Use instrumented EditingCheck and RecoveryCheck evidence for the ≤10-second publication deadline. Cold launch, batch progress and switching during launch remain separate release gates.

### N02 Reconcile and close

1. Close test windows normally. Verify no pending changes are silently lost. Keep failed lab directories intact. Copy results.csv, timing table, screenshots and defect notes to a durable location.
2. For each failure record ID, build, prerequisites, exact steps, expected and actual result, reproducibility, impact, evidence and retest build. After a fix rerun the case, neighboring workflows and relevant automated checks.
3. Review the [automated checks](#automated-checks) against the build tested. Require fresh automated evidence for denied writes, rollback faults, interruption during Save, ownership, stale recovery, save races and publication deadlines. Never induce real storage damage for manual acceptance.

**Pass:** Every case has an outcome and evidence. Any missing coverage has an owner and disposition. No real user data was used.

## Readiness for launch development

- Build / tester / date ____________________
- Pass ___ Fail ___ Blocked ___ Not run ___
- Exceptions, compensating evidence, owner and due date ____________________
- Decision **Proceed / Hold** ____________________  Reviewer ____________________

**Hold** for data loss, corruption, incorrect targeting, unconfirmed destructive changes, broken rollback or recovery, concurrent ownership, unintended dispatch, missing required commands, failed required workflows or unexplained timing misses. A required case without evidence remains open. Record automated evidence for hard-to-trigger races separately from manual results. Only proceed when required workflows pass, any remaining environment gaps have explicit reviewer disposition and no blocking defect remains. This decision covers entry into Phase 7 only.

## Batch launch development evidence

On Windows x64, local NTFS, Java 8u101 and JNA 5.18.1, compile the main and test trees with UTF-8 and run the following standalone classes with assertions enabled and the normal application dependencies. Use an interactive disposable Windows desktop with Windows PowerShell and WScript.Shell available. Do not reuse saved targets.

- `linkmanager.application.launch.BatchLauncherCheck` passed. A fake adapter observed a six-entry mixed snapshot with a failure before success, one console, anonymous entries sharing a target, known running and unknown states, relaunch, stale completion, session replacement and three projections.
- `linkmanager.platform.windows.TargetLauncherCheck` passed. The child recorded its working directory through relative output files, quoted argv boundaries and the Unicode Windows command line. Java 8 on this host changed a character outside its code page to a question mark in main arguments. GetCommandLineW retained the original. The shortcut writer needed ASCII staging. Shell opened the moved Unicode .lnk and a system executable and reported a missing file. Two console runs covered normal submission closure and forced loss of the helper. Isolated commands returned 7, 0 and 0 including a pipe. The probe suppresses the final review pause.
- The twelve existing checks passed with assertions enabled. Model, SessionEditing, Xml, LinkOrder, Startup and Lifecycle (both with aliases), Transaction, Ownership, Recovery, Dialog, FileMenu and Editing used synthetic inputs. FileMenu and Editing were rerun after final UI wiring changes.
- EditingCheck used 20 tabs, 100 sections and 5,000 links. A fake dispatcher held the first launch until disposal. The list action selected across sections, measured initial insertion through synchronous paint, and retained revision, redo description and selection. The test checked Run placement beside Delete, header exclusion and context availability. Zero means under one millisecond.

| Action in ms | 1 | 2 | 3 | 4 | 5 |
|---|---:|---:|---:|---:|---:|
| First progress | 5 | 0 | 1 | 0 | 1 |
| Tab switch | 8 | 6 | 5 | 4 | 5 |
| Sort | 9 | 6 | 3 | 4 | 5 |
| Confirmed Save | 288 | 265 | 261 | 240 | 240 |
| Capture through XML verification | 2188 | 2150 | 2111 | 2145 | 2119 |

### Remaining interactive qualification

1. On each supported package, repeat cold start and timed trials on the reference workstation. Use fresh disposable sessions and harmless targets only. Select links across sections under each sort. Compare the visible order with numbered notifications via Edit, right-click inside and outside the selection, R and Run. Type R in inline rename and editable dialogs and verify only text changes. Scroll back, run again and check the newest message. Compare saved XML, dirty state, history and capture eligibility before and after Run.
2. Open a synthetic text document, folder, shortcut, accessible and denied lab UNC paths and a loopback HTTP/HTTPS fixture in the default browser. Include a missing path before a successful launch. Use an APP argument recorder with empty, quoted, Unicode and trailing-backslash values. Change the startup directory, use %WINDIR% and relative targets and repeat after Save As. Check failures without modal launch errors or argument disclosure.
3. Interleave APP and WEB with CMD entries such as `echo first`, `cd /d %WINDIR% & set LM_CHECK=1 & exit 7`, `cd & echo %LM_CHECK%` and `echo done | find "done"`. Verify one visible console, isolated state, readable Unicode headings, ordered output and one final key prompt. Repeat with a waiting command and close the window early. Confirm reports and relaunch, including while the first console awaits final review.
4. During a pending launch, edit, save, sort, switch tabs, queue another Run and exercise canceled and successful New, Open and Exit. Verify stale messages are suppressed and independent programs survive. Monitor native handle counts over repeated batches. Repeat with cold start, sustained edits, simultaneous Save and capture, each logging setting when available, Windows 7 and current Windows, x86 and x64. These development results do not establish release qualification.
## Phase 7 manual acceptance

Use this section with the **-Launch** switch only. The earlier editing lab has different targets. Never run imported, private or legacy links for these checks.

### Prepare and start

1. Use a standard Windows desktop account, a writable local temp directory, PowerShell, JDK 8 and the Maven cache described under [editing lab setup](#1-prepare-a-safe-windows-lab). The shortcut fixture requires WScript.Shell. Close other development windows normally. Open an interactive PowerShell console at the repository root with `$env:LM_PHASE7` unset so the isolation check starts clean.
2. Run the following. The [generator](../scripts/New-EditingLab.ps1) compiles the working tree and [probe](../scripts/LaunchProbe.java), creates a unique directory and validates both XML files with the production reader. It never starts Link Manager or opens a link. Supply `-Jdk 'C:\path to JDK'` if needed. If setup fails, stop and resolve the reported prerequisite.

```powershell
$lab = .\scripts\New-EditingLab.ps1 -Launch
$lab | Format-List Root, Cases
$session = Join-Path $lab.Root 'lab\session.xml'
$baseline = (Get-FileHash -LiteralPath "$($lab.Root)\baseline.xml").Hash
$results = Join-Path $lab.Root 'results.csv'
Import-Csv -LiteralPath $results | Format-Table ID,Test,Result
& $lab.Java -version
git rev-parse --short HEAD
git status --short

function Start-LaunchLab {
    param([ValidateSet('lab','scale')][string]$Area = 'lab')
    $dir = Join-Path $lab.Root $Area
    $arguments = '"-Dlinkmanager.programDir={0}" -cp "{1}" linkmanager.LinkManagerApp' -f $dir,$lab.Classpath
    Start-Process -FilePath $lab.Java -ArgumentList $arguments -WorkingDirectory $dir -PassThru
}
$main = Start-LaunchLab
& $lab.Java -cp $lab.Classpath LaunchProbe serve
```

3. Leave PowerShell at **Phase 7 ready** during browser tests. The foreground helper serves constant text on 127.0.0.1 only. Press Enter **in PowerShell** to stop it after LP06. If the port is busy or the helper exits, do not run Alpha page or a batch containing it. Free the port by closing only your own prior lab helper and retry the last command. No public site, network share or firewall exception is needed.
4. Record OS, architecture, JDK, revision and working-tree status with your evidence. Fill the generated results.csv with Pass, Fail, Blocked or Not run, actual observations, evidence and issue references. Use Ctrl+click on individual link rows for multi-selection. Ctrl+A selects within a section. Compare numbered dispatch lines, since windows and completion notices may arrive in a different order. Close test windows between cases and wait for application exit notices.

### LP01 Startup and Run availability

1. Check the startup notification against the printed root under lab\session.xml. Expect **Launch** with Mixed and Finish, and **Individual** with Shell and Twins. Stop on an unexpected path or import prompt.
2. Select a header, then an individual link. Check Edit and the buttons after each change. Right-click a header.
3. Select Snow report and Folder shortcut together. Right-click a selected row, dismiss, then right-click Windows folder.

**Expected** — The adjacent buttons read **Run Link** and **Delete Link** for one link, **Run Links** and **Delete Links** for multiple links. Link buttons hide without selected links. Selected headers show Delete Section and Delete Section and Merge. Multiple headers use Sections. Mixed selections show both pairs. A header offers no Run. The selected pair survives the first right-click. The second selects only Windows folder and restores the singular labels.

### LP02 Four entry points and keyboard focus

1. On Individual select Snow report and use Edit > Run Selected Links. Read and close the text document.
2. Right-click Folder shortcut and choose Run Selected Links. Check the Explorer path. Close that window.
3. Focus Windows folder in the list and press R. Close the Windows directory without changing anything.
4. On Launch select Alpha page and click Run. Close only the lab browser tab.
5. Click the same link name twice about 800 ms apart. Type R in the rename field, then Escape. Open Edit Link, type R in the address field and cancel.

**Expected** — The Unicode report contains “Phase 7 local file opened.” The shortcut opens lab\Work Area. The environment token opens the Windows folder. The default browser shows “Phase 7 browser check passed.” Each invocation retains selection and shows one accepted link. Typing in either editor changes text only. There is no new launch notification, rename or target change. The query token stays out of notifications.

### LP03 APP arguments and independent guards

1. Run Viewer one on Individual. Leave its dialog open and return to Link Manager with Alt+Tab. Compare the working directory and six values below.
2. Select Viewer one and Viewer two together and run. Look for two dialogs in total, which may overlap. Dismiss both. Wait for both exit messages.
3. Run Viewer one again and close it. Run Folder shortcut twice separately.

**Expected** — The directory ends in lab\Work Area. The viewer shows the following boundaries. Record any code-page substitution separately. The second request skips Viewer one as running and starts Viewer two despite their identical targets. After exit the first entry runs again. Both shortcut submissions are accepted because the handoff has unknown status.

```text
1 [two words]
2 []
3 [a"b]
4 [trail\]
5 [café]
6 [%WINDIR% & more]
```

### LP04 Mixed dispatch, isolation and review

1. On Launch in Custom order select all eight links across Mixed and Finish, excluding both headers. Click Run once. Leave the console at FIRST while checking notifications and other windows.
2. Verify the table below. Keep Echo viewer open. Switch tabs and return. Run Bravo hold again while it waits.
3. Press a key **in the console** to release the intentional FIRST pause. Read the remaining output. Wait for the automatic final review prompt.
4. While that prompt remains, run Delta failure alone. Verify a new console and close both at their final prompts. Dismiss the viewer, browser tab and Explorer window.

| Slot | Expected dispatch |
|---|---|
| 1 | Zulu missing fails with a missing file message and no modal dialog |
| 2 | Bravo hold submitted |
| 3 | Echo viewer started |
| 4 | Alpha page sent to default browser |
| 5 | Delta failure submitted |
| 6 | Charlie folder dispatched |
| 7 | Final check submitted |
| 8 | Pipe check submitted |

**Expected** — Immediate progress for eight links, then 7 accepted, 1 failed, 0 skipped. Other targets open while FIRST waits. The repeat skips Bravo hold. One original console shows four headings in order, FIRST, SECOND, the lab directory and THIRD. Exit results are 0, 7, 0, 0. Neither the changed directory nor the variable survives the first interpreter. The deliberate command failure does not change the dispatch summary. Only one automatic pause occurs after the final result. Delta can run again before review ends.

### LP05 Early closure and retry

1. In Custom order select Bravo hold, Delta failure, Final check and Pipe check. Run and wait for FIRST and the submission summary.
2. Close that console using its X without releasing FIRST. Accept Windows terminal closure only for the test console. Check all four notifications.
3. Select the same four links, run again, release FIRST and dismiss the final review prompt.

**Expected** — Interrupted or unavailable status identifies each affected command. No permanent guard remains. The retry completes in order without restarting Link Manager.

### LP06 Sort, snapshot and overlapping requests

1. Right-click the Launch tab and select Sort > Name. Run just the six Mixed links. Repeat with Sort > Type after closing the first run’s windows. In each run release FIRST when reached and dismiss final review.
2. Compare dispatch against the following first words. Keep Finish excluded.
   - Name — Alpha, Bravo, Charlie, Delta, Echo, Zulu.
   - Type — Charlie, Zulu, Alpha, Echo, Bravo, Delta.
3. Restore Custom. Run Bravo hold, Delta failure and Pipe check together. At FIRST, change selection, sort by Name and rename Pipe check to Temporary. Switch to Individual and run Viewer one. Release FIRST and inspect the queued command headings. Close the viewer and console.
4. Return to Launch and undo the rename and sort. Restore Custom if necessary. Press Enter in PowerShell to stop the browser helper.

**Expected** — Each six-link run has 5 accepted and 1 failed. In Type order SECOND precedes FIRST. The pending command sequence retains the original names and order. The independent viewer starts while FIRST is pending. The new selection is untouched by completion.

### LP07 History and session integrity

1. Close the main window, discarding any pending sort or rename. In PowerShell run the following after the process exits. If the hash differs, record a failure and generate a fresh lab before continuing.

```powershell
$main.WaitForExit()
(Get-FileHash -LiteralPath $session).Hash -eq $baseline
$main = Start-LaunchLab
```

2. On Individual rename Viewer one to Temporary, then undo. Record the Redo label. Run Viewer one and close it. Verify Redo, redo the rename, then run the renamed link. Close the viewer.
3. Undo the rename. Exit normally and repeat the wait and hash comparison above. Restart for LP08.

**Expected** — Both comparisons return True. Redo remains available after Run. Undo reverses the rename directly. A clean session exits without a Save prompt. Run alone causes no dirty indicator or recovery prompt.

### LP08 Save, New, Open and Exit

1. In the restarted lab run Bravo hold and Pipe check together. At FIRST rename the Individual tab to Saved. Save with Ctrl+S and confirm while the command is waiting. Release FIRST, then close final review.
2. Run Bravo hold and Pipe check again. At FIRST choose File > New and cancel the destination picker. Confirm the original session remains active. Repeat New and create a previously unused sibling file called switch.xml in the lab directory.
3. Release FIRST after the new session appears. Close review. Open the original lab\session.xml with Ctrl+O and check the saved name. Repeat the pending pair and open switch.xml while FIRST waits. Release FIRST and close review.
4. Reopen session.xml. Run Viewer one and leave it open. Start the pending pair once more. Exit Link Manager normally at FIRST. Verify the viewer remains usable, then close it. Release FIRST if still open and close any remaining test console.

**Expected** — Save succeeds while the command waits and Saved survives reopening. Cancel preserves the session. Already submitted work can finish after switching, without old results appearing in the new session. Exit does not wait for the viewer or kill it. Unsubmitted work may be abandoned. This case exercises queued commands. Use BatchLauncherCheck for deterministic coverage of dispatch slots still waiting when a session changes.

### LP09 Five responsiveness trials

1. Start the isolated large session with `$scale = Start-LaunchLab scale`. Verify 20 tabs, five groups per tab and 50 links per group. The generated PATH links intentionally point to absent files. For release qualification also measure five cold starts from process creation through a usable pane, each within 5 seconds.
2. In Page 1 edit one link to CMD with body `echo WAIT & pause`. Save and confirm. Run it, leave WAIT open and return to Link Manager.
3. Record five trials with timestamps or a screen recording. For each trial select five unchanged missing links on Page 2 and measure Run to first painted progress. Switch to Page 3, alternate Name and Custom sort, rename the tab to a unique trial name and confirm Save. Measure visible switch, visible sort and confirmation to success. Return to Page 2 for the next trial.
4. Release WAIT and dismiss final review. Close the scale window. For the controlled blocked-dispatch and durable recovery measurements run the existing EditingCheck with assertions enabled. The following compiles test classes in the disposable directory only.

```powershell
$javac = Join-Path (Split-Path $lab.Java) 'javac.exe'
$tests = (Get-ChildItem .\src\test\java -Recurse -Filter *.java).FullName
& $javac -encoding UTF-8 -cp $lab.Classpath -d "$($lab.Root)\classes" $tests
if ($LASTEXITCODE -ne 0) { throw 'Test compilation failed' }
& $lab.Java -ea -cp $lab.Classpath linkmanager.ui.swing.EditingCheck
if ($LASTEXITCODE -ne 0) { throw 'EditingCheck failed' }
```

**Expected** — Each five-link request reports five failures and leaves the UI usable. Every trial must meet progress ≤1,000 ms, switch and sort ≤500 ms each, confirmed Save ≤2,000 ms and verified recovery ≤10,000 ms. Record every timing, including failures. Manual WAIT covers pending command execution. EditingCheck holds dispatch itself and verifies published recovery XML. A stopwatch cannot establish recovery durability.

### LP10 Qualification and cleanup

1. Record outstanding matrix items separately. Repeat batches while watching the application handle count in Task Manager. After all viewers and consoles close, expect the count to settle without sustained growth. On an authorized isolated lab network only, add a PATH to a disposable read-only test share, run it, then repeat with a denied path followed by Viewer one. Use a controlled HTTPS endpoint with a trusted certificate for HTTPS. If unavailable mark those cases Blocked. Never substitute saved targets. Repeat the interactive checks on each claimed Windows/runtime combination and logging level when available.
2. Close the lab windows normally. Stop the loopback helper with Enter if still running. Retain results.csv, timings and failure evidence outside the generated root. Inspect `$lab.Root` in Explorer. Delete only that exact LM-Launch GUID directory when no longer needed. Generate a new root to reset after Save or a session switch.

**Expected** — The permitted share opens, denial is reported and the viewer still starts. The controlled HTTPS page opens in the default browser. All lab processes and windows close and the disposable directory can be removed. Keep incomplete matrix items visible in the acceptance decision.

## Phase 9 settings and diagnostics

Run the following Java entry points with assertions enabled and the project dependencies on the classpath. Include src/main/resources when compiling directly with javac. Both checks create disposable directories.

- `linkmanager.storage.settings.DiagnosticsCheck` exercises default installation, invalid and duplicate key repair, unrelated INI data, cumulative filtering, timestamped multiline events, native launch errors, notification independence, privacy, failed output, rotation and concurrent writers.
- `linkmanager.ui.swing.SettingsCheck` uses the real Settings dialog with a scripted file picker. It checks the shortcut, dropdown, rejected session, successful replacement, preference persistence, theme and font changes, layout reset and cancellation.

For manual acceptance, open two instances with different disposable sessions. Change visibility in View, reset the layout, and verify visibility survives restart. Confirm Restore Defaults only after checking Cancel. Apply DEBUG and run a controlled batch, inspect the logs, then switch to OFF and verify notifications continue. Deny INI writes, verify the dialog stays open and previous values survive, then retry after restoring access. Repeat with a non-writable logs folder and check that Apply resumes logging after access returns.

## Phase 10 Help menu

Run Maven package to filter the project version and include the root LICENSE. Run `linkmanager.ui.swing.HelpCheck` with assertions enabled, target/test-classes and the packaged JAR on the classpath. Pass the POM project version as the first argument. The check opens every topic, checks window reuse and Escape, and verifies About and the bundled license.

For manual acceptance, use Alt+H and F1 from the main window. Leave Instructions open while editing, change the theme and font size, and check scrolling and topic selection. Confirm the guide and license work offline. With a browser available, click the project URL in About and verify the repository opens.

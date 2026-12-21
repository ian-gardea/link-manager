# Phase 6 manual acceptance checklist

**Decision** — Can this build safely edit and preserve sessions before Phase 7 adds execution? Use this checklist against the working tree. The earlier [development results](PHASE_6.md) are separate evidence. No manual result is prefilled.

## 1. Prepare a safe Windows lab

1. Close development instances normally. Leave existing project data, settings and databases alone. Use a standard Windows account, local writable NTFS storage, Explorer and PowerShell. Keep the same PowerShell window open. Do not launch the old JAR, run Maven clean, use real sessions or dispatch any link.
2. From the repository root run the following. The [setup script](New-Phase6Lab.ps1) expects the installed JDK 8u101 and cached JNA 5.18.1, SQLite JDBC 3.49.1.0 and SLF4J API 1.7.36. Supply `-Jdk 'C:\path to JDK'` if needed. It creates a fresh GUID folder under the Windows temp directory, compiles only main sources and generates synthetic files. It does not launch the app or modify the repository.

```powershell
git status --short
git rev-parse HEAD
$lab = .\docs\New-Phase6Lab.ps1
$lab | Format-List
& $lab.Java -version
function Start-PhaseSixLab {
    param([ValidateSet('lab','blank','recovery','scale')][string]$Area = 'lab')
    $dir = Join-Path $lab.Root $Area
    $arguments = '"-Dlinkmanager.programDir={0}" -cp "{1}" linkmanager.LinkManagerApp' -f $dir,$lab.Classpath
    Start-Process -FilePath $lab.Java -ArgumentList $arguments -WorkingDirectory $dir -PassThru
}
$primary = Start-PhaseSixLab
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
3. Repeat using a canceled rename and an unchanged rename. Neither should enable Undo.

**Pass:** Only the accepted change created history. No save occurred.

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

1. Start `$blank = Start-PhaseSixLab blank`. Choose Create. Verify the path under blank and one empty Default tab. Rename it Last.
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
| One link | Add Link, Add Section, Rename Link, Edit Link Target, Move to Tab if possible, Select All and Delete Selected Links |
| Several links | Preserve selected group, omit single rename and target editing, retain eligible move and delete |
| Headers | Add Link, Add Section, Rename Section for clicked header, Select All and both section deletion choices in popup. No link target or move |
| Empty list space | Creation commands without stale selection actions |
| Tab | Add, Rename, Delete, clear contents and checked Sort mode |
| Only one tab | No Move to Tab |

**Pass:** Right-click on a selected row preserves its group. An unselected row becomes the sole target. No command acts on a previously selected row. Edit reflects focus and current selection. Ignore Run and Help behavior for this phase.

### K03 Staged Ctrl+A and reset

1. Click Echo and press Ctrl+A. Press Ctrl+A again. Click Beta and press Ctrl+A. Repeat using Edit and popup Select All.
2. From a new first-stage selection, separately try clicking Mike, switching away and back, moving focus away and back, and invoking a canceled Add Link. Press Ctrl+A after each. Re-establish the starting selection before each variant.

**Pass:** First stage selects five Alpha links only. Second consecutive invocation selects four headers only. Header-first selects all headers immediately. After reset, the next invocation starts with the current link’s section, never a stale section. Selection creates no history.

### K04 Shortcut routing and text safety

1. Focus the list. Invoke Ctrl+G, S and Ctrl+L individually. Cancel each prompt. Compare shortcut labels in menus. Verify Delete on links asks for confirmation. Press Delete on a header.
2. In a rename field and each link-dialog text field, use Ctrl+A, Delete, type `S R`, press Ctrl+G, Ctrl+L, Ctrl+Z and Ctrl+R. Cancel the dialog. Repeat in an inline field.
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
2. For each, reopen Edit Link Target and inspect every field. Cancel. Save with Ctrl+S and confirm. Close normally, restart with `$primary = Start-PhaseSixLab` and inspect again.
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
2. Under Type sort, change Echo via Edit > Edit Link Target to WEB using L02’s URL. Confirm, inspect its position and reopen the dialog. Undo once.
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
2. Inspect all three links with Edit Link Target. Check the tab name and section. Undo once.

**Pass:** Tab becomes Inbox with Default containing A.txt, b two.txt, c☃.txt in that order. Each is an absolute PATH to the corresponding file. Neither Nested nor ignore.txt appears. The notification reports three files. One Undo restores empty automatic Tab 1.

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

1. With the primary lab open and a pending rename, run `$other = Start-PhaseSixLab` in the same shell. Verify the new process cannot acquire the same session. Cancel its fallback dialog.
2. Confirm Save in the original and try another second instance after save. Cancel it. Close the original normally, then restart and inspect the saved name.

**Pass:** No second writable owner while the first window is open. The original remains usable. After orderly close the session can reopen. Never select a production alternative. Continuous ownership during a write also relies on OwnershipCheck.

### P05 Save a revision while making a later edit

1. Start `$scale = Start-PhaseSixLab scale`. Rename Page 1 to Saved. Confirm Ctrl+S. Before the success notification try an immediately available change such as Sort > Name.
2. If the later edit completed before success, invoke Save again and cancel. Exit using Discard, restart scale and inspect the stored tab and sort. Restore the initial fixture for performance testing by creating a fresh lab if necessary.

**Pass:** Saved persists, the later edit remains pending after the earlier success, and discarding it leaves Custom on restart. If Save finishes first, record the race as Blocked and reference RecoveryCheck’s save-race result. Never slow the disk by interfering with the transaction.

## 9. Recovery in an isolated process

**Safety:** Use only the separate recovery area. Do not interrupt a save, delete a ledger, power off the machine or terminate processes by image name. Run each interruption case with a fresh lab root by repeating `$lab = .\docs\New-Phase6Lab.ps1`, preserving prior evidence. Use `$previous = $lab` before creating a new lab if you need to return to the old root. The launch function uses the current `$lab`.

### R01 Recover an unsaved compound edit

1. Run `$r = Start-PhaseSixLab recovery`. Check `$r.Id` and Notifications for this run’s recovery\session.xml. Rename Work to Rescue, set Type and import Inbox into Tab 1. Verify three files. Do not save.
2. After the final edit wait 12 seconds. Check for recovery warnings. In Task Manager > Details match the **exact recorded PID** and command line containing this recovery directory. If uncertain stop the test. End only this disposable process without using the app’s Exit command.
3. Relaunch `$r = Start-PhaseSixLab recovery`. Check source path and timestamp. Choose Cancel Startup, relaunch and choose Recover. Save As a fresh recovery\rescued.xml. Inspect the recovered tabs, links and sort. Exit normally.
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
3. Review the nine harnesses in [TEST_STRATEGY.md](TEST_STRATEGY.md) against the build tested. Require fresh automated evidence for denied writes, rollback faults, interruption during Save, ownership, stale recovery, save races and publication deadlines. Never induce real storage damage for manual acceptance.

**Pass:** Every case has an outcome and evidence. Any missing coverage has an owner and disposition. No real user data was used.

## Phase 7 decision record

- Build / tester / date ____________________
- Pass ___ Fail ___ Blocked ___ Not run ___
- Exceptions, compensating evidence, owner and due date ____________________
- Decision **Proceed / Hold** ____________________  Reviewer ____________________

**Hold** for data loss, corruption, incorrect targeting, unconfirmed destructive changes, broken rollback or recovery, concurrent ownership, unintended dispatch, missing required commands, failed required workflows or unexplained timing misses. A required case without evidence remains open. Record automated evidence for hard-to-trigger races separately from manual results. Only proceed when required workflows pass, any remaining environment gaps have explicit reviewer disposition and no blocking defect remains. This decision covers entry into Phase 7 only.

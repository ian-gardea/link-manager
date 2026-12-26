# Phase 14 manual functional regression

Use [build 042f993ad1](PHASE_14_BUILD.md) in an ASCII test path.
See the [functional run record](PHASE_14_FUNCTIONS.md) for automated evidence.
Boxes track human observations only. Unchecked cases start NOT TESTED unless
marked BLOCKED. Repeat per architecture and record each procedure separately.
The [matrix](REQUIREMENTS_TRACEABILITY.md) defines scope and the
[requirements](FUNCTIONAL_REQUIREMENTS.md) define expected behavior.

The [14I interaction record](PHASE_14_INTERACTION.md) lists individual
desktop observations and source retests. Keep the human checklist separate.

## Prepare each pass

1. Verify the ZIP hash against the build record. Extract a fresh copy into an
   empty writable folder. Start LinkManager.exe from a different directory.
   Verify the active session path in Notifications before any edits or launches.
2. Use separate [editing](TEST_STRATEGY.md#manual-editing-acceptance) and
   [launch](TEST_STRATEGY.md#phase-7-manual-acceptance) labs. Generate fixtures
   with `New-EditingLab.ps1` and its `-Launch` option respectively. For packaged
   acceptance copy the fresh lab directory contents, including Work Area and
   the shortcut when applicable, beside the closed test EXE. Retain the source
   lab for the viewer, shortcut and loopback helper. Use the packaged EXE
   instead of the development launch command. Never run personal or legacy links.
3. Reset with a fresh extraction and fixture between independent trials.
   Compare XML bytes only after exit because sessions are locked. Preserve
   the earlier attempt on failure. Record the following for each subcase
   alongside the lab's generated results.csv.

```text
Date / operator / build / ZIP hash / OS / JVM / privileges / storage
Case ID / procedure / fixture / starting state / actions
Expected / observed / screenshot or log / PASS, FAIL, BLOCKED, NOT TESTED or NOT APPLICABLE
Finding ID / reason for exclusion / retest build and evidence
```

## File operations and history

- [ ] **START, PORT** With no default, Cancel and check that no session was
  created. Relaunch and Create one empty Default tab. On a fresh copy try
  Import, cancel the picker, then select valid and invalid inputs separately.
  Verify only a successful open changes the remembered path. Move the closed
  default folder and restart. Check local preferences and the same session.
- [ ] **START, LOCK** Remove, corrupt or lock a disposable custom session in
  separate trials. Check the reported path and cause. Cancel selection, fail
  selection, open a valid alternative and abort startup on fresh trials.
  Expect no silent replacement or recovery before securing ownership.
- [ ] **SAVE, SWITCH** Follow P01, P03–P05. Rename a link and try New, Open
  and Exit separately. For each choose Cancel, Save, failed Save and Discard.
  Verify Cancel or failure retains pending edits. Cancel the picker after
  Discard and check that the original editor survives. Reject New overwrite,
  then confirm on a disposable copy. Verify INI and XML after restart.
- [ ] **HISTORY** Follow A02 and P02. Rename, Save, undo, redo, undo again,
  then edit a different name. Inspect previews and disabled Redo. Cancel
  Undo All before confirming. Expect the opening snapshot, cleared histories
  and pending changes. Exit with Discard and reopen the saved version.
- [ ] **KEYS, MENU** After confirming Save, note the focused pane. Compare
  Edit with the tab strip focused and with a link focused. Select a link in
  the second section, invoke Select Links in Section and verify exact membership.
  Record focus changes and missing commands separately. Repeat after switching tabs.

## Editing and navigation

Use [A01 through P05](TEST_STRATEGY.md#manual-editing-acceptance) for the
individual actions and expected row order. Check off a group only after
recording every subcase.

- [ ] **MENU, INPUT, DELETE** A01, T01–T06. Insert before and after focus,
  rename by dialog and inline, cancel deletion, clear and undo, then delete
  the last tab. Check one replacement tab and one atomic Undo.
- [ ] **KEYS, MENU, DELETE** K01–K04. Compare mixed and right-click selections,
  staged Ctrl+A, empty sections, text-field shortcut isolation and command labels.
- [ ] **MENU, DELETE** S01–S04. Split, rename, merge and delete grouped
  sections. Verify original membership, default section repair and cancellation.
- [ ] **INPUT, TYPES** L01–L05. Check all target kinds, pasted URLs, empty and
  quoted APP arguments, incompatible type changes and manual names. Confirm
  saved values on reopen. Verify deletion through all applicable entry points.
- [ ] **VIEW** Drag column dividers, hide Type and Target separately, resize
  the window and switch tabs. Verify filling, clipped target tooltips and
  restored preferred widths. Restart and compare visibility.
- [ ] **SORT, MOVE** M01–M05. Toggle each sort back to Custom. Drag within
  and across sections, move whole headers and move selected links to a named
  section and an empty tab. Check visible and persisted manual order.
- [ ] **DROP** F01–F04. Drop Inbox, Empty and Large from Explorer. Check
  immediate files, automatic versus custom naming, failed inputs, responsive
  editing and stale completion after a session switch.

## Launch, settings and Help

- [ ] **BATCH, TYPES** LP01–LP05. Use the loopback helper and controlled
  targets only. Run individually and together. Verify one console, submission
  order, later exit status, early closure, failure continuation and relaunch.
- [ ] **QUEUE, SWITCH** LP06–LP08. Keep a command pending. Sort and submit
  another request, then save, cancel a switch and complete a switch in
  separate trials. Verify frozen display order and retirement of old feedback.
  Confirm the saved XML is unchanged by launching alone.
- [ ] **C4 Test Various — BLOCKED for real SMB** On an authorized test share,
  combine a loopback URL, local text file, folder, share and harmless CMD.
  Insert a missing file before a known success. Run singly and in visible
  batch order. Inspect Notifications and each actual destination. Apply LP10
  for share denial, controlled HTTPS and cleanup. Record absent resources.
- [ ] **PREF** Follow [Phase 9](TEST_STRATEGY.md#phase-9-settings-and-diagnostics).
  Try Browse with pending edits and changed preferences. Apply, cancel and
  reset layout versus all defaults. Test each theme, font boundaries, external
  edits, display removal and denied INI writes. Expect prior values on failure.
- [ ] **LOG** Generate the same successes and failures at every level including
  OFF. Check live filtering, rotation, denied writes and recovery after access
  returns. Notifications must continue independently of file logging.
- [ ] **HELP, KEYS** Follow [Phase 10](TEST_STRATEGY.md#phase-10-help-menu).
  Use Alt+H, F1 twice, topic navigation, Escape and About. Check that one
  resizable guide remains usable during edits and font changes. Verify offline
  behavior with networking disabled separately from the project URL.

## Remaining phases

Record **V1** authentic migration in 14F, **REC, LOCK, SAVE** interruption and
media trials including R01–R03 in 14G, N01 and LP09 timing in 14H, full keyboard
and visual acceptance in 14I, clean systems in 14J and N02 reconciliation in
14K/L. **OTHER** is outside Windows scope. Keep incomplete cases visible.

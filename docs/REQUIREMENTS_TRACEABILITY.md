# Phase 14 requirements traceability

Use with the [test plan](PHASE_14_TEST_PLAN.md). FR numbers are inclusive line
ranges in [Functional Requirements](FUNCTIONAL_REQUIREMENTS.md) at b0cb587.
The complete wording in each range defines the expected result. Split compound
cases into individual observations and record each branch separately. Refresh
ranges when requirements change. IDs below describe planned tests, not results.

The check column points to candidate Java classes under src/test (append Check).
See the [14C assertion review](PHASE_14_REGRESSION.md) for verified scope
and remaining gaps. Procedure codes refer to the
[test strategy](TEST_STRATEGY.md). Additional actions below supplement those
procedures. Apply the [full gate criteria](NON_FUNCTIONAL_REQUIREMENTS.md)
where referenced. Use the plan's initial environment and fixture statuses.

| ID | FR lines | Checks to inspect | Procedure and required observations |
| --- | --- | --- | --- |
| START | 7–8, 10–13 | Startup, Ownership | Try missing default with Create, Import, Cancel and denied creation. Replace configured files with valid, invalid, legacy, missing and locked inputs. Check path and reason, repeated failed picker, successful alternative, Cancel and remembered path. No recovery before lock or silent custom creation. |
| REC | 9, 22 | Recovery, Lifecycle | R01–R03. Interrupt capture and restart independent instances. Accept to new, existing and locked destinations, cancel, deny, retry and decline. Verify original bytes, path, snapshot retirement at origin and no stale prompt. |
| LOCK | 17–18 | Ownership | P04. Compete for read, write and replacement before, during and after Save through aliases, external handles and SMB. Include recovered files, failed Open with edits and release on switch, exit or termination. |
| SAVE | 24, 26–29 | Transaction, Lifecycle, Xml | P01–P05. Compare full saved structure after restart. Confirm and cancel both Save routes. Cross New, Open and Exit with Save, Discard, Cancel and failure. Cancel or fail the destination after Discard. Inject every NFR-03 fault and verify rollback, committed bytes and fallback choices. |
| V1 | 33–40 | Xml, FileMenu | Compare exact prompt on Open and startup. Cancel, deny output and confirm on fresh copies. Verify separate reopened output, original hashes, blank Default, order, section membership, target fidelity and single mixed/all-skipped summary versus none. Run controlled authentic Startup in order. |
| TYPES | 46–49 | TargetLauncher | L02, LP03–LP05. Exercise every PATH subtype including shortcut and share, both URL schemes, APP arguments and working directory, ordered CMD output with one final pause. |
| BATCH | 53–56 | BatchLauncher, Diagnostics | LP01–LP07. Build Test Various with URL, file, folder, share and command. Run singly and together. Insert detectable failure before success. Compare visible order, same-target distinct links, duplicate suppression, relaunch and filtered diagnostics. |
| MENU | 62, 64–67 | Editing | T01–T03, K02, S01–S02, L01. Compare both menus for empty space, focused and clicked items, single and multiple selections, available destinations and insertion order under sorting. |
| VIEW | 63 | Editing, Settings | Resize and hide columns independently across tabs. Check defaults, spanning headers, fill, clipping tooltip, selection toggles if present and preferred widths after shrinking and restart. Edit a prefilled row, cancel, commit and undo once. |
| MOVE | 68–70 | SessionEditing, LinkOrder | M02–M05. Compare manual and visible orders after moves within and across sections and into empty, named-section and tab-only destinations. |
| INPUT | 71–79 | Editing, SessionEditing | T03, L01–L04. Compare fast and slow clicks on each row kind. Test inline and dialog type choices, incompatible values, mixed-case executables, bare hosts, whitespace, explicit CMD, multiline fallback, quoted and empty APP arguments, working directory and confirmed settings loss. Drop files and multiline text. Check suggested names, overrides, Enter, Escape and persisted values. |
| DROP | 83–84 | Editing | F01–F04. Compare immediate files with nested contents, empty automatic, custom and populated tabs, failed drops and stale results. |
| SORT | 88–91 | LinkOrder, SessionEditing | M01–M04. Toggle each header twice, compare per-section keys, target case and type tie breaks. Insert under sort, restore manual order and undo a whole-section drag. Reject invalid boundaries. |
| DELETE | 95–99 | Model, SessionEditing | T04–T06, K01, S03–S04, L05. Confirm and cancel clear, last tab, grouped header selection, merge and removal. Check original membership, default section, sorting and atomic undo. |
| HISTORY | 103–107 | SessionEditing | A01–A02, P02. Cancel and confirm irreversible warnings. Undo compound edits through Save, redo to exhaustion, inspect previews and notifications, branch after Undo, try failed edits and confirm Undo All clears both histories. Check disk only changes on confirmed Save. |
| KEYS | 110–112, 116–135 | Editing, FileMenu, Dialog | K01–K04, LP02. Exercise every action row by menu and each listed shortcut in both panes, text fields and mixed selections. Verify focus, labels, staged selection, empty sections, kind-specific deletes, New overwrite confirmation and INI changes only on success. |
| PREF | 139–147 | Settings, FileMenu | Phase 9. Move, maximize, minimize, remove display and restart. Check default INI and external edits. Exercise Ctrl+comma, Apply, OK, Cancel, denial and both resets. Test Browse with pending edits, mixed preference changes and failed replacements. Check every theme, default and boundary fonts, layout and visibility independence. |
| LOG | 146, 148–149 | Diagnostics, Settings | Phase 9. Check defaults, folder opening, live thresholds including OFF, rotation size and count, denied writes and in-memory notifications across restart. |
| HELP | 153–156 | Help | Phase 10. Disconnect network. Check Alt+H order, repeated F1, single modeless resizable guide, keyboard topics, About metadata against package, license, project link and Escape. |
| PORT | 160–161 | PortableRuntime | Run extraction and clean-machine trials per plan. Inventory program writes, move closed folder and retry default and unavailable custom paths. |
| OTHER | 162 | None | NOT APPLICABLE for 2.0 acceptance. macOS and Linux remain charter stretch goals. |
| QUEUE | 166 | BatchLauncher | LP04–LP07. Freeze selected order, queue overlapping requests, vary busy state at invocation and dispatch, saturate queue and distinguish submission from later exit, unknown status and interruption. |
| SWITCH | 168 | BatchLauncher, Lifecycle | LP08. Hold active and queued work through Save, canceled and successful New/Open and Exit. Check outstanding native calls, console work, independent programs and stale feedback. |

The [14E record](PHASE_14_FUNCTIONS.md) adds MixedRunCheck for TYPES and
BATCH and portable menu, history and relocation checks for START, PORT,
SAVE, VIEW and HISTORY. Track human observations in the
[manual checklist](MANUAL_REGRESSION.md).

The [14F conversion record](PHASE_14_LEGACY.md) maps V1, C2, C3 and
NFR-04 to original-writer fixtures, dialog observations and XML comparisons.

## Release gate crosswalk

| Gate | Evidence required in addition to mapped functional observations |
| --- | --- |
| NFR-01 | PORT, HELP and 14D/14J per clean OS and package, including Unicode paths and JVM identity |
| NFR-02 | PORT, START, PREF, LOG, REC and directory inventory before and after relocation |
| NFR-03 | SAVE, START, REC and [14G transaction and recovery results by medium](PHASE_14_STORAGE.md) |
| NFR-04 | V1 and 14F fixture provenance, independent expected data and byte comparisons |
| NFR-05 | [14H reference measurements](PERFORMANCE_RESULTS.md), N01 and LP09 including pending dispatch and painting |
| NFR-06 | TYPES, BATCH, QUEUE, SWITCH and LP10 ordered probe evidence |
| NFR-07 | PREF, LOG and threshold event comparisons |
| NFR-08 | KEYS, MENU, DELETE, HISTORY, BATCH, HELP and [14I keyboard trial and focus retest](PHASE_14_INTERACTION.md) |
| NFR-09 | 14B clean rebuild and extraction records, N02 reconciliation and 14L evidence index |
| NFR-10 | LOCK, START and 14G independent client results |
| NFR-11 | REC, SAVE and [14H capture timing](PERFORMANCE_RESULTS.md) plus [interrupted capture and restart](PHASE_14_STORAGE.md) |

## Charter scenarios

Record a separate end-to-end result for each [release criterion](PROJECT_CHARTER.md#release-criteria)
in source order, even when constituent cases passed individually.

| Scenario | Required cases |
| --- | --- |
| C1 Extract and run without Java installation | PORT |
| C2 Blank legacy cancellation and conversion | V1 blank |
| C3 Populated Startup conversion and launch | V1 Startup, BATCH |
| C4 Test Various individual and ordered batch execution | TYPES, BATCH, QUEUE |
| C5 Startup, interruption, pending edits and persistence | START, REC, LOCK, SAVE, SWITCH, SORT |
| C6 Context, shortcuts, drops, sorting and movement | MENU, VIEW, KEYS, INPUT, DROP, SORT, MOVE |
| C7 Deletion, warnings and restoration | DELETE, HISTORY |
| C8 Notifications, logging, settings and Help | LOG, PREF, HELP |

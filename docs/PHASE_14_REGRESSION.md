# Phase 14C regression and assertion review

Use [14A case IDs](REQUIREMENTS_TRACEABILITY.md) and the
[14B package identities](PHASE_14_BUILD.md). The checks exercise a fresh
source compilation on the development desktop. No changes to production
classes, packaged assets or candidate ZIPs are needed for this test work.

## Execution record · 2026-12-24

Windows development workstation, local NTFS test files, Oracle JDK
1.8.0_101-b13 amd64, Maven Wrapper offline, production revision
`b0cb5872cbcfc546a989a4017b8b22890232fc3a`. Run from the project root
with the three test extensions described below and an interactive desktop.

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk1.8.0_101'
.\scripts\Test-LinkManager.ps1 -Offline -Layout Both
```

| Run | Separate | Combined | Local evidence directory |
| --- | --- | --- | --- |
| History and XML extensions | 18/18 | 18/18 | `target/checks-1841e4fc773a46ab9720a0dff8770f9e/` |
| Final including queue saturation | 18/18 | 18/18 | `target/checks-db4bfa5dd38d4e92a219476c86364b81/` |

Both runs exited successfully. Each layout had an .out and .err file for
each discovered class. No failed or skipped checks were reported. The
runner uses assertions, individual JVMs and alias trials for Startup and
Lifecycle. All 156 production .class files in each compilation matched
the application JAR from build 042f993ad1 by entry path and SHA-256.
These checks do not launch the packaged EXEs or establish clean OS support.

**Decision** Proceed to 14D with 042f993ad1. No new application defect
was reproduced. Release remains on hold pending the outstanding trials.

## What the checks establish

Each row describes assertions or explicit failure checks reviewed in the
standalone suite. A row may cover several cases in part. The final column
identifies the evidence still needed for those cases. No line or branch
coverage percentage was measured.

| Cases | Standalone checks (suffix Check) and observations | Remaining qualification |
| --- | --- | --- |
| PORT | PortableRuntime rejects a runtime outside the extraction. | 14D/J verify actual EXEs, paths, bitness, relocation, write inventory, icons and clean systems. |
| START, SAVE | Startup exercises default, import, fallback, recovery and aliases. Lifecycle covers pending actions and failed switches. Dialog and FileMenu drive native pickers, cancellation, path changes and menu shortcuts. | 14E check prompt text, focus and all interactive branches including overwrite and custom paths. |
| SAVE | Transaction injects write and rollback faults, child interruption, commit loss, replacement and concurrent saves. | 14G repeat on each medium, including blocked repair and simulated storage loss. |
| LOCK | Ownership checks competing processes, startup contention, original bytes and pending edits on local NTFS. | 14G verify USB, active sync and a second SMB client. |
| REC | Recovery checks capture deadlines, save races, owner loss, recovery decisions, migration and interrupted publication. | 14G/H verify real dialog retry paths, restart and reference-machine timings. |
| V1 | Startup checks consent, original bytes and one summary callback. Xml checks format limits, round trips, legacy commands and synthetic migration below. | 14F use authentic inputs, verify denied output, popup content and count, then run a controlled Startup tab. |
| TYPES, BATCH | TargetLauncher checks native application, shortcut, shell and console behavior. BatchLauncher checks ordered dispatch, failure isolation, duplicate tracking, unknown completion and relaunch. | 14E run Test Various with real browser, folder, share, file and console. Check visible output and failure notifications. |
| QUEUE, SWITCH | BatchLauncher freezes selections, retires old generations, checks console creation during switches and exercises backpressure below. | 14E/H verify UI selection, canceled switches, Save, Exit and responsiveness with work pending. |
| MENU, VIEW, INPUT, DROP | Editing exercises dialog target changes, pasted commands, inferred names, folder enumeration, selections, shortcuts and persisted layout. | 14E/I verify context targeting, clipped tooltips, widths, click timing, Explorer drops and stale results on screen. |
| MOVE, SORT, DELETE | Model checks immutable lists and visible projections. SessionEditing exercises grouped deletion, insertion, moves and sorts. LinkOrder checks drag boundaries, active order, section moves and undo. | 14E/I check pointer gestures, confirmations, canceled deletes and mixed selection menus. |
| HISTORY | SessionEditing, LinkOrder and Xml verify reversible edits, saved state and serialization. See branch case below. | 14I verify preview labels, notifications, warnings, shortcut routing and confirmation dialogs. |
| KEYS, HELP | FileMenu checks accelerators. Editing checks focus-sensitive actions. Help checks guide reuse, topic content, dismissal and version formatting. | 14I/J complete keyboard-only workflow, About contents and offline Help with networking disabled. |
| PREF, LOG | Settings exercises invalid path rollback, switching, themes, fonts and layout reset. Diagnostics checks thresholds, redaction, notices, retention and live changes. | 14E/I test denied writes, external edits, display removal and visible notification history. |
| OTHER | Outside the approved Windows release scope. | No macOS or Linux claim. |

## Added regression cases

- **HISTORY** saves with both histories populated, rejects an invalid edit,
  redoes the pending change, returns to the saved state and branches. Undo All
  must restore the opening state without another persistence call.
- **V1** verifies a blank conversion and an ordered three-entry skip list
  across two tabs, including one with no retained links. It reopens the XML
  and checks leading links, adjacent separators, Unicode and UNC mapping.
  The synthetic targets are never dispatched.
- **QUEUE** holds one fake dispatch, fills 32 waiting slots and rejects a
  two-link overflow request. It checks the busy-at-invocation exclusion,
  FIFO order and successful resubmission after draining. The capacity is
  an implementation boundary. Revisit the test if that boundary changes.

The [test plan](PHASE_14_TEST_PLAN.md) retains NFR-05 timing and stress
measurements for 14H and NFR-09 evidence reconciliation for 14L. Build
findings B01 and B02 remain in the [register](DEFECT_REGISTER.md).

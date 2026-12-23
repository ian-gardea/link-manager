# Phase 12 full code review

**Phase 12J complete.** All 18 findings have implemented corrections. Both documentation decisions are reflected in the project. All 17 automated checks passed in each of two layouts. The next milestone is Phase 13 packaging.

**Baseline** 40df682, Phase 11. The review below records pre-fix evidence and the approved recommendations. See [Phase 12J outcomes](#phase-12j-outcomes) for implementation and verification status.

## Original review summary

The original review found six High, nine Medium and three Low issues. No Critical failure was established. Unintended deletion and failed conversion of an authentic 1.0 session received priority. The Settings switch and alias-save risks needed controlled trials before remediation.

The editor's immutable snapshots, storage ports, transaction checks and separation of Swing from the model are worth retaining. The problems cluster where components interpret identity, session lifetime or validation differently. No broad restructuring is warranted.

### Evidence and scope

Three independent reviews covered storage and conversion, Swing and Help, and Windows integration and build tooling. The lead review covered model and application semantics, startup and wiring, requirements, dependencies, baseline tests, and cross-component checks. Scope included tracked project sources and tests, resources, scripts, Maven configuration and project documents. Generated outputs, third-party wrapper internals and repository history were excluded. The supplied 1.0 material was used as compatibility evidence. No private target data is included.

A **reproduction** exercised the affected code. **Inspection** traces a deterministic code path. **Conditional** identifies a plausible sequence whose real-world outcome still needs a controlled trial. Severity reflects potential impact independently of evidence. Locations refer to the baseline. Java names are relative to src/main/java/linkmanager or the matching test tree.

## High findings

| ID and area | Evidence and consequence | Proposed correction and verification |
|---|---|---|
| H1 • Editing integrity | **Reproduced.** application/session/SessionEditCommands.java 240–247 applies removeAll to every section using model/Link.java equality, which excludes entryKey. Selecting one of three identical ID-less entries removed all three across two sections. Undo restored the original. A confirmed save could persist the extra removals. | Delete by selected entry identity. Test single and multiple selections across sections, retained keys, Undo, Redo and save/reopen. |
| H2 • 1.0 conversion | **Reproduced.** storage/xml/LegacySessionV1.java 104–114 expects uppercase COMMAND: and removes eight characters. All eight command markers in the populated fixture decode to lowercase command: followed by a space. Conversion stops with Invalid legacy command. Original CustomLink.java 231 and 308–309 accepts mixed case and removes the separator. StartupCheck.java 270 uses an uppercase synthetic form. | Accept both observed forms, consume only the marker separator and preserve command body whitespace. Add sanitized fixtures. Reconvert both originals in memory and compare tab, section, link, skip and target inventories without launching anything. |
| H3 • WEB dispatch | **Inspection.** storage/xml/SessionReader.java 138–141 accepts nonblank WEB text. model/target/WebTarget.java 10–14 passes unrecognized input through. platform/windows/WindowsTargetLauncher.java 151–162 hands it to Shell without the HTTP(S) check in SessionValidator.java 40–45. A user running an imported WEB row could open a local file or another registered handler. Opening XML alone does not launch it. | Share normalized HTTP(S) validation across import and dispatch. Verify invalid rows cannot reach Shell using a fake adapter. Preserve recognized bare hosts and original display text. |
| H4 • Session switching | **Conditional.** ui/swing/MainWindow.java 285–318 sets busy during a Settings open but omits the list disable used at 645–655. SessionTransferHandler.java 155–165 can finish a queued folder scan on the event thread after SessionLifecycle.java 23–28 checks the revision. The outgoing editor could accept an import after the last pending-edit decision and then be retired. | Share the switch guard with File Open. Block a replacement after the revision check, finish a delayed scan, then release the open. Verify success, failure and cancel never silently lose accepted edits. |
| H5 • Save destination | **Conditional.** application/session/SessionManager.java 32–36 reuses the original handle when reopening through a hard link. storage/session/SessionStore.java 140–146 and SessionTransaction.java 102–116 check the original name on subsequent Save. If the newly displayed alias can be rebound, Save could succeed against the old object while restart opens different bytes. See TECHNICAL_DESIGN.md 98. Ordinary alias tests passed. | Retain and verify the selected name against the handle before each commit. Test reopening A through B, then removing or rebinding B where permitted. Require a safe failure, unchanged replacement and pending edits. |
| H6 • Run lifetime | **Reproduced with a fake adapter.** application/launch/BatchLauncher.java 88, 116–119 checks the generation at loop entry. Pausing console creation, activating a replacement session and resuming caused the old command to be submitted after activation. No real command was run in this probe. | Coordinate retirement and the final submission decision without blocking Swing on native work. Test Open, New and Exit during console creation, plus already accepted work and canceled switches. |

## Medium findings

| ID and area | Evidence and consequence | Proposed correction and verification |
|---|---|---|
| M1 • Drag order | **Reproduced.** SessionEditCommands.java 251–290 uses value membership and indexOf for the anchor. Moving D after the second A in A B A D produced A D B A. Moving an equal entry from another section changed NAME to CUSTOM. Undo restored the source and sort. | Resolve membership, gaps and no-op comparisons by entry identity. Test both examples, tied rows and Undo. |
| M2 • Move to Tab | **Inspection.** ui/swing/SessionEditingController.java 69–76 selects destination rows with links.contains. An existing equal anonymous entry is also selected for the next Run or Delete. | Select moved keys only. Assert the destination selection and subsequent action count with equal entries. |
| M3 • Target sort | **Inspection.** model/LinkProjection.java 18–19 compares target.value. ui/swing/SessionRow.java 23 displays APP with quoted arguments. Two rows for the same executable with arguments z then a remain tied despite visibly different targets. | Share the displayed command-line comparison key without coupling the model to Swing. Test arguments, quoting, case, ties and Custom restoration. |
| M4 • Partial Settings Apply | **Inspection.** MainWindow.java 303–318 completes Open before preferences.save. A preference write failure can leave the new session active and old history retired despite reporting Apply failure. This requires a successful Open followed by a separate write failure. | Coordinate publication or define separate outcomes explicitly. Inject a failing preference writer after a valid selection. Check editor, pending changes, path, restart and dialog state. |
| M5 • Startup fallback | **Inspection.** storage/settings/StartupSettings.java 67–71, 94–98, 306–316 rejects duplicate or bare startup keys. Remembering a successful fallback rejects duplicates again or leaves a bare key that breaks restart. | On successful explicit selection repair malformed startup entries only. Test duplicate and bare keys, cancellation, restart and unrelated comments/preferences. |
| M6 • Resource bounds | **Inspection.** platform/windows/SessionFileLock.java 174–181 allows an array approaching 2 GiB before storage/xml/SessionReader.java 41–50 builds a DOM. A large file can exhaust the heap before a useful error, particularly on x86. DTD and external access protections are present. | Measure byte and structural limits against real files and 5,000 links. The design suggests 32 MiB provisionally. Bound reads and parsing, test both sides of each limit and preserve the active session on refusal. |
| M7 • Undo All | **Inspection.** MainWindow.java 599–604 asks about restoring the opening state. SessionEditor.undoAll also permanently clears both histories. The charter requires warning about irreversible actions. | Explicitly warn about both histories and the separate Save requirement. Test Cancel and confirmation with both stacks populated. |
| M8 • Native test classpath | **Reproduced.** platform/windows/TargetLauncherCheck.java 27–38, 55–59 supplies only the test location and JNA to its child. Separate outputs produced NoClassDefFoundError for LinkTarget and then missing native.txt. Combined output passed. | Include the production code source in both child launches. Exercise separate and combined layouts. This failure alone does not establish a production launch failure. |
| M9 • Test execution | **Reproduced.** Offline Maven test reported success without running the 17 main-method checks. pom.xml has no execution binding for them. HelpCheck.java 62 also requires a version argument. | Provide a documented Windows verification command with assertions, arguments, timeouts, declared native prerequisites and failure propagation. Prove it enumerates all checks and fails when one fails. |

## Low findings

| ID | Inspection evidence | Proposed correction and verification |
|---|---|---|
| L1 • Keyboard labels | ui/swing/SessionMenuBuilder.java 116–119, 199–211 omits applicable shortcut hints for tab and section deletion. | Show focus-specific shortcuts. Verify menus and editable fields with keyboard only. |
| L2 • Editing lab | scripts/New-EditingLab.ps1 40–44 stages the INI without the guide, filtered version or license expected by HelpMenu.java. | Stage the same resources or document the lab limitation. Open Instructions and About in a fresh lab. |
| L3 • Dialog test timeout | platform/windows/DialogCheck.java 83, 117, 123 can lose the worker that cancels a modal picker if locating a control throws. | Add an independent timeout and propagate worker errors. Simulate a missing control and verify only the test-owned dialog closes. |

## Baseline requirements coverage

Rows group related clauses of [Functional Requirements](FUNCTIONAL_REQUIREMENTS.md) by line and map the [non-functional gates](NON_FUNCTIONAL_REQUIREMENTS.md). Passing a development check provides evidence for that workflow only. No packaged release gate is signed off here.

| Functional area | Gate | Review result and remaining evidence |
|---|---|---|
| Startup, path selection, ownership, recovery (5–18) | 02, 10, 11 | Startup, Ownership and Recovery passed on the local host. Resolve H5, M5 and D1. Qualify remote clients, removable media and recovery under sustained load. |
| Save, pending edits and session changes (19–29) | 03, 10, 11 | Transaction and Lifecycle passed including fault injection. H4, H5, M4 and M6 need additional trials. Physical power loss remains untested. |
| Legacy conversion (30–40) | 04 | H2 blocks acceptance. Blank fixture passed. Recheck populated and all-skipped tabs, preserved originals, skip summary and cancel. |
| Four link types, batch order, tracking and retirement (41–56, 163–end) | 05, 06 | H3, H6 and M8. Exercise queue saturation, early console closure, native handoff, locked-up targets and independent entries in the packaged app. |
| Menus, adding, editing, folder import and sorting (57–91) | 05, 08 | H4, M1–M3. Exercise focus, inline edits, mixed drops and keyboard navigation at scale. |
| Selection, deletion, history, shortcuts (92–135) | 03, 08 | H1, M2, M7, L1. Retest after Save and reopen as well as Undo and Redo. |
| Preferences, notifications and logging (136–149) | 02, 07 | Settings and Diagnostics passed their existing scenarios including filtering and rotation. H4, M4 and M5 remain. Test unwritable paths and independent notifications at each level. |
| Instructions and About (150–156) | 08, 09 | Help passed with staged resources. D1 and L2 remain. Verify offline contents, keyboard access and version in the actual package. |
| Portability and release repeatability (157–162) | 01, 02, 09 | M8, M9 and L3. Phase 13 owns runtime, executable, README, license inventory and build instructions. Phase 14 owns clean systems, claimed architectures and package checksum evidence. |

### Approved documentation decisions

- **D1. Missing session.** Functional requirements line 12 calls for automatic creation at either path. NFR-02, SessionStartup.run and existing checks prompt Create, Import or Cancel for a missing local default and offer Open Existing File or Cancel for an unavailable custom path. Recommend keeping that behavior so a disconnected custom drive cannot be mistaken for a blank session. Align the functional text and offline guide after approval.
- **D2. Relative paths and format.** TECHNICAL_DESIGN.md 229 describes a session-relative base and omits TARGET. Its later execution rules around 297, WindowsTargetLauncher and the functional sorting requirement support the JVM startup directory and all four sorts. Recommend documenting current behavior, including inherited working directory, and testing after Save As. Reconcile the proposed local schema at line 231 with the current manual validator.

### Dependency and security review

The POM targets Java 8 with sqlite-jdbc 3.49.1.0 and JNA 5.18.1. The Maven 3.9.16 wrapper pins the distribution checksum. The baseline also used slf4j-api 1.7.36. The XML reader disables external DTD/schema access, DOCTYPE and XInclude. H3 and M6 cover remaining input boundaries. Review log privacy and application-controlled SQL again if new fields or queries are introduced.

Consulted [SQLite's vulnerability assessment](https://sqlite.org/cves.html), [Xerial security notices](https://github.com/xerial/sqlite-jdbc/security) and [JNA security notices](https://github.com/java-native-access/jna/security). For example, SQLite lists CVE-2025-6965 as fixed in 3.50.2 and requiring arbitrary SQL input. No user SQL interface was identified in the session workflow. This is a targeted source and advisory review, not a complete binary or transitive dependency scan. Before packaging, inventory the actual bundled runtime, native libraries and licenses, check current advisories and requalify any upgrades on each claimed architecture. The test JDK is not a runtime recommendation.

## Baseline evidence

- Compiled fresh production and test trees separately under ignored target/p12 with Windows Java 8u101 amd64, UTF-8 and local dependency jars. Staged the default INI, offline HTML, LICENSE and version 2.0.0. Ran each check main with assertions. HelpCheck requires 2.0.0 and passed after supplying that argument. Maven 3.9.16 offline test was a separate build check.
- **16 of 17 passed with separate outputs** after correcting the Help invocation and rerunning hard-link checks outside the restricted sandbox. Lifecycle and Startup used --aliases. Ownership and Transaction also passed on the unrestricted rerun. TargetLauncherCheck alone required combined classes. No product source changes were used.
- Passing separate-output checks were BatchLauncher, SessionEditing, Model, Dialog, FileMenu, Lifecycle, Ownership, Recovery, Startup, Transaction, Diagnostics, Xml, Editing, Help, LinkOrder and Settings (each suffixed Check). Editing reported five trials with capture 2,037–2,099 ms and confirmed save 129–159 ms. Record machine, workload and end-to-end display times separately for NFR-05.
- Additional disposable probes reproduced H1, M1 and H6. Authentic blank and populated XML conversion trials ran in memory without dispatch. The native launcher check used its own disposable child processes. No user sessions were edited.

## Phase 12J outcomes

The following dispositions supersede the baseline findings. The changes retain Java 8, the existing session format and the existing dependency versions.

| Group | Findings | Implementation and evidence |
|---|---|---|
| 12J.1 Editing | H1, M1–M3 | Delete and drag use row identity. Move to Tab selects only the moved keys. A swap of equal rows stays undoable without making identical persistent contents dirty. Display and Target sort share the same APP formatter. SessionEditingCheck, XmlCheck, ModelCheck and EditingCheck cover deletion, selection, sort preservation, history and XML round trips. |
| 12J.2 Conversion and parsing | H2, M6, H3 import | The 1.0 converter accepts mixed-case markers and preserves command body spacing. A bounded SAX handler builds the tree for either format. XmlCheck tests the 32 MiB, six-level and 150,000 element-plus-attribute limits and rejects a non-web scheme. A separate oversized-file trial retained the prior editor, path and pending edits. |
| 12J.3 Session transitions | H4, M4, M5 | Settings uses the same switch guard as Open. The original outgoing list remained enabled in a controlled switch. SettingsCheck now checks the disabled list during the switch. When a draft changes both preferences and session, the dialog offers to apply preferences first or cancel, preserving the selected path for a separate Apply. A session-only switch skips the preference write. StartupCheck verifies cancellation, successful fallback repair and restart with duplicate and bare startup keys. |
| 12J.3 File identity | H5 | On NTFS the pre-fix LifecycleCheck saved after a displayed alias had been rebound. Each editor now carries its selected name through to the transaction. Save checks the selected file identity before staging and again before commit. The same trial now rejects Save, leaves the replacement intact and retains the pending edit. |
| 12J.4 Launch | H3 dispatch, H6 | Imported and dispatched WEB addresses share the editor validation rule. The native adapter also checks before Shell. Command submission and session retirement share a short in-memory gate. BatchLauncherCheck blocks console creation across New, Open, Exit and same-generation activation and checks accepted calls. |
| 12J.5 Verification | M8, M9, L3 | The native child receives both production and test code locations. A separate watchdog cancels a test-owned picker on automation failure. The new Windows script compiles to a unique directory, discovers checks, enables assertions, supplies arguments, records logs and reports a failing exit on timeout or test failure. A sandboxed shortcut trial demonstrated timeout propagation. The first desktop run also returned failure for both layouts when LinkOrderCheck used a non-address WEB placeholder. Its replacement uses a valid HTTPS query with the same escaped ampersand. Negative validation remains covered separately. |
| 12J.6 UI and lab | M7, L1, L2 | Undo All warns that both histories will be cleared and Save is separate. EditingCheck covers cancellation, confirmation and menu shortcuts. The editing lab includes the version, offline instructions and license. HelpCheck passed in a freshly created lab. |
| 12J.7 Documentation | D1, D2 | Functional requirements and offline Help describe local Create, Import or Cancel, custom-path fallback and staged Settings changes. The design describes startup-relative paths, inherited APP working directory, all four sort modes, direct structural validation and the XML limits. The test strategy documents the Windows runner. |

### Compatibility evidence

Both supplied 1.0 files were read and converted in memory. The blank file produced one empty tab. The populated file produced four tabs, 12 sections and 84 links, including eight commands, with zero skips. The comparison checked tab names, link order, names, target values and section membership against the source, including the decoded command bodies. Both originals remained byte-identical. No fixture targets ran. The populated source was 14,583 bytes and the synthetic 5,000-link launch fixture was 457,486 bytes. Neither approaches the input limit.

### 12J.8 Verification and handoff

Final Windows verification used Java 8u101 amd64, Maven 3.9.16, local NTFS, assertions and the cached direct dependency JARs. The [verification script](../scripts/Test-LinkManager.ps1) ran with `-Offline -Layout Both` and returned exit code 0. Local logs are under `target/checks-da44d54f8b664ad786795be903758d06`.

| Layout | Passed | Failed | Skipped |
|---|---:|---:|---:|
| Separate Maven production and test classes | 17 | 0 | 0 |
| Combined classes | 17 | 0 | 0 |

Both runs included the hard-link alias trials and native dialogs. The separate-layout Swing trials recorded 2–5 ms to switch tabs, 3–5 ms to sort, 112–130 ms to save and 2,024–2,057 ms to capture recovery. These are development measurements. The Settings test checks the guard used by delayed folder imports. Repeat with a real slow folder scan during success, failure and cancellation in the packaged UI.

Phase 13 can proceed with runtime selection, dependency and license inventory, executable and portable package preparation. Phase 14 still owns the packaged Windows architecture and OS matrix, clean-machine and keyboard trials, offline Help, end-to-end legacy conversion, remote and removable storage, power interruption, memory pressure and reference-workstation performance. No release acceptance decision was made in this review.

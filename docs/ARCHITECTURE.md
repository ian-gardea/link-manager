# Link Manager 2.0 Architecture

Proposed architecture for the first portable Windows release. The [project charter](PROJECT_CHARTER.md), [functional requirements](FUNCTIONAL_REQUIREMENTS.md), and [non-functional requirements](NON_FUNCTIONAL_REQUIREMENTS.md) remain the release baseline. Decisions requiring approval are listed below. Implementation details belong in [Technical Design](TECHNICAL_DESIGN.md).

## Technology and distribution

| Choice | Assessment |
| --- | --- |
| Java 8 and Swing/AWT | Approved. Swing provides tabs, list views, keyboard actions, inline editing, and drag-and-drop within the Java desktop runtime. Java 8 has documented precedent on Windows 7 SP1 x86 and x64. Qualify the exact redistributable runtime for each architecture shipped. [Oracle Java 8 certified configurations](https://www.oracle.com/java/technologies/javase/products-doc-jdk8-jre8-certconfig.html) |
| JavaFX 8 | Offers CSS styling and richer visual controls. It adds a build-specific JavaFX runtime and native graphics dependencies to qualify on both architectures. Reconsider if a Swing prototype cannot deliver the required interaction or appearance. [JavaFX 8 overview](https://docs.oracle.com/javase/8/javafx/JFXST.pdf) |
| Newer Java LTS with Swing or JavaFX | Worth testing if a vendor supplies a redistributable build for the approved Windows matrix. A newer language and runtime would improve maintainability. Vendor-wide OS and architecture listings are leads for evaluating specific builds. [BellSoft supported configurations](https://bell-sw.com/pages/supported-configurations/) |

Start compatibility testing with Java 8 Update 101 (`8u101`, Oracle build `1.8.0_101-b13`). Oracle's archived build is distributed under its Binary Code License and lacks later security patches. Before selecting the public ZIP runtime, verify redistribution terms and evaluate the security and compatibility of the exact build. BellSoft Liberica and Azul Zulu remain alternative Java 8 distributions to evaluate if needed. [Oracle 8u101 release notes](https://www.oracle.com/java/technologies/javase/8u101-relnotes.html) [Oracle Java 8 archive](https://www.oracle.com/java/technologies/javase/javase8-archive-downloads.html)

Target Windows 7 SP1, Windows 8, Windows 8.1, Windows 10, and Windows 11. The earlier SP1 minimum applies to Windows 7. Microsoft lists SP1 as its only Windows 7 service pack. Include both Windows 8 releases in the candidate matrix and claim only configurations verified with the actual portable package. [Microsoft Windows 7 lifecycle](https://learn.microsoft.com/en-us/lifecycle/products/windows-7)

Qualify Windows 7 SP1 as the candidate minimum and prioritize x64. Produce a separate x86 ZIP where feasible. Each ZIP bundles the application, matching private Java 8 runtime, redistributable Java libraries and any required native dependencies, a launcher, default 2.0 INI settings, offline help, and required notices. The launcher uses the bundled runtime and resolves paths from the extracted program directory. Users extract and run without installing Java or the application. Verify any OS prerequisites on clean systems. Lack of vendor support for Windows 7 is an accepted risk. Record the exact runtime and redistribution evidence under NFR-09. Resolve the default session relative to the program directory so it moves with the app. Remember an explicitly selected custom session path and validate it at startup. Settings, recovery data, and logs live in the program directory.

## Application components

| Component | Responsibility |
| --- | --- |
| Desktop UI | Tabs, link and section views, notifications, menus, shortcuts, drag-and-drop, inline editing, and confirmation prompts. The UI invokes application actions and displays results. |
| Session model and editing | Tabs, sections, link identities and targets, manual order, and active sort mode. Derive visible order within sections. Enforce edit rules, record undoable actions, and maintain the opening snapshot independently of the saved state. |
| Session lifecycle | Coordinate startup, New, Open, Save, Exit, and recovery. Own the active session and its lock, resolve pending edits, and publish session transitions only after their required steps succeed. |
| Session storage and legacy conversion | Validate and read versioned XML, write complete session files, and convert a confirmed 1.0 session to a separate file. Preserve the original, retain ordering and tabs, and return the list of skipped `CUSTOM_VAR` links for the summary. |
| Recovery | Capture pending session state in the program directory. Track the source session and captured revision, validate complete copies, and coordinate eligibility with save and discard outcomes. |
| Windows integration | Provide Windows file dialogs, session lock and durable file operations, target dispatch, and any reliable process status. Try the Java desktop APIs where they meet the requirements. Keep any native bridge narrow and verify both binaries. [Windows Common Item Dialog](https://learn.microsoft.com/en-us/previous-versions/windows/desktop/legacy/bb776913%28v%3Dvs.85%29) |
| Batch launch | Snapshot the selected entries in visible order, track activity per link entry, and continue dispatch after individual failures. |
| Settings and diagnostics | Read and write the 2.0 INI and remember the startup path. Publish in-memory notifications independently of the configured diagnostic log level. |

Keep Windows and Swing dependencies outside the session model. Run file I/O, conversion, and launch dispatch outside the Swing event dispatch thread. Serialize operations that change persistence or recovery eligibility for a session. Give background work a consistent snapshot and return results through the UI thread.

### Implementation boundaries

The [package map](TECHNICAL_DESIGN.md#code-structure) records implemented adapters and future extensions. The root wires the portable directory and Windows picker. Swing owns prompts and view updates. Application services depend on the model and application-defined ports. Storage owns XML conversion, native session ownership and ledger effects. Recovery scheduling stays beside revision management so it can coalesce pending edits without exposing Swing or SQLite to the editor.

A single immutable snapshot supports display, Undo, Redo, confirmed Save and capture. Display order is a projection. Restoring history publishes a fresh revision with the original description. Typed link targets preserve the saved XML fields and isolate application arguments from other target kinds.

## Session ownership, Save, and recovery

### Ownership and session transitions

Acquire exclusive ownership of the configured session before loading it or offering recovery. If the configured session cannot load, report its path and reason and offer **Open Existing File** or **Cancel**. Failed exclusive access suppresses recovery. Use the normal Open checks and remember the replacement path only after it opens successfully. Cancel aborts startup. If `startup=default` resolves to a missing local `session.xml`, prompt to create the local default, browse for an existing session to import, or cancel startup. Create and open the local default under exclusive ownership and keep `startup=default`. Import uses the normal Open checks, including legacy conversion when applicable, and remembers the path only after successful open. During Open, retain the current session and its pending edits while acquiring ownership and validating the candidate. Keep the current session active on contention, cancellation, or failure. For New, conversion, and recovery Save As, reserve the destination before writing. Reuse the existing ownership when the destination is the active session and require the applicable overwrite confirmation. Release the former lock after a successful switch, or release the active lock when Exit completes.

Require Windows-enforced exclusive access to the actual session file. If another process already has the file open for content access, Link Manager must fail to acquire ownership. While Link Manager holds the session, competing programs must be unable to open it for reading, writing, or replacement. Evaluate an exclusive Windows file handle as the starting point. Apply the same contract to every storage medium. If a location cannot enforce it, report the failure and stop the operation. Verify contention through alternate paths to the same file, across program copies, and across clients where storage is shared. The OS releases local handles when the process terminates. [Windows file sharing modes](https://learn.microsoft.com/en-us/windows/desktop/api/fileapi/nf-fileapi-createfilew)

### Confirmed save

File > Save and `Ctrl+S` prompt before writing pending edits. Choosing **Save** in the New, Open, or Exit prompt authorizes that save. **Cancel** leaves the working state and saved bytes as they were. **Discard** takes effect when the requested switch or exit succeeds. A canceled or failed New or Open after choosing Discard retains the active edits and their recovery eligibility.

After confirmation, stage a complete, validated snapshot and durably journal the exact previous bytes in the program directory. Write through the already-held handle. A denial before mutation preserves the previous bytes. After mutation, an uncommitted write requires verified rollback before normal access resumes. If rollback is blocked, preserve the journal and pending edits. At startup, if reconciliation cannot be completed, report the error and offer **Open Existing File** or **Cancel**. A verifiable last known saved session can be opened through that choice. Qualify the protocol and crash recovery on Windows and representative storage. Report success only after the committed snapshot is durable under the tested storage conditions and superseded recovery copies are ineligible. Treat the confirmed snapshot as the saved baseline. Later edits remain pending and eligible for capture. Keep undo history and the opening snapshot. On failure, retain pending edits and stop any dependent action. [Windows file sharing modes](https://learn.microsoft.com/en-us/windows/desktop/api/fileapi/nf-fileapi-createfilew) [Microsoft file replacement documentation](https://learn.microsoft.com/en-us/windows/desktop/api/winbase/nf-winbase-replacefilea)

### Recovery within 10 seconds

While edits are pending, schedule background captures so that a complete copy containing a pending edit is available within 10 seconds of the edit on the reference workstation. Allow time for serialization and publication within that window. Continuous editing must still produce periodic complete snapshots. Publish each capture only after it is complete and validated, preserving the previous complete copy if capture fails or is interrupted. Report capture failures and retry while changes remain eligible. Recovery writes leave the session XML and remembered startup path unchanged.

Each running instance owns its own backup file in the program directory. Bind the capture to its source session, owning instance, and captured revision. Coordinate publication with save, switch, and discard so an older worker cannot publish a superseded copy afterward. Make save and discard outcomes durably recognizable at startup, including when interruption occurs between committing the new XML and removing the old capture. Retain eligible copies for newer edits. A second instance cannot offer or retire a copy still owned by a live instance.

After the configured-session lock check passes, validate eligible recovery data before normal session loading. If the user accepts recovery, use a Windows Save As dialog, confirm replacement where needed, acquire destination ownership, and commit the recovered session before opening it and remembering its path. Keep the copy available and return to the recovery prompt if the dialog is canceled or the save fails. If recovery is declined, durably retire the offered copy and continue normal validation of the configured path, including legacy conversion or the **Open Existing File** or **Cancel** flow if loading fails. After successful recovery, durably retire the consumed backup at its origin even if the recovered session is saved elsewhere. If instance A restores a backup from Location 1, instance B starting from Location 1 skips the prompt for that restored backup. An independent backup with its own pending edits can still be eligible.

## Decisions for approval

| Decision | Proposed direction and tradeoff |
| --- | --- |
| Test environments | Identify the exact OS builds, available x86 environments if x86 is feasible, and representative local, removable, synced, and network-backed storage configurations. Every location uses the same exclusive access requirement. |
| Public release runtime | Start with 8u101 for compatibility testing. Select the runtime to ship after reviewing clean-system test results, OS prerequisites, security patch level, and redistribution evidence. |

## Technical design and qualification

Specify the XML and INI formats, application interfaces, lock identity and alias handling, staged write and crash reconciliation protocols, capture scheduling and revision metadata, Windows API bindings, and reproducible build steps in [Technical Design](TECHNICAL_DESIGN.md). Qualify the actual portable packages under NFR-01 and NFR-09. Prioritize an early probe of exclusive access to the actual session file before, during, and after a confirmed in-place Save through the same held handle. Verify that competing opens and replacement attempts fail while the handle is held. Exercise crash boundaries during Save and recovery, including durable journaling before mutation and exact rollback verification before reopening an affected file after an uncommitted write. Also probe native Save As and the 10-second capture deadline under the NFR-05 workload. Use the approved storage matrix and record each tested runtime, OS, architecture, and filesystem.

## Execution boundaries

LinkManagerApp injects WindowsTargetLauncher into MainWindow. SessionMenuBuilder and the focused list route Run to the same visible-row snapshot as the button. The Swing-independent application.launch.BatchLauncher coordinates ordering, guards and OperationEvents. WindowsConsoleBatch owns console communication. All handles and JNA definitions stay in platform.windows. Launch workers share no executor, lock or persistence operation with editing, Save or recovery.

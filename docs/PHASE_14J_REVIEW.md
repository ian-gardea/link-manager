# Phase 14J · Workstation compatibility and release options

**NO-GO for public release. Continue local remediation and 14K preparation.**
The [matrix](COMPATIBILITY_MATRIX.md) records positive workstation evidence,
the D01 failure and 14 unavailable clean-machine combinations. No test here
establishes a supported Windows range. The [charter](PROJECT_CHARTER.md),
[NFR-01 and NFR-09](NON_FUNCTIONAL_REQUIREMENTS.md) and [decision rules](PHASE_14_TEST_PLAN.md#decision-rules)
remain in force. The owner's visual review in 14I covered usability only.

## Evidence and checkpoint

RC1 means the two unchanged [14B archives](PHASE_14_BUILD.md) from
`b0cb5872cbcfc546a989a4017b8b22890232fc3a`, build 042f993ad1.
The working tree contains later fixes. Before revising 14J, the local
checkpoint `Checkpoint-14J-5a14f2df` captured HEAD, status, a tracked
binary diff and hash-verified copies of 19 changed and 28 untracked files.
It is outside the repository. The index was empty. This is a restorable
working snapshot, not a commit or a release revision.

Keep ignored target evidence and private shared_files inputs in place.
Do not clean the workspace to prepare a release. For a future checkpoint
commit, review paths individually, especially trial logs and fixture references.
Stage only reviewed code, scripts and redacted documentation. Keep raw logs
and private XML out of commits. Build a fresh candidate from a separate clean
checkout of the reviewed commit. Preserve RC1 and the original results.

## Scope options for owner review

| Option | What can be said | What would still be required |
| --- | --- | --- |
| Approved first release | Self-contained Windows 7 and later, including Windows 7 and recent Windows tests, x86 and x64 where feasible | Actual clean standard-user tests without Java for every claimed combination. Native x86 requires its own OS. Finish all gates, charter scenarios and distribution review. |
| Proposed narrower first release | One x64 package targeting Windows 11 x64 only. State the exact tested build. No x86 package or claims for other Windows versions. | Owner approval of revised charter, NFR-01, matrix, About, documentation and packaging scope. Retain clean Windows 11 x64 testing, all other applicable gates and distribution review. This remains blocked today. |
| Private evaluation now | Local trials on the existing workstation with disposable data | Prefer x64 in a writable short ASCII path. Keep backups. RC1 has known conversion failures. Use a corrected candidate before relying on it for migration. No public upload. |

**Recommendation.** Keep the approved scope pending review. Use private
evaluation now. If a public release is still desired, consider the x64-only
option. It reduces the matrix but cannot by itself clear D01, D02, SMB
evidence, clean-machine testing or package retests. Removing the clean-machine
requirement or allowing a path restriction would be independent decisions.

### Draft compatibility notice for the current test build

> Link Manager 2.0.0-rc.1 was exercised on one Windows 11 Home x64
> workstation, build 26300.10251, with Java already installed. The x64
> package used its bundled 64-bit runtime. The x86 package used its bundled
> 32-bit runtime under WoW64. Other Windows builds, native 32-bit Windows
> and clean systems without Java remain unverified. Startup, file dialogs,
> shell integration and file locking may behave differently elsewhere.
> Extract the complete ZIP into a short writable ASCII path. Both packages
> failed to start under a folder named 東京 on this workstation. Some valid
> 1.0 sessions fail conversion in RC1. Preserve your originals.

### Draft release notes if the narrower scope is approved

> This release targets Windows 11 x64 only. The download includes a 64-bit
> Java runtime. No native 32-bit Windows package is offered. Windows 7,
> 8, 8.1, 10 and other architectures are outside this release's support
> scope. Extract all files together into a new writable directory. Keep
> the previous version and back up session files before upgrading.

Before use, add the actual candidate identifier, hash and verified OS builds.
Report unresolved limitations honestly. Never infer a clean-machine result
from the development host or carry a repaired source result into release notes.

## Remediation decisions

**D01 · Startup paths.** Reproduce with the actual EXE and with java.exe
separately. On code page 1252 the two EXEs failed in 東京. Only the direct
x64 runtime probe selected installed Java. The wrapper alone cannot explain
both failures. Prefer a prototype that handles Unicode from process launch
through bundled JVM discovery. Evaluate a compatible runtime and launcher
together, including the command helper. Compare against the pinned baseline
and document new OS, architecture, size and licensing constraints. Reject
silent use of installed Java, reliance on short names or a system locale change.

- Owner decision needed if the working combination drops Windows 7, x86 or
  Java 8, or if an explicit extraction-path limitation is preferred. A warning
  alone does not clear the current High finding.
- Exit evidence includes both native launches and direct probes in spaces,
  café and 東京, a path outside each tested locale's code page, missing-runtime
  refusal with Java installed, loaded DLL path and bitness, saved session
  reopen after relocation and a controlled command-helper launch. Repeat
  on every approved configuration.

**D02 · Distribution evidence.** Use the [distribution inventory and unsent draft](PHASE_14_DISTRIBUTION.md).
Keep the hold until a reviewer can match each distributed binary to its
evidence. This is an evidence plan, not a determination of license rights.

- For each retained Zulu archive obtain exact source, patches, build
  instructions and evidence covering the Microsoft DLLs and API sets.
  Reconcile the 49 DLL entries per runtime by version and hash.
- Establish the provenance, accompanying notices and applicable exception
  evidence for the pinned Launch4j libgcc.a and build process. Otherwise
  rebuild or replace the affected component from documented inputs.
  Recheck the header, MinGW, application dependencies and bundled notices.
- Owner decisions include permission for any vendor inquiry, whether to
  replace unsupported components and how to provide matching sources.
  Retain the reviewed evidence and verify access to the exact sources,
  build scripts and notices before public delivery. Requalify changed
  artifacts. No vendor contact or publication is authorized here.

## 14K retest register

Use a new RC number, revision, build ID and SHA-256 per ZIP. Test both
packages unless the owner approves a smaller matrix. Match checks to the
[traceability record](REQUIREMENTS_TRACEABILITY.md). No results transfer
automatically from RC1. Preserve failed attempts.

| Finding or gate | Required evidence on the replacement |
| --- | --- |
| B01, B02, NFR-09 | Clean online build using the documented trust configuration, offline rebuild, staging retry, inventory, pinned inputs, ZIP layout, checksum and portable smoke. Run both classpath layouts and reconcile every discovered check. |
| D01, D02, NFR-01/02 | Apply the exit tests above. Repeat the workstation runner and clean-machine trials separately. Verify real executable, icons, non-elevated identity, local writes, restart and offline Help. Review final distribution evidence. |
| E01, NFR-08 | Repeat five editing trials. After Save compare Edit with the tab strip and link list focused. Confirm the selection command appears when applicable. Check shared Delete labels and keyboard routing. |
| F01, NFR-04 | Run Test-LegacyConversion without -WorkingSource and the independent comparison. Repeat all eight fixtures and six branches per architecture, especially www, relative file, .url and lowercase %windir%. Compare original hashes and ordered output. Never launch private targets. |
| G01, NFR-03/10/11 | Reproduce the 296-character rollback path, verify original bytes and journal retirement. Run the complete [storage matrix](PHASE_14_STORAGE.md) against packaged classes. The current storage runner compiles working sources first. Adapt it before scoring. Include NTFS, USB, confirmed sync, independent SMB, fault boundaries, interrupted recovery and separate owners. |
| I01, I02, NFR-08 | Repeat the [keyboard workflow](PHASE_14_INTERACTION.md) and pointer cases. Verify empty and populated pane focus, Notifications title, aligned columns, dark inactive tabs, System and Light themes, 10–24 pt and live changes. |
| NFR-05/06/07/11 | Repeat [five trials per action and stress cases](PERFORMANCE_RESULTS.md), pending dispatch, complete capture, notification and log thresholds, accepted versus completed launches, known-active skips, unknown status, duplicate targets, relaunch and queue saturation. |
| Entire package | Run Test-PackagedFunctions and check discovery, including MixedRunCheck. Reconcile changed tests with RC1 behavior. Do not use working-source overlays to qualify a ZIP. |

## Manual acceptance still to reconcile

Use every unchecked subcase of [MANUAL_REGRESSION](MANUAL_REGRESSION.md)
and its linked procedures. Earlier observations count only for the precise
build and actions recorded. The following maps the eight charter scenarios.

1. **C1 · Portability.** Clean extraction, first use and restart without
   Java or elevation. Verify Explorer and taskbar icons, disconnected Help,
   bundled version, moved default and absolute custom paths. Exercise native
   Import, cancel, invalid input and replacement. Check the write inventory.
2. **C2 · Blank 1.0.** Decline, cancel Save As, reject overwriting source,
   handle failure, convert to one empty Default tab and restart.
3. **C3 · Populated 1.0.** Confirm visible conversion and skip summary,
   separator boundaries, saved order and a controlled Startup batch. Use
   only generated harmless entries. Verify private inputs by comparison only.
4. **C4 · Test Various.** Individually and in visible order run controlled
   URL, file, folder, authorized share and CMD, with failure then success.
   Check actual destinations, WAIT, early console close, queue, session
   changes, suppression of stale feedback and progress at all log levels.
5. **C5 · Startup and persistence.** Missing, invalid and locked paths,
   alternative selection and cancellation, failed rollback and fallback,
   both recovery choices, native Save As, denied write, retry, restart and
   no stale offer. Cover pending New/Open/Exit with Save, failure, Cancel,
   Discard and subsequent picker cancellation. Compare the full saved model.
6. **C6 · Editing.** Keyboard-only and mouse paths, menus, multiselection,
   text isolation, link types and arguments, Explorer drops including stale
   completion, column sizing, tooltips, sorting, section and tab moves.
7. **C7 · Safeguards.** All link and section deletion routes, merge, last
   tab, irreversible warnings, cancellation, multi-step Undo after Save,
   Redo invalidation and Undo All through restart.
8. **C8 · Settings and help.** Level changes including OFF, rotation, denied
   writes and recovery, live preferences, reset, display removal, offline
   instructions, Escape, About and bundled license. Review external navigation
   separately without contacting a vendor.

## Phase decisions

- **Before 14K qualification** agree on scope or retain the original. Start
  triage now. Resolve release-blocking code issues, prepare a reviewed source
  checkpoint and build an identifiable replacement. Keep D02 open while
  evidence is gathered. A blocked environment does not prevent local retests.
- **Before 14L** reconcile every test, defect, waiver request and unavailable
  environment against one final artifact set. Record all eleven gates and
  eight charter scenarios with evidence. A NO-GO report can proceed with
  gaps. A GO requires every applicable pass, no open Critical or High issue,
  reviewed lower-severity deferrals, distribution clearance and owner sign-off.
- **Before 15** require the owner's explicit release decision on the exact
  verified artifacts, final notices, accessible corresponding sources,
  release notes and checksums. No release tag, upload or vendor contact
  is part of this review.

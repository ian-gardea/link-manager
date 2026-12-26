# Phase 14 regression and release acceptance

**14A planning baseline · b0cb587 · Release on hold**

Use the [14B build record](PHASE_14_BUILD.md) for the selected regression
packages and build verification results and the [14C regression record](PHASE_14_REGRESSION.md)
for automated coverage and remaining trials. The tables below record initial availability.

See the [14D matrix](COMPATIBILITY_MATRIX.md) and [distribution review](PHASE_14_DISTRIBUTION.md)
for tested configurations and publication blockers.

The [14E functional results](PHASE_14_FUNCTIONS.md) separate packaged
checks from the [manual regression checklist](MANUAL_REGRESSION.md).

See the [14F conversion record](PHASE_14_LEGACY.md) for authentic
writer fixtures, V1 results and the required replacement-package retest.

The [14G storage record](PHASE_14_STORAGE.md) and [14H performance results](PERFORMANCE_RESULTS.md)
track recovery, responsiveness and stress limits on the reference workstation.

See the [14I interaction record](PHASE_14_INTERACTION.md) for keyboard and
mouse observations, visual fixes, retest evidence and owner review status.

**14J test availability.** Only the current Windows 11 Home x64 workstation
is available. Carry the [compatibility gaps](COMPATIBILITY_MATRIX.md)
into 14K and 14L. The [scope comparison and release notes](PHASE_14J_REVIEW.md)
are proposals for owner review. The charter and acceptance criteria remain unchanged.

The owner approved comprehensive regression, automated checks wherever repeatable,
shared manual testing and explicit owner sign-off. This plan records scope only.
No Phase 13 result counts as final acceptance. Start every available case at
NOT TESTED. Record missing prerequisites as BLOCKED.

Use the [traceability matrix](REQUIREMENTS_TRACEABILITY.md) to select tests,
the [strategy](TEST_STRATEGY.md) for procedures and the [eleven gates](NON_FUNCTIONAL_REQUIREMENTS.md)
and [charter](PROJECT_CHARTER.md#release-criteria) for acceptance. Apply every
clause, including negative paths. Record conflicts for review before scoring.

## Execution order and deliverables

| Stage | Work and completion evidence |
| --- | --- |
| 14A | Map requirements, scenarios, environments, fixtures, owners and decision rules. |
| 14B | Preserve both RC1 archive pairs. Follow [BUILD](../BUILD.md) and the [handoff](PHASE_14_HANDOFF.md) from a clean committed checkout including packaging assets. Record full revision, clean status, tool and runtime pins, online build and cached offline rebuild, build IDs, SHA-256 per ZIP and extraction results. Identify one fresh pair for regression. |
| 14C | Run `./scripts/Test-LinkManager.ps1 -Layout Both` on an interactive Java 8 development host. Reconcile discovered checks with both run logs, inspect assertions against the matrix and add missing repeatable tests. Record skips and failures individually. |
| 14D | Start COMPATIBILITY_MATRIX.md. Test both packages early for startup, JVM selection, icons and Unicode extraction. Track [runtime, DLL and launcher source obligations](PHASE_13_PACKAGING.md) separately through closure. |
| 14E | Expand matrix IDs into MANUAL_REGRESSION.md with steps, prerequisites, expected results and negative cases. Exercise normal workflows and feature interactions. |
| 14F | Compare legacy conversions with independent expected contents and original hashes. |
| 14G | Exercise ownership, rollback, interrupted writes and recovery on isolated media. |
| 14H | Record each measurement and stress observation in PERFORMANCE_RESULTS.md. |
| 14I | Complete keyboard, mouse, visual and exploratory passes. Owner reviews usability. |
| 14J | Complete clean-machine and compatibility records, retaining blocked cells. |
| 14K | Reconcile DEFECT_REGISTER.md, retest fixes and rerun full applicable regression on the final pair. |
| 14L | Write PHASE_14_ACCEPTANCE.md with per-gate and charter results, remaining risks, evidence, release recommendation and owner decision. Reserve tagging and publication for Phase 15. |

Codex prepares fixtures, scripts, checks, analysis and records. The owner provides
hardware access and reviews the interactive results with Codex. Start the defect
register at the first finding. Use a separate trial record for each package,
environment and attempt using the [handoff template](PHASE_14_HANDOFF.md#trial-record).
Keep raw logs, screenshots and private data outside version control. Use redacted
evidence references in tracked reports.

## Environment inventory

| Windows | Native x86 ZIP on x86 | Native x64 ZIP on x64 | x86 ZIP under WoW64 |
| --- | --- | --- | --- |
| 7 SP1 | BLOCKED | BLOCKED | BLOCKED |
| 8 | BLOCKED | BLOCKED | BLOCKED |
| 8.1 | BLOCKED | BLOCKED | BLOCKED |
| 10 | BLOCKED | BLOCKED | BLOCKED |
| 11 | N/A, no native x86 OS | BLOCKED | BLOCKED |

These are clean standard-user trials without installed Java. No separate clean
machines or VMs are currently available. Prioritize Windows 7 SP1 and recent
Windows first when access becomes available. For each applicable cell verify
ZIP identity, extraction into paths with spaces, accented characters and characters
outside the system code page, launch without elevation, loaded JVM path and
bitness, icons, offline Help with networking disabled, creation, editing, launch,
settings, save, move and restart. Run all applicable matrix cases on the claimed
configurations. Keep reference timing and build checks on their designated hosts.

| Additional environment | Initial status and use |
| --- | --- |
| Windows 11 Home x64, Core build 26300.10251 | Tested x64 natively and x86 under WoW64. See the [14J review](COMPATIBILITY_MATRIX.md) for limitations and failures. |
| Local NTFS and synchronized folder | Local storage passed [14G](PHASE_14_STORAGE.md) after G01 retest. Active synchronization remains unverified. |
| Portable USB drive | D drive, removable exFAT. Both architectures passed [14G](PHASE_14_STORAGE.md) working-source checks. |
| SMB share and independent second client | BLOCKED pending access. Local aliases cannot close the cross-client case. |

Repeat integrity, ownership and recovery on each medium. Use disposable copies,
controlled faults, simulated disk exhaustion and isolated child processes.
Never fill a real volume, interrupt host power, disconnect a live user drive or
propagate destructive tests to shared user data. Record any unsafe or unavailable
trial as blocked. A missing environment does not narrow the approved claims.

## Fixture inventory

Keep originals in ignored `shared_files/ChatGPT/`. Verify SHA-256 before copying
and after testing. Compare each working input with its pre-trial bytes. Never
launch private entries or include their names or targets in public evidence.

| Legacy input | SHA-256 | Coverage |
| --- | --- | --- |
| session-complex.xml | `232E7A52AF388D9842BC1AF7647328AFB7D396BA89C02A112D8FBE17B7E3EEDC` | Owner-supplied 1.0 file. Four tabs with 30, 19, 8 and 35 rows. Expect 47 WEB, 29 PATH and 8 CMD links, eight separators, leading links, one tab without separators and no skip notice. |
| session-blank.xml | `1D66276E58C360D9DF55FB5D646062D0F6BE204B65DEFD876D9076B685D2C9A6` | Found alongside the supplied file. One empty Default tab. Confirm 1.0 provenance or regenerate before authentic acceptance. |

Neither file supplies Startup or CUSTOM_VAR. In 14F use the available 1.0 source
to investigate generating a genuine Startup session with harmless probes. Keep
authentic Startup launch acceptance BLOCKED until available. Prepare mixed and
all-skipped CUSTOM_VAR cases separately. Label synthetic supplements explicitly.
Record fixture version, generation parameters and hash for every new input,
including malformed XML, populated 2.0, Unicode, locked and read-only cases.

## Reference measurements

Record the owner's workstation OS, CPU, RAM, local storage and power profile
before testing. Use 20 tabs, 100 sections and 5,000 evenly distributed links.
For each package record five individual trials per action using NFR-05 endpoints.
Every trial must meet its limit. Cold start ≤5 s, switch and sort each ≤500 ms,
confirmed save ≤2 s, first batch progress ≤1 s. Repeat switching during a pending
launch. Check complete pending recovery within 10 s under NFR-11.

Explore 10,000, 25,000 and 50,000 links with repeated opens, editing, Undo and
controlled batches. Record memory, responsiveness, failures and saved contents.
Do not impose daily-use timings at these sizes. Investigate crashes and data
loss regardless of scale. Explore boundaries such as empty selections, a last
remaining tab, pending launches during session changes and denied settings writes.

## Decision rules

Use PASS, FAIL, BLOCKED, NOT TESTED or NOT APPLICABLE with a written rationale
for exclusions. Preserve failed attempts. Record ID, severity, affected case,
candidate, reproduction, expected and actual behavior, evidence, fix revision
and linked retest. Fix during Phase 14, add a regression check where practical
and rerun affected cases immediately. Assign a new RC number to replacement
packages after fixes and record fresh hashes. Never transfer a pass to changed binaries.

Critical covers corruption, loss, unrecoverable sessions and serious security
issues. High covers crashes, broken required behavior and failed mandatory gates.
Both block release. Review Medium workarounds and Low cosmetic issues individually
with the owner and record any deferral. No deferral overrides a mandatory case.

Recommend GO only with every required case passed on the approved matrix,
all eleven gates and charter scenarios satisfied, no open Critical or High
defects, reviewed deferrals, licensing and source obligations closed, accurate
public claims and an identifiable reproducible candidate. Otherwise record NO-GO
and list outstanding evidence. Only the owner can approve release.

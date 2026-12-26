# Phase 14 — Regression and release acceptance handoff

**Use [Phase 14B build 042f993ad1](PHASE_14_BUILD.md) for local regression. Hold publication.**
The original Phase 13 handoff below records the earlier candidate and open trials.
The two ZIPs have mixed development-host results. No release gate has received
final acceptance. Use disposable sessions and keep the original ZIPs intact.

## 14J to 14K

Continue on the owner's Windows 11 workstation. See the [14J decision](PHASE_14J_REVIEW.md)
and [workstation evidence](COMPATIBILITY_MATRIX.md).
Use a fresh candidate for [14K retests](DEFECT_REGISTER.md). Verify F01
conversion, G01 rollback, I01 focus and I02 contrast against both packages.
Repeat E01 after Save. Keep D01 visible even when testing in an ASCII path.
Keep D02 on the publication checklist. Record local readiness and outstanding
release gates separately in 14L.

## Identify the historical Phase 13 candidate

Use `target/releases/2.0.0-rc.1-4176f8a2b9/` and compare the selected ZIP's
SHA-256 with the [13I archive record](PHASE_13_PACKAGING.md#13i--package-integrity-and-preliminary-smoke-tests).
The earlier 13G pair has the same version and filenames but lacks the
portable README and changelog. Do not mix those builds.

Run the [extraction checks](../BUILD.md#test-extracted-candidates) on the
build host. Transfer only the verified package to an authorized clean test
environment. Run LinkManager.exe there as a standard user without a JDK
or system Java. Keep results separate for each environment and package.

The review checkout was based on `f2eea6dcaabaab62974ca734bbf6165a0dcba5ad`
with uncommitted Phase 13 changes. That commit alone cannot reproduce the
candidate. Record a complete source revision including new packaging assets
and scripts, then rebuild from a clean checkout for NFR-09. Record fresh
hashes for each rebuild. Treat replacement binaries as new test subjects.

## Resolve before publication

| Issue | Evidence needed to close |
| --- | --- |
| Runtime and launcher licensing | Complete the [13B source review](PHASE_13_PACKAGING.md#source-and-release-checks) for both Zulu builds, including third-party DLLs and the 13E libgcc review. Retain matching source and document access alongside downloads. If changing runtimes, repeat packaging and compatibility checks. |
| Unicode extraction paths | Reproduce the [13E failure](PHASE_13_PACKAGING.md#local-smoke-results-and-limitations) on the candidate. Record system locale, path and JVM loaded. Verify a fix on both architectures with spaces, accented names and characters outside the system code page. An ASCII workaround leaves the Unicode trial open. |
| Source and build traceability | Record the clean revision, JDK, wrapper, tool and runtime pins, first online build and cached offline rebuild. Capture package hashes and repeat extraction checks. |
| Acceptance and public text | Resolve failed gates, complete the charter scenarios and verify public claims against recorded results. Update local-testing language, draft notes and source links before rebuilding the public package. Reserve tagging and upload for Phase 15. |

## Environment order

1. **Development host.** Repeat the automated suite and packaged smoke
   tests. Record the reference workstation, power profile and fixture
   versions before performance measurements. Use isolated copies for
   crash, memory pressure and interrupted-write trials.
2. **Compatibility first.** Test Windows 7 SP1 x86 with the x86 ZIP and
   Windows 7 SP1 x64 with the x64 ZIP early. Test a recent Windows x64
   installation with no Java. Record x86 under WoW64 separately from
   native x86. A failed startup calls for a runtime or launcher review
   before investing in the remaining trials on that configuration.
3. **Remaining claims.** Include Windows 8, 8.1 and 10 and each additional
   OS and architecture combination proposed for release. Record untested
   combinations explicitly. Exercise local, removable, synced and network
   storage, including a second SMB client for ownership trials.

## Acceptance checklist

Use the [full gate definitions](NON_FUNCTIONAL_REQUIREMENTS.md#release-gates),
[manual procedures](TEST_STRATEGY.md) and [charter scenarios](PROJECT_CHARTER.md#release-criteria)
as the pass criteria. The table summarizes the next evidence to collect.

| Gate | Open trial |
| --- | --- |
| 01 Compatibility | Clean first launch, correct JVM, no elevation, offline Help with networking disabled, Explorer and taskbar icons, save and restart. |
| 02 Portability | Create, Import and Cancel. Move the closed folder, inventory writes, verify local defaults and unavailable custom paths. |
| 03 Integrity | Compare populated XML after restart. Exercise failed writes, cancellation, forced interruption and rollback on each medium. |
| 04 Conversion | Obtain authentic blank and populated 1.0 files. Test cancellation, original file preservation, Startup order, separators and skipped CUSTOM_VAR reporting. |
| 05 Performance | Run five trials per action with 20 tabs, 100 sections and 5,000 links. Check each result against the specified timing limits, including a pending launch. |
| 06 Launch | Exercise the charter's Test Various tab, visible order, failure followed by success, duplicate suppression and relaunch. |
| 07 Settings | Verify all logging thresholds, notifications with logging off, persisted preferences and denied writes. |
| 08 Keyboard | Complete editing and launch workflows without the mouse. Check focus, confirmations, offline instructions and About. |
| 09 Repeatability | Rebuild from recorded source and capture environment, checksums, fixture versions, timings and evidence. |
| 10 Ownership | Test two instances, aliases, external handles and another SMB client before, during and after Save and termination. |
| 11 Recovery | Verify pending edits captured within 10 seconds, unchanged original bytes, recovery to a new file, cancellation, denial, discard and interrupted capture. |

Also execute the manual editing scenarios for drag and drop, sorting,
moving entries, deletion safeguards, Undo after Save and Undo All.

## Trial record

Copy this block for each gate and environment. Preserve failed attempts
and link the retest to the original finding.

```text
Gate / charter scenario and date
Source revision and build ID
ZIP filename and SHA-256
Windows edition, build, OS architecture, JVM version and bitness
User privileges, installed Java, network state and system locale
Extraction path, storage medium and fixture revision
Reference CPU, RAM, storage and power profile for timed trials
Steps, expected outcome and actual result
Individual timings and evidence paths
Result (pass / fail / blocked / untested), finding and retest reference
```

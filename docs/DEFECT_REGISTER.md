# Phase 14 findings

Keep failed attempts linked to their retests. See the [14J remediation
and retest register](PHASE_14J_REVIEW.md) for decisions and evidence needed
before closure. D01 and D02 remain High and open. The later source fixes
have not been qualified in replacement packages.

## B01 · Maven certificate chain · Medium · Workaround verified

Online attempt 82d22137ed on JDK 8u101 failed to resolve the first Maven
plugin from Central with a PKIX path error. Expected normal dependency
resolution. See `target/14-pkix.log`. Retry 042f993ad1 passed with the
process-local Windows trust store setting in [BUILD](../BUILD.md).
No changes to trusted certificates or application binaries. Review the
documented prerequisite at sign-off.

## B02 · Runtime staging access denied · Medium · Monitor

Cached offline attempt 6b047563b8 passed both layouts, then Windows denied
the x86 Zulu directory rename to runtime in New-PortableLayout.ps1.
Expected both ZIPs. No release directory was produced. The error occurred
in a OneDrive checkout. The cause is unconfirmed. See the pre-failure log
`target/14-6b047563b8.log` and the incomplete tree under
`target/b14/target/rc-6b047563b8/stage.pending-*`. Exclude it from use.

Repeat the offline build into a fresh directory. See the [build record](PHASE_14_BUILD.md)
for retest results. If reproducible, capture the locking process or permissions
and compare with a local unsynced build before changing staging behavior.
Escalate if this prevents repeatable packaging.

14D retest on 2026-12-24. The 14B retry succeeded. Three further runs of
New-PortableLayout.ps1 in the clean clone with the 042f993ad1 inputs
each matched all 390 staged files by SHA-256. See
`target/b14/target/b02-360a2c4/run1` through `run3`. The initial
working-tree comparison stopped on CHANGELOG.txt (LF in the working
checkout versus CRLF in the clone). Directory moves succeeded there too.
No repeatable rename failure or established cause. Keep the existing
fail-closed staging behavior and review on the next build.

## D01 · Non-ANSI extraction path · High · Open

NFR-01 and PORT, both 042f993ad1 ZIPs. [Reproduction and evidence](COMPATIBILITY_MATRIX.md).
On code page 1252, launching under 東京 should open the disposable
session using only bundled Java. Both EXEs exit 1. Independent runtime
checks fail on x86 and select installed Java on x64. The ASCII test path
allows other work to proceed. It does not close this release blocker.

## D02 · Distribution evidence · High · Open

Publication hold for both ZIPs pending [source and licensing evidence](PHASE_14_DISTRIBUTION.md).
Keep original notices and require matching source and documented coverage
before clearing this hold. No external requests have been sent.

## E01 · List command lookup during repeated editing · Test corrected, manual follow-up

Both 042f993ad1 architectures failed EditingCheck.trial at the lookup of
Select Links in Section in `target/func-7751ae6fe0`. The test assumed
list focus after a save dialog. SessionMenuBuilder omits that command when
the tab strip owns focus. The failing run did not capture the focus owner.
EditingCheck now requests and waits for list focus before each timed trial
and reports the owner on a missing command. Both architectures passed five
trials in `target/func-6249891b93`. No production behavior changed. In 14I
verify focus after Save and compare both menus using physical input. Reopen
as an application finding if the command is unavailable with a link focused.

## F01 · Supported 1.0 targets rejected · High · Source fixed, package retest open

Both RC1 packages from 042f993ad1 failed conversion of writer-generated
www hosts, relative files, local .url shortcuts and lowercase %windir%
paths. One such entry blocked conversion of the entire file. See the
[14F record](PHASE_14_LEGACY.md) for fixtures and results. LegacySessionV1
now preserves these targets and validates their mapped types. Working-source
tests passed on both bundled JVMs. Repeat on replacement ZIPs without
`-WorkingSource` and retain fresh hashes before closing this finding.

## G01 · Long rollback path · High · Source fixed, package retest open

On x86 in the OneDrive directory a partial legacy save restored the original
bytes but failed to reopen. MoveFileExW returned error 3 while retiring the
prepared record at a 296-character path. Reproduced locally outside OneDrive.
SessionFileLock now uses extended absolute paths for long journal moves.
OwnershipCheck verifies restored bytes and retirement of the prepared record.
Both architectures passed the [14G retest](PHASE_14_STORAGE.md). Repeat on
replacement packages. UNC paths remain unverified and D01 remains separate.

## I01 · Invisible pane focus · High · Source fixed, package retest open

NFR-08 requires visible keyboard focus in both panes. On x64 RC1, Tab from
the tab strip into a list with no selection gave no clear indication. Tabbing
through the action buttons into Notifications also left no reliable focus
cue. Ctrl+A selected the notification text, confirming where focus had gone.
PaneFocus now reserves a two-pixel outline outside each scroll pane. EditingCheck
asserts that the outline follows focus, preserves insets and retains the title.
Repeat on both replacement packages with empty and populated tabs.

## I02 · Dark inactive tabs · Medium · Source fixed, package retest open

On x64 with Dark at 24 pt, Archive and Tab 1 displayed light text on a
light gray background while Work was selected. AppearanceStyle now uses the
dark window background for inactive Metal tabs. SettingsCheck verifies the
dark palette after live application. Inspect the main and Settings tabs
again on both replacement packages. See the [14I record](PHASE_14_INTERACTION.md)
for retests and the owner's visual assessment.

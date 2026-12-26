# Phase 14G · Storage and recovery

Local NTFS and removable exFAT passed after retest. Release acceptance remains open.
Windows 11 Core 26300.10251, x64 host, Zulu 8u514 x86 and x64 from
2.0.0-rc.1-042f993ad1. JDK 8u101 compiled working sources ahead of packaged
classes. These tests exercise storage on the selected volume with the JVM
on C. Repeat against replacement builds before release.

Run scripts/Test-StorageMedia.ps1 with -ReleaseDirectory pointing at the
extracted release pair. The default parent is Windows temp. Supply -Parent
for an isolated writable location. Each run creates LM14G-<id> under that
parent and keeps results.csv and per-architecture output in target/storage-<id>.
The three generated USB folders were removed after verification.

| Parent | Initial suite | Ownership and Startup retest | Modeled power loss |
| --- | --- | --- | --- |
| C temp, NTFS | 1b1274585b3e4421959db95f137accea | b12f5e7ed28142da9d587568f3550076 | 948e5bcebdd2426ab0990ce351b710ea |
| D root, USB exFAT | baa3c3a7abe94c529cb9df3141c0b8ed | 1187e0d6b7ec47a292139e521e8e3fe2 | 43738d859446488c92c0121c707dc659 |
| OneDrive workspace, target/sync14g-a1a7a02d, NTFS | 18b1eee42ec74140aa2a4d51e1317dad | ae1c7e74b6eb44cfbe43ea204f9aa36e | e05ec90ee75e44d988ff83d1559b070a |

29 of 30 initial checks passed. The OneDrive run compiled each architecture
separately. x86 exposed G01 and x64 already included the fix. All 18 targeted
checks passed. The offline regression passed 19 checks in each of Separate
and Combined layouts under target/checks-1ae7fd5c5ade4788ae3948736944a8ae.

- Ownership tested competing processes, external handles, mapping, rename,
  delete and replacement across saves and termination. Case aliases ran on
  both filesystems. Hard links ran on NTFS only.
- Transaction exercised injected failures, 14 halt boundaries, interrupted
  creation and missing metadata. A half-length write modeled partial capacity
  exhaustion. Save failed, pending edits and undo remained available, and
  the original bytes were preserved. No volume was filled and native disk-full
  error reporting was not verified. PowerLoss modeled torn writes during save
  and rollback by mixing old and new bytes after child termination with a
  surviving marker. Restart restored the prior bytes and retained interrupted
  work. No physical power interruption or live drive removal was attempted.
- Recovery, Startup and Lifecycle covered concurrent instances, interrupted
  capture, retries, decline, cancellation, fallback and pending New/Open/Exit.
  A populated two-tab session with four target types and an empty section
  survived an edit and forced process exit. Scripted prompts recovered edits
  to a new file, preserved the saved original byte for byte and verified no
  stale offer on restart. Native picker interaction remains separate.

| Capture timing in ms | Recovery maximum x86 / x64 | Populated capture x86 / x64 |
| --- | --- | --- |
| Local | 4185 / 4099 | 2065 / 2084 |
| USB | 4452 / 4123 | 2080 / 2075 |
| OneDrive directory | 4155 / 4203 | 2141 / 2067 |

All observed captures met the 10 s limit. These measure snapshot availability,
not time to complete interactive recovery. Keep the 14H workload gate open.

The OneDrive process was running but the marker and six session files returned
state 0 without the [Windows Cloud Files in-sync flag](https://learn.microsoft.com/en-us/windows/win32/api/cfapi/ne-cfapi-cf_placeholder_state).
Count this as local coverage only. Repeat with confirmed active synchronization.
SMB ownership and recovery remain blocked pending a share and independent
second client. Other Windows versions and clean machines remain unverified.

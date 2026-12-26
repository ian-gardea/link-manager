# Phase 14H · Performance and stress

**NFR-05 instrumented results · PASS on RC1 x86 and x64.** All five trials per
architecture met every limit. The same workloads also met the NFR-11 capture
deadline. The remaining recovery interactions are tracked in the
[storage record](PHASE_14_STORAGE.md) and [manual checklist](MANUAL_REGRESSION.md).
Retest replacement packages. These results apply to the [14B ZIPs](PHASE_14_BUILD.md)
for 2.0.0-rc.1-042f993ad1 only.

## Reference workstation and method

Windows 11 Home x64 build 26300.10251, Intel Core Ultra 9 386H, 31.4 GiB
reported RAM, ADATA LEGEND 700 NVMe, C drive NTFS, Balanced power plan.
JDK 8u101 compiled probes. Each run used its checksum-verified package JARs and
bundled Zulu 8u514 JVM. No production source was overlaid.

Run the following from the repository in an interactive Windows session with
JAVA_HOME set to the JDK. Use the new output directory for the second command.

```powershell
.\scripts\Test-Performance.ps1 -ReleaseDirectory target/releases/2.0.0-rc.1-042f993ad1
.\scripts\Test-PerformanceBoundaries.ps1 -Work target/perf-c606f064aa
```

SessionFixtures generated 20 tabs × five sections × 50 descending PATH links
for daily use. Stress changed links per section to 100, 250, 298 and 500.
Each XML has a fresh commit UUID. The [trial logs](PERFORMANCE_TRIALS.txt)
include fixture SHA-256 values, individual timings and memory samples.
Raw stdout and stderr remain under target/perf-c606f064aa.

- Cold timing uses Windows process creation to Java wall-clock time after
  portable LinkManagerApp startup, enabled 255-row first list and synchronous
  paint. Each trial uses a fresh JVM and the same seeded session. OS caches
  were left intact. This measures the bundled Java process, excluding Explorer
  and the launcher script.
- Each action trial uses a fresh JVM and session in local temp. Swing timings
  include immediate painting and toolkit sync. Switch from tab 1 to 2, invoke
  Run on five selected links, measure the first painted progress entry, wait for
  controlled dispatch to block, switch to tab 3 and sort by Name. No external
  targets run. Release the worker after edit and Undo. The repeat stress pass
  restores Custom sort. Timings exclude physical input and monitor latency.
- Capture spans rename through polling, decoding and comparing every tab
  against the pending revision. The owned file and remembered path must stay
  unchanged. Save spans automated confirmation through insertion of the success
  notice. Closing releases the lock for independent full XML comparison.
- The controlled measurements cover the timing portions of N01 and LP09.
  Physical interaction, visual review and manual WAIT remain separate checks.

## Daily trials

All values in milliseconds. Cold and action trials are paired by ordinal.
Limits apply individually. The pending column measures a second tab switch.

| JVM | Trial | Cold | Switch | Sort | Save | Progress | Pending | Capture |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Limit | Each | 5000 | 500 | 500 | 2000 | 1000 | 500 | 10000 |
| x86 | 1 | 1167 | 9.769 | 14.083 | 181.365 | 11.093 | 8.198 | 2110.716 |
| x86 | 2 | 1111 | 7.529 | 11.341 | 177.499 | 9.591 | 8.304 | 2114.162 |
| x86 | 3 | 1104 | 7.219 | 13.231 | 193.335 | 8.509 | 7.999 | 2110.839 |
| x86 | 4 | 1134 | 7.774 | 14.855 | 187.133 | 10.89 | 9.407 | 2090.187 |
| x86 | 5 | 1279 | 8.209 | 12.623 | 203.554 | 7.76 | 8.496 | 2080.184 |
| x64 | 1 | 1306 | 12.763 | 15.444 | 136.477 | 10.242 | 7.743 | 2111.557 |
| x64 | 2 | 1266 | 10.775 | 14.753 | 141.928 | 10.553 | 8.194 | 2112.528 |
| x64 | 3 | 1299 | 11.92 | 10.779 | 150.674 | 8.588 | 7.023 | 2115.024 |
| x64 | 4 | 1225 | 9.883 | 11.811 | 135.975 | 12.594 | 8.087 | 2095.417 |
| x64 | 5 | 1243 | 13.087 | 11.204 | 139.764 | 9.617 | 6.225 | 2118.09 |

## Stress observations

Two passes per size in one process, including reopen of the first saved
revision. Times in milliseconds. Peak working set in MiB is the maximum
observed process high-water mark sampled every 100 ms, including the test
driver and verification data. Heap samples in the logs include uncollected
objects. No daily-use timing gate was applied here.

| JVM | Links | Pass | Open | Switch | Progress | Pending | Sort | Edit + Undo | Capture | Save | Peak MiB |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| x86 | 10000 | 1 | 814.492 | 9.979 | 9.540 | 7.588 | 17.957 | 13.688 | 2203.997 | 315.440 | 108 |
| x86 | 10000 | 2 | 220.704 | 13.532 | 9.731 | 12.511 | 11.027 | 11.230 | 2177.114 | 257.351 | 108 |
| x86 | 25000 | 1 | 1225.725 | 7.642 | 8.606 | 7.497 | 16.666 | 14.934 | 2417.006 | 647.051 | 179 |
| x86 | 25000 | 2 | 346.158 | 8.422 | 7.184 | 7.012 | 9.547 | 8.309 | 2414.878 | 618.073 | 179 |
| x86 | 29800 | 1 | 1078.700 | 9.363 | 10.441 | 9.380 | 16.468 | 18.391 | 2465.563 | 707.248 | 192 |
| x86 | 29800 | 2 | 510.831 | 8.605 | 8.844 | 9.674 | 12.275 | 10.848 | 2504.298 | 698.364 | 192 |
| x64 | 10000 | 1 | 925.576 | 7.962 | 11.328 | 7.937 | 13.670 | 15.990 | 2124.878 | 206.455 | 275 |
| x64 | 10000 | 2 | 164.600 | 9.512 | 5.739 | 6.603 | 7.887 | 7.828 | 2068.893 | 198.813 | 275 |
| x64 | 25000 | 1 | 971.750 | 7.854 | 11.623 | 12.026 | 16.142 | 16.354 | 2279.316 | 433.352 | 632 |
| x64 | 25000 | 2 | 244.455 | 16.970 | 10.396 | 11.157 | 9.447 | 13.431 | 2198.277 | 453.562 | 632 |
| x64 | 29800 | 1 | 1020.295 | 8.462 | 10.793 | 5.843 | 14.359 | 17.866 | 2267.089 | 484.338 | 690 |
| x64 | 29800 | 2 | 263.660 | 7.338 | 5.797 | 7.741 | 10.084 | 7.856 | 2197.945 | 471.404 | 690 |

All accepted sizes preserved the expected saved contents on both passes.
The 29,800-link case exercises 149,503 XML elements and attributes.
The 50,000-link shape requires 250,503, beyond the documented
[150,000-field parser limit](TECHNICAL_DESIGN.md). Both architectures
rejected it twice, preserving the prior editor, its pending rename, Undo,
the active path and the oversized file bytes. Editing and saving that size
remain untested. Capacity depends on XML shape and file size.

x86 rejected both opens in 83.825 and 93.262 ms with a peak working set of 97 MiB.
x64 rejected both opens in 77.572 and 40.490 ms with a peak working set of 242 MiB.

## Boundary checks and earlier attempts

Both packaged JVMs passed BoundaryTrial. Empty selection produced no progress
or dispatch. Deleting the only tab supplied Default and Undo restored the
original. BatchLauncherCheck held console creation across New, Open, close
and unchanged session generations. A read-only INI caused AccessDeniedException,
preserved the original bytes and left no staged file. Retry after restoring
write access persisted the change. This verifies storage behavior. Check the
visible settings warning in 14I. Logs are in each architecture's boundary.out.

The initial run in target/perf-ec071571cd compiled probes separately by
architecture. Seven x86 action processes attempted an independent read
while the session was exclusively owned. Windows denied access before Save.
The corrected probe reads through the existing owner and independently
checks disk after close. Both initial 50,000-link opens also stopped at
the XML limit. The rerun explicitly checks safe refusal and adds the
near-limit case. [Initial measurements](PERFORMANCE_INITIAL.txt) are
retained separately and excluded from the tables.

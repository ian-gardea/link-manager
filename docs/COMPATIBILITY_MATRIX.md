# Windows compatibility matrix

**14J · Current workstation only · Personal testing can continue**

The owner has one available test setup. Approved release scope is unchanged.
The tested environment is Windows 11 Home (Core), 26H2, build 26300.10251,
x64, with Java already installed. The registry build and both [14B archive
hashes](PHASE_14_BUILD.md) were rechecked in 14J. The [14J decision record](PHASE_14J_REVIEW.md)
compares options and lists remaining work. No additional OS or clean
installation was exercised.

For personal use, prefer the x64 package in a short writable ASCII path.
Use copies of important sessions while testing. The x86 result covers WoW64
only. On other Windows versions or clean installations, bundled JVM startup,
native dialogs, shell launches and locking remain uncertain. No failure on
an older OS has been established. The extraction-path failure below occurred
on the current machine and remains a separate known issue.

All 14 applicable clean-machine cells remain BLOCKED for lack of access.
They do not prevent local 14K work. NFR-01 and broad Windows release
qualification remain open. Preserve these gaps in the 14L decision and
repeat local checks on replacement binaries. The [14I source retests](PHASE_14_INTERACTION.md)
do not change the original package results.

## 14J retest · 2026-12-25 local · 2.0.0-rc.1 build 042f993ad1

**24/24 scoped checks passed.** This count excludes the failures and
unavailable environments below. Codex ran [Test-Workstation](../scripts/Test-Workstation.ps1)
from PowerShell on local NTFS. The test tool used JDK 8u101 to compile
only drivers. Each package supplied the application JAR, libraries and
Zulu 8u514-b01 JVM. No working-source application classes were used.

From the repository, verify both ZIPs against the independent 14B record,
set JAVA_HOME to a Java 8 JDK and run `.\scripts\Test-Workstation.ps1`.
The script creates new folders under target, changes only test copies and
restores the caller's JAVA_HOME and PATH. It deliberately leaves the final
test copies with JNA renamed for the negative case. Never distribute them.

| Check or observation | x86 on WoW64 | x64 on Windows 11 |
| --- | --- | --- |
| Native LinkManager.exe PE machine | x86 | x86 |
| Actual javaw.exe and loaded jvm.dll PE machines | x86, bundled client | x64, bundled server |
| Native starts from another working directory, in spaces, after moving to Moved café and with custom configuration | PASS 3/3 | PASS 3/3 |
| Launcher and application process tokens on each native start | PASS filtered, non-elevated | PASS filtered, non-elevated |
| First-run Cancel without creating XML, Create, save and reopen via packaged application driver | PASS | PASS |
| Pending action cancellations, Undo, Redo, Save and Undo All, relocation with saved tab and hidden Type | PASS | PASS |
| Absolute custom file opens with distinct tab. Missing file shows path, reason, Open Existing File and Cancel. Cancel retains settings. | PASS | PASS |
| Driver checks missing JNA message | PASS | PASS |
| Java socket-denied Help, all 11 topics, reuse, About and GPL | PASS | PASS |
| Separate standard-user account without administrative membership | BLOCKED | BLOCKED |
| OS networking disabled throughout Help | BLOCKED | BLOCKED |

**Boundaries.** Both wrapper and child matched the desktop user, had
TokenElevation zero and no active Administrators role. A filtered token
establishes standard privileges during execution. A dedicated non-admin
account was unavailable. JAVA_HOME was unset and PATH restricted to
Windows directories for the trials. Installed Java remained present.
The wrapper's PE architecture does not determine the application's bitness.
The observed loaded modules came from each extraction. Native windows
closed normally and session hashes were unchanged across those launches.

The packaged Swing driver checked actual tab labels, settings and prompt
actions. Session XML, INI, transaction database and logs were observed in
the moved program directories. Custom XML was placed outside deliberately.
This inspection is not a system-wide write audit. [OfflineHelp](../scripts/OfflineHelp.java)
denied Java SocketPermission requests, verified denial with a control and
counted zero requests during HelpCheck. No system network settings changed.
This exercises packaged Help resources independently of the EXE. Native
network calls are outside this guard. A disconnected host trial remains
blocked pending an isolated machine or approved network interruption.

**Local evidence.** Final per-process results and ZIP hashes are in
`target/j-0e879382/results.csv` with stdout and stderr alongside it.
The earlier `target/j-7110d615` run passed 16 checks before adding wrapper
tokens and custom paths. Do not add those counts. The initial token probe
in `target/j-59287c78` stopped before launch because the identity query
needed token duplication access. The corrected probe requested that access.
In `target/j-ui-f6df58`, the desktop tool could not target native first-run
or missing-JNA dialogs. Five isolated JVMs including one retry required
cleanup. Both fresh missing-JNA driver checks then confirmed the message
and absence of a new session database. Native prompt appearance remains
unverified. Explorer and taskbar icon rendering remain NOT TESTED.

## 14D evidence · 2.0.0-rc.1 build 042f993ad1

Use the [build record](PHASE_14_BUILD.md) for both ZIP identities.
Record fresh results for replacement packages. Trial date 2026-12-24 local.
Windows Core 26300.10251, amd64, en-US, ANSI code page 1252, installed
Java available. The desktop had a JDK. Privilege level was not qualified.
The x86 package ran under WoW64. Neither package has a clean-machine pass.

## Development workstation

| Trial | x86 WoW64 | x64 native |
| --- | --- | --- |
| EXE in a folder with spaces | PASS, client JVM | PASS, server JVM |
| EXE in café folder | PASS, client JVM | PASS, server JVM |
| EXE in 東京 folder | FAIL, exit 1 | FAIL, exit 1 |
| EXE via short name of another 東京 extraction | FAIL, version detection | FAIL, version detection |
| Direct runtime in spaces and café | PASS, 32-bit 8u514 | PASS, 64-bit 8u514 |
| Direct runtime in 東京 | FAIL, java.dll missing from discovery, exit 2 | FAIL, system 8u513 selected, exit 0 |
| Missing runtime with installed Java available | PASS, rejected | PASS, rejected |
| Missing JNA | No session opened, error text unverified | No session opened, error text unverified |
| Explorer and taskbar appearance, elevation, offline Help | NOT TESTED | NOT TESTED |

### Reproduce and interpret

1. Check each SHA-256 against the build record. Use the [runtime probe](../scripts/Test-RuntimePaths.ps1)
   per [BUILD](../BUILD.md#test-runtime-paths). Check both java.home and reported version.
   This exercises java.exe independently. It does not establish what the EXE loaded.
2. For each native trial extract a fresh copy beneath a uniquely named test
   directory. In that copy only, set diagnostics to DEBUG and create session.xml
   containing `<session version="2"><tab name="Probe" sort="CUSTOM"/></session>`.
   Leave the default session path intact. Start LinkManager.exe with
   `--l4j-debug` from a different working directory. Keep installed Java in
   PATH and JAVA_HOME for the fallback test.
3. Inspect the exact extracted javaw.exe process and its loaded jvm.dll.
   Expect runtime/bin/client on x86 or runtime/bin/server on x64. Close
   the unedited window normally. Check the flushed application log for
   Session opened and Shutdown and inspect launch4j.log for version and exit.
   For missing-file trials rename runtime or app/lib/jna-5.18.1.jar in a new
   copy before starting. Require a useful error and no new session database.
4. Repeat on every supported locale and architecture after a fix. Put a
   character outside that locale's code page in the path. Keep a true
   Unicode test even where the filesystem generates short names.

**Evidence.** Local directory `target/d-26cc6a4/` contains the disposable
trials and reconciled.csv. The original live log check ran before flush.
Reconciliation used the closed logs for all four successes. Discard the
earlier incomplete harness attempt in `target/d-15ecfbf/`. Both healthy
EXEs reported 2.0.0-rc.1, contained asInvoker and seven PNG signatures,
and selected the expected bundled JVM. Visual rendering remains open.
Both missing-runtime logs reported the absent bundle. The missing-JNA
trials loaded bundled Java and required forced cleanup after observing no
session database. Do not count those as complete UI passes.

The separate probe in `target/paths-7860aa5ee2/results.csv` reports four
passes and two failures. No application JVM was observed for the failed
東京 EXE trials. The system Java result came from the separate direct
runtime probe only. The earlier [UTF-8 manifest experiment](PHASE_13_PACKAGING.md#local-smoke-results-and-limitations)
and the short-name failure rule out those workarounds for qualification.
Changing just the wrapper leaves Java 8 runtime discovery unresolved.
Keep RC1 for independent local tests in short ASCII paths. Before replacing
the launcher or runtime require a prototype to pass all six path probes,
both native path sets, missing-runtime isolation, session save/reopen and
CMD helper launch. Preserve native Windows 7 and x86 requirements and
recheck licensing. See [D01](DEFECT_REGISTER.md).

## Clean standard-user machines without installed Java

| Windows | Native x86 | Native x64 | WoW64 |
| --- | --- | --- | --- |
| 7 SP1 | BLOCKED | BLOCKED | BLOCKED |
| 8 | BLOCKED | BLOCKED | BLOCKED |
| 8.1 | BLOCKED | BLOCKED | BLOCKED |
| 10 | BLOCKED | BLOCKED | BLOCKED |
| 11 | N/A, no native x86 OS | BLOCKED | BLOCKED |

No independent clean environments available. Start with Windows 7 SP1
and recent Windows. Apply the [full procedures](PHASE_14_TEST_PLAN.md#environment-inventory)
and NFR-01 including legacy conversion and representative launch. Keep
separate records per machine, locale, build and architecture. No
supported-platform claim has been approved.

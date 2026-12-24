# Phase 13 — Windows release packaging

**13J decision.** Proceed with local Phase 14 regression using build
`4176f8a2b9`. Public distribution remains on hold. See the
[Phase 14 handoff](PHASE_14_HANDOFF.md) for the test matrix and blockers.

## 13A — Feasibility

Proceed with two unsigned portable ZIP candidates, x86 and x64. Keep Java 8,
GPLv3, a new icon, manual migration and automated packaging. Use 2.0.0-rc.1
for the first candidate. The 13A tests used Maven version 2.0.0.

### Runtime selection

Use the complete non-JavaFX Azul Zulu CA JRE 8u514-b01 for each architecture.
[Runtime pins](../packaging/windows/runtimes.json) identify the exact archives.
Azul supplied a matching pair that passed local checks. The
[Temurin platform list](https://adoptium.net/supported-platforms/) did not
establish equivalent Windows x86 coverage. No Temurin binaries were tested.

Both downloads matched the SHA-256 values from Azul's package metadata
([x86](https://api.azul.com/metadata/v1/zulu/packages/06b6bac5-5d28-42d2-b0eb-7fcc812109e4),
[x64](https://api.azul.com/metadata/v1/zulu/packages/f28a1498-c1a7-491c-907b-d9627184602c)).
Verify before extraction and fail on mismatch. Copy the contents of the
archive's top folder into runtime/ so runtime/bin/javaw.exe is present.
Keep java.exe for WindowsConsoleBatch and retain all notices. Phase 13B
must review redistribution and corresponding source obligations, including
the OpenJDK portions identified in Azul's readme.txt. Review updates before
release and repeat verification whenever pins change.

### Local evidence

On 64-bit Windows build 26300, Maven Wrapper offline test-compile with JDK
8u101 produced separate test-classes and classes directories. For each
extracted bin/java.exe, -version reported 1.8.0_514-b01 (win32 Client VM
or win64 Server VM). Run each class with -ea and those two directories,
JNA 5.18.1 and sqlite-jdbc 3.49.1.0 on the classpath.

| Class and arguments | x86 | x64 |
| --- | --- | --- |
| linkmanager.storage.session.TransactionCheck | Pass | Pass |
| linkmanager.platform.windows.DialogCheck | Pass | Pass |
| linkmanager.ui.swing.HelpCheck 2.0.0 | Pass | Pass |

Use the actual Maven version as the HelpCheck argument. Initial runs
without it failed. These checks exercise native storage, Windows dialogs
and Swing resources from compiled classes. The x86 VM ran under 64-bit Windows.

### Launcher feasibility and remaining gates

Use the [Launch4j GUI header and path-only search](https://launch4j.sourceforge.net/docs.html)
for the 13E prototype. Set path to runtime, omit minVersion and maxVersion
to avoid registry fallback, and set requires64Bit for x64. False permits
either VM, so verify the x86 runtime architecture during assembly.
Use an external app/link-manager.jar with app/lib dependencies and main
class linkmanager.LinkManagerApp. The 13E tests superseded the proposed
EXEDIR argument with a portable flag and JAR-relative root lookup.

* 13E/13I must prove the executable uses the bundled VM from paths with
  spaces and Unicode, including launch from another working directory.
  Remove the runtime in a disposable copy with system Java available.
  Require a clear error and no fallback. Check missing dependencies too.
* Windows 7 remains required. Vendor support for this build on Windows 7
  is unconfirmed. Test early on Windows 7 x86 and x64 if available.
  Phase 14 must exercise clean machines without installed Java, including
  native 32-bit Windows and recent Windows x64. Check DLL loading, offline
  Help, session saves and recovery, and child process launch. Hold any
  failing package and revisit the runtime or wrapper before release.

## 13B — Dependency and licensing inventory

Local packaging can proceed. **Hold public distribution of both ZIPs**
pending the runtime review below. This inventory applies to the pinned
inputs only. Repeat it when versions or package contents change.

### Assembly instructions

Copy the repository LICENSE to LICENSE.txt, and copy
[THIRD-PARTY-NOTICES.txt](../packaging/windows/THIRD-PARTY-NOTICES.txt)
and the entire [licenses directory](../packaging/windows/licenses/) to
the ZIP root. Preserve the complete JRE, including its legal files.
Keep both JARs intact, including native payloads for other platforms.
The table records the local files inspected, not independent signatures.

| Input | SHA-256 |
| --- | --- |
| net.java.dev.jna:jna:5.18.1 | 260c4b1e22b1db9e110ee441c4f13ce115f841fa48c41d78750986214b395557 |
| org.xerial:sqlite-jdbc:3.49.1.0 | 5c8609d2ca341deb8c6f71778974b5ba4995c7d32d7c7c89d9392a3e72c39291 |
| [Launch4j 3.50 Windows workdir](https://repo.maven.apache.org/maven2/net/sf/launch4j/launch4j/3.50/launch4j-3.50-workdir-win32.jar) | 8bf47901a201211e46c6785809861bd255d4f9b3f98e9103474a3501f7c58b14 |

* [JNA](https://github.com/java-native-access/jna/blob/5.18.1/LICENSE)
  offers a choice. Use Apache 2.0 and retain META-INF/LICENSE as JNA.txt.
  The [native build](https://github.com/java-native-access/jna/blob/5.18.1/native/Makefile)
  includes libffi. Preserve its [permission notice](https://github.com/java-native-access/jna/blob/5.18.1/native/libffi/LICENSE)
  as libffi.txt.
* SQLite JDBC supplies Apache-2.0.txt and Zentus.txt from LICENSE and
  LICENSE.zentus under META-INF/maven/org.xerial/sqlite-jdbc/. Retain
  David Crawshaw's full BSD conditions. The [SQLite engine](https://www.sqlite.org/copyright.html)
  is public domain. Neither JAR contained a separate NOTICE. Preserve
  [Apache section 4](https://www.apache.org/licenses/LICENSE-2.0#redistribution)
  notices if either input changes. SLF4J API 1.7.36 is optional in the
  driver POM and absent from the tested classpath. Exclude it.
* [Launch4j](https://launch4j.sourceforge.net/) distinguishes the BSD
  build tool from the MIT code linked into the EXE. The workdir's
  head/LICENSE.txt and w32api/MinGW.LICENSE.txt supply Launch4j-head.txt
  and MinGW.txt. In 13E confirm the actual header and linked runtime
  objects, including any libgcc runtime exception terms. Exclude the
  workdir, ld, windres, Maven, plugins and build JDK from both ZIPs.

### Source and release checks

1. Under [GPLv3 section 6(d)](../LICENSE), publish the matching Link Manager
   source, resources and build scripts alongside the binaries at no extra
   charge. Verify the tagged source contains the packaging inputs and
   identify the source download in the GitHub release.
2. The JRE's LICENSE section 3 covers GPLv2 binary distribution. Plan to
   offer equivalent access to complete corresponding runtime source from
   the same release, including applicable patches and build scripts.
   The Classpath Exception concerns linking. Azul's offer to recipients
   alone does not establish that our distribution meets section 3.
3. Obtain matching source and build-specific licensing information from
   azul_openjdk@azul.com using the readme codes below. Verify coverage
   for both architectures, including bundled third-party DLLs, before
   publishing. Archive the evidence with the release records. If coverage
   cannot be established, revisit 13A and repeat the runtime tests.

| JRE 8.98.0.201 | Azul readme source request code |
| --- | --- |
| x86 | bb9c5256-cf74-4b9c-b2e0-22239a5f93e4 |
| x64 | 92af7e4d-12ae-4451-8804-b79c3b85d927 |

Azul's [repository guidance](https://support.azul.com/hc/en-us/articles/360058780152-How-is-the-repository-for-Zulu-different-since-Jul-2020)
discourages CA redistribution. Its [CA/SA comparison](https://support.azul.com/hc/en-us/articles/360051512551-What-s-the-difference-between-CA-and-SA-bundles-of-Azul-Zulu-Builds-of-OpenJDK)
discusses licensing risk. Neither establishes a blanket ban on these ZIPs.
The bundled DISCLAIMER preserves applicable open-source rights. The
[October licensing page](https://docs.azul.com/core/tpls/october-2026/zulu8_jdk_tpl.html)
lists 8u511 and 8u512, so it cannot verify this 8u514 build.

## 13C — Version and application metadata

Change the project version in [pom.xml](../pom.xml) once per candidate
or release. Maven filters application.properties for About and writes the
title, version and vendor into the JAR manifest. Keep the session XML
format version independent of the software version.

Run `./scripts/Get-ReleaseMetadata.ps1` from the repository root.
Use its Version for both Launch4j text versions and WindowsVersion for
both numeric versions. Use Name, Description, Author, Copyright and
Executable for product name, file description, company, legal copyright
and original filename. Jar identifies the Maven output before assembly.
ZipX86 and ZipX64 identify the distribution archives.

| Project version | Windows numeric version |
| --- | --- |
| 2.0.0-rc.1 | 2.0.0.1 |
| 2.0.0-rc.2 | 2.0.0.2 |
| 2.0.0 | 2.0.0.65535 |

The first three fields must fit unsigned 16-bit integers. Reserve revision
65535 for final builds so they sort after candidates 1 through 65534.
The packaging script accepts only these two version formats.

Verified the offline Maven package, JAR manifest and HelpCheck with
2.0.0-rc.1 on both 13A runtimes. The editing lab produced matching
metadata. Temporary POM trials checked final and RC ordering and rejection
of zero or oversized RC numbers, overflow, leading zeros and snapshots.
Inspect actual Windows file properties after building the EXE in 13E.

## 13D — Application icon and branding

![Link Manager](../src/main/resources/icons/link-manager-64.png)

The original white and mint chain sits on a rounded blue tile. Swing
uses the PNGs in src/main/resources/icons for the frame and the 32 px
image for About. Use [LinkManager.ico](../packaging/windows/LinkManager.ico)
as the Launch4j icon in 13E. It embeds the same seven PNGs.

To change the artwork, edit [BuildIcons.java](../scripts/BuildIcons.java)
and regenerate both sets together from the repository root using JDK 8.

```powershell
New-Item -ItemType Directory -Force target/icons | Out-Null
& "$env:JAVA_HOME/bin/javac.exe" -d target/icons scripts/BuildIcons.java
& "$env:JAVA_HOME/bin/java.exe" -cp target/icons BuildIcons
```

Windows decoded 16, 24, 32, 48, 64, 128 and 256 px ICO frames. Each
embedded PNG matched the packaged JAR entry byte for byte. HelpCheck
passed on both candidate runtimes and SettingsCheck passed on x64.
Verify Explorer and taskbar appearance with the wrapped executable in 13E.

## 13E — Windows executable generation

Set JAVA_HOME to the Java 8 JDK and run
`./scripts/Build-Launcher.ps1 -Architecture Both`. The first run downloads
build tools from Maven Central. Use `-Offline` with a populated
target/launch4j cache. Every input must match [the pinned hashes](../packaging/windows/launch4j.sha256).
The CLI uses XStream 1.4.21 and only the project XML template.
Generated configs and extracted tools stay in unique build folders.

The unsigned GUI launchers are target/launchers/{x86,x64}/LinkManager.exe.
They require the following siblings in each architecture's staging directory.

* runtime/bin/javaw.exe and the complete matching runtime
* app/link-manager.jar copied from the versioned Maven output
* app/lib/ with the two versioned production JARs from 13B

Launch4j 3.50 uses the 32-bit GUI header for both EXEs. The x64 config
requires a 64-bit VM. Check x86 runtime bitness in assembly because the
x86 config permits either. The default link inputs include crt2.o,
guihead.o, head.o and the MinGW libraries listed by LdDefaults, including
libgcc.a marked GCC 4.8.1. Preserve the 13B notices and confirm the
[GCC runtime exception](https://www.gnu.org/licenses/gcc-exception-3.1.en.html)
coverage for these prebuilt objects before public release.

The launcher sets its working directory to the EXE folder and passes
`-Dlinkmanager.portable=true`. The application resolves the root above
app/ from its own JAR. It checks java.home against runtime/ and probes
JNA and SQLite classes before creating settings or session files.
Direct development launches retain the absolute programDir override.

### Local smoke results and limitations

* Verified the asInvoker manifest, all seven embedded PNGs, both version
  fields (2.0.0-rc.1 and 2.0.0.1), product and author on the build host.
* Started both EXEs from another directory with installed Java in JAVA_HOME
  and PATH. The disposable paths included spaces and café. Launch4j debug
  logs identified bundled 8u514, 32-bit and 64-bit respectively. Both
  opened the editing lab session, wrote local logs and shut down normally.
* Without runtime/ both logged the custom missing-runtime error and no
  registry search. PortableRuntimeCheck passed under both JREs.
* **Open path limitation.** A folder containing 東京 failed on this
  Western Windows host. An experimental UTF-8 manifest let the wrapper
  proceed but Java 8 itself failed on x86 and selected installed Java
  on x64. The experiment was removed. The application check rejects
  a mismatched VM after Java starts. It cannot fix a native startup failure.
  Use an ASCII extraction path for local testing. Revisit the launcher
  and runtime together before claiming arbitrary Unicode path support.
* Confirm visual Explorer and taskbar rendering, damaged distributions,
  native x86 and Windows 7 on the Phase 14 matrix. Hidden startup tests
  verify resources and lifecycle only. The 13B public release hold remains.

## 13F — Portable directory assembly

[New-PortableLayout.ps1](../scripts/New-PortableLayout.ps1) stages local
test candidates offline. Build the versioned Maven JAR and the matching
13E launchers first. Place the original ZIPs named in runtimes.json in
target/runtimes or specify their directory. The default Maven repository
is ~/.m2/repository. Override it with -Repository if needed.

The following example uses the 13A download cache and an isolated Maven
output. Set JAVA_HOME to the Java 8 JDK and run from the repository root.

```powershell
.\mvnw.cmd -o "-Dlinkmanager.buildDirectory=target/phase13f" package
if ($LASTEXITCODE) { throw 'Maven package failed' }
.\scripts\New-PortableLayout.ps1 -BuildDirectory target/phase13f -RuntimeDirectory target/phase13a
```

The default output is target/portable/{x86,x64}/LinkManager. Use
-Architecture x86 or x64 for one package. Use -OutputDirectory with a
fresh path for another run. Existing outputs, including any sessions or
settings created during testing, are never merged or replaced. Failed
runs can leave a sibling .pending-* directory. Exclude it from packaging.

| Location inside LinkManager | Contents |
| --- | --- |
| Root | LinkManager.exe, factory link-manager.ini, LICENSE.txt and THIRD-PARTY-NOTICES.txt |
| app/ | link-manager.jar with filtered About metadata, icons and offline Help |
| app/lib/ | Both unmodified JARs pinned in [libraries.sha256](../packaging/windows/libraries.sha256) |
| runtime/ | Complete architecture-specific JRE with the vendor wrapper folder removed |
| licenses/ | Six notices from 13B |

No session, recovery database, logs or user preferences are seeded.
First launch offers the normal default session choices. Run smoke tests
on separate copies. Phase 13G automated the build and archive step.
Phase 13H added the end-user README and change history.

Both candidates passed byte comparisons against the runtime archives
(182 files for x86 and 178 for x64) and had exactly 13 other files each.
The factory INI matched the source template. A corrupt ZIP was rejected
before extraction and an existing destination was refused.
Disposable copies of both layouts launched from a different working
directory, opened the editing lab session with their bundled JVMs and
logged clean shutdowns. Only the copies had INFO logging enabled.

## 13G — Automated local release builds

Run [Build-Release.ps1](../scripts/Build-Release.ps1) in PowerShell on
Windows with an interactive desktop, hard links available in TEMP and
JAVA_HOME set to a JDK 8 installation. From the repository root run

```powershell
.\scripts\Build-Release.ps1 -Architecture Both
```

Use x86 or x64 for a single candidate. Runtime downloads default to
target/runtimes. To reuse the 13A archives and existing local tool caches,
run

```powershell
.\scripts\Build-Release.ps1 -Offline -RuntimeDirectory target/phase13a
```

Offline assumes the Maven Wrapper distribution is already installed.
Maven must have all package plugins and dependencies in its local repository
(override with -Repository). Launch4j uses target/launch4j. A checksum
mismatch stops the build. Replace the damaged cache entry with the pinned
file before retrying.

Each run builds a fresh Maven package and runs the standalone checks with
separate and merged classpaths. A failed check or timeout prevents launcher
generation. Inspect target/rc-<id>/build/Separate and Combined for stdout
and stderr. The same run's exe and stage directories hold intermediate
launchers and clean portable layouts. These directories are local work files.

The command writes ZIPs under a new target/releases/<version>-<id> directory
or a new -OutputDirectory. Each ZIP has one LinkManager folder. The build
reopens each ZIP and compares every file with its staged SHA-256 hash.
Only after all requested archives pass does the build rename the pending
directory into place with SHA256SUMS.txt. Ignore .pending-* and .partial
files or directories from interrupted builds. Earlier outputs remain intact.

The checksum file describes that specific build. Timestamps can change
between builds. No Git tag, signing or upload occurs. The 13B redistribution
hold and 13E path limitation still apply.

The offline 2.0.0-rc.1 trial passed 18 checks in each layout on the build
JDK. Both archive hashes were independently recalculated after assembly.
Extraction yielded 195 files for x86 and 191 for x64, each under a single
LinkManager directory with the original factory INI. Negative tests rejected
a missing runtime, a damaged runtime and an existing output directory.
The online download path and clean-machine acceptance remain untested.

## 13H — Documentation and release notes

The [repository README](../README.md) covers everyday use and migration.
[BUILD.md](../BUILD.md) describes the release command, prerequisites,
offline caches, checksum verification and failure diagnostics.
[Release notes](RELEASE_NOTES.md) are an unpublished GitHub draft.
Review the draft against the actual release version, supported platforms,
source downloads and final ZIP names before publication.

The 13F and 13G file counts above describe builds before documentation
was bundled. Staging now adds two files beside LinkManager.exe.

| Package file | Maintained source |
| --- | --- |
| README.txt | [Portable guide](../packaging/windows/README.txt) |
| CHANGELOG.txt | [Change history](../CHANGELOG.md), readable as plain text |
| LICENSE.txt | [Application license](../LICENSE) |
| THIRD-PARTY-NOTICES.txt | [Component inventory](../packaging/windows/THIRD-PARTY-NOTICES.txt) |

Keep the six component notices in licenses/ and the complete runtime
legal files. Review the portable guide's local testing notice before
building a public release. The source and licensing checks in 13B
and the path limitation in 13E remain open.

Offline build 4176f8a2b9 passed 18 checks in each layout. The x86 ZIP
contained 197 files and x64 contained 193. Both ZIP checksums verified.
For each archive the four root documents, six component notices and five
runtime legal files matched their respective repository or vendor sources
byte for byte.

## 13I — Package integrity and preliminary smoke tests

Both 2.0.0-rc.1 candidates from build 4176f8a2b9 passed on the 64-bit
Windows development host. The original ZIPs were left untouched.

| Package | SHA-256 |
| --- | --- |
| x86 | f23f2903c07ff5d85fa5b13fc749f405c81dc32425fd87945cb7b2f1d2ab029c |
| x64 | 7d66f8034d9eb169dabfeab587700b5842fc522d1bca340a775050c86420e6bb |

### Repeatable checks

See [BUILD.md](../BUILD.md#test-extracted-candidates) for the command.
The [PowerShell runner](../scripts/Test-PortableRelease.ps1) and
[Swing driver](../scripts/PortableSmoke.java) stay outside the release.

* The archives matched SHA256SUMS.txt. A deliberately changed x86 test
  archive failed before extraction. Both clean layouts matched the expected
  file counts, version, INI, guides, notices and pinned library hashes.
  Every runtime file matched the corresponding verified Azul download
  (182 x86 files and 178 x64 files).
* Each bundled JVM ran the packaged application from a different working
  directory. With JNA and SQLite JDBC individually omitted from the classpath,
  startup showed the missing-library message before creating session files.
* With both libraries present, Create produced the Default tab. Renaming it,
  choosing Save on exit and restarting in another JVM restored the edited tab.
  The initial test sent Close during a regular asynchronous Save and timed
  out because the busy window ignores that request. The final driver tests
  Save on exit directly.
* HelpCheck exercised the 11 bundled topics, F1 binding, About version,
  icons and GPL text. SettingsCheck used its own temporary sessions to
  exercise preference changes and rollback against the packaged classes.
  Network access was not disabled.

### Separate Windows launcher checks

For each extraction, set logging to INFO in the disposable INI and record
the saved XML hash. With a different Java installation on PATH and in
JAVA_HOME, start LinkManager.exe with `--l4j-debug` from another directory.
Check launch4j.log, the javaw process path and the application log. Close
the window without edits and compare the XML again. Then copy only the EXE
to a new empty directory and repeat the launch to test the missing runtime.

Both EXEs selected their bundled 8u514 JVM (32-bit and 64-bit respectively),
opened the saved session and logged shutdown. XML hashes were unchanged.
Both isolated EXEs reported the missing runtime without launching system
Java. The checks used hidden windows. Visual review, disconnected Help,
clean machines and native OS coverage remain in Phase 14. The licensing
and path limitations from 13B and 13E remain open.

## 13J — Final packaging review

Retain the 13H archives identified in 13I for local testing. Recalculated
both hashes and compared the extracted files with the original outputs in
`target/rc-4176f8a2b9`. Both packages contained the same application JAR.

| Original build output | SHA-256 |
| --- | --- |
| Application JAR | ac950653b1f386c42237a1633216e4b776c4b938c01e61c983377f60f320643c |
| x86 package launcher | 38e4a9591247849e67a9f7683a8f82a6d588d56de933ec4bc795580127539638 |
| x64 package launcher | 99945fb4ae5567d138d79e1a8da3c74f241cb4c27fa6e271e8228e4f740b1f2a |

The original smoke test checked version metadata and JAR presence.
That left a same-version launcher swap undetected. The
[updated runner](../scripts/Test-PortableRelease.ps1) now checks both
binaries against the original build when supplied and rejects ambiguous
checksum records. Negative trials with disposable references rejected a
swapped launcher, an altered JAR, duplicate entries and malformed input.

Both integrity checks and all 12 packaged JVM checks passed again in
`target/smoke-d34ebf4232`. The 36 standalone test results belong to 13H.
Native EXE startup evidence belongs to 13I. No candidate binaries changed
in 13J. The [handoff](PHASE_14_HANDOFF.md) distinguishes this local
evidence from acceptance on clean systems.

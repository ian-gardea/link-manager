# Phase 14B build record

**Local regression baseline · 2.0.0-rc.1 · 042f993ad1 · publication on hold**

Use the online pair from `target/releases/2.0.0-rc.1-042f993ad1/` in the
main workspace. Verify the adjacent SHA256SUMS.txt and the values below
before use. The offline rebuild is repeatability evidence only. The same
version and filenames apply to all four pairs. Keep build directories separate.

## Build inputs and procedure

On 2026-12-23 (local time), a clean local clone under `target/b14` supplied
commit `b0cb5872cbcfc546a989a4017b8b22890232fc3a` for both runs.
The Phase 14 planning and build notes in the parent workspace are outside
the candidate. No application changes or fixes between runs required a version bump.

Windows Core build 26300.10251, amd64, en_US, Cp1252. Oracle JDK 8u101,
[wrapper 3.3.4 and Maven 3.9.16](../.mvn/wrapper/maven-wrapper.properties),
[Launch4j 3.50](../packaging/windows/launch4j.sha256),
[Zulu 8u514-b01 i686 and x64](../packaging/windows/runtimes.json) and
[pinned libraries](../packaging/windows/libraries.sha256). Use the pins
from the recorded commit. See [BUILD](../BUILD.md) for prerequisites.

Run from a fresh checkout with JAVA_HOME set. Use the same cache paths for
the second run. Substitute each printed ID in the verification step.

```powershell
$env:MAVEN_USER_HOME = "$PWD\target\mh"
$repo = "$PWD\target\m2"
.\mvnw.cmd -version
.\scripts\Build-Release.ps1 -Architecture Both -Repository $repo
# Verify the online pair before rebuilding
.\scripts\Test-PortableRelease.ps1 -ReleaseDirectory target\releases\2.0.0-rc.1-042f993ad1 -BuildWorkDirectory target\rc-042f993ad1
.\scripts\Build-Release.ps1 -Architecture Both -Repository $repo -Offline
.\scripts\Test-PortableRelease.ps1 -ReleaseDirectory target\releases\2.0.0-rc.1-bbf8905d73 -BuildWorkDirectory target\rc-bbf8905d73
```

The online sequence began with empty wrapper, dependency, launcher and runtime
caches. Attempt 82d22137ed fetched the wrapper and runtimes but failed on the
first Maven plugin's certificate chain. The retry used the process-local
Windows-ROOT setting in BUILD.md and retained the verified downloads.
The first attempt to start the offline script used the wrong working directory
and never entered the build. A fresh shell ran the offline command from the
correct location with the primed caches. Offline refers to build flags, not
a physically disconnected workstation.

## SHA-256 by build and architecture

| Build | ZIP | SHA-256 |
| --- | --- | --- |
| 042f993ad1 online | x86 | `18ea7f451b596215cb1743b675253d023249bf9b34c5f8f401ab17c801ec2b54` |
| 042f993ad1 online | x64 | `ace2d4b097d6236f4d484ac1be20a7a0c1f3e7bdaefc150f6cf343bcef2c125b` |
| bbf8905d73 offline | x86 | `c59e3cfaf36e355ca21445d712618de8f4a4580a123ece173058f8e813d6ac70` |
| bbf8905d73 offline | x64 | `671997fd20b62908ba81ebc214f2108929234bc38023cd89edd0367b8bc73995` |

## Verification

Offline attempt 6b047563b8 passed 36 checks but failed staging the x86
runtime. See [B02](DEFECT_REGISTER.md). Retrying the full command without
source changes succeeded as bbf8905d73. Both completed builds passed 18
standalone checks in each of Separate and Combined layouts, followed by
eight extracted checks per architecture. Each package matched its own EXE
and JAR, pinned libraries and runtime (182 x86 or 178 x64 files). Both
missing-library tests, create/save, reopen, Help and Settings passed.

All 390 staged paths matched across builds. Of these, 386 files matched
byte for byte. Both copies of the application JAR differed as archives but
all 170 internal files matched by name and SHA-256. Each launcher matched
after excluding occurrences of its PE timestamp and the checksum field
from an in-memory comparison. No binaries were edited. This demonstrates
repeatable local builds and checks, without byte-identical ZIPs.

Both pairs remain in `target/b14/target/releases/`. The selected pair was
copied to the parent releases directory and rehashed. The original 0982ad793e
and 4176f8a2b9 ZIPs still match their original hashes. The clone remained clean.
Local evidence in the parent target directory includes `online-14.log`,
`offline-14.log`, `online-smoke14.log` and `offline-smoke14.log`.
Detailed check logs are in the clone under `target/rc-<id>/build/`.

These smoke tests run bundled java.exe directly. Native EXE behavior,
Unicode paths, clean machines, other Windows versions, licensing and the
remaining acceptance evidence are open. NFR-09 awaits full matrix results.

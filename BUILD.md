# Build Link Manager on Windows

Run these commands in PowerShell from the repository root. Use a short,
writable ASCII checkout path. An interactive desktop and a temporary folder
on a volume supporting hard links are required for the Windows tests.

## Prepare the build machine

Install a **Java 8 JDK** and set `JAVA_HOME` to its installation directory.
The release script checks for `bin\javac.exe` and the JDK's `release` file.
The bundled JRE in an end-user package cannot compile the project.

```powershell
& "$env:JAVA_HOME\bin\javac.exe" -version
.\mvnw.cmd -version
```

Check that both commands report Java 8. Use the included Maven Wrapper.
Its first run downloads the [pinned Maven distribution](.mvn/wrapper/maven-wrapper.properties).
The first online build also needs Maven Central and the Azul CDN.

## Build local candidates

```powershell
.\scripts\Build-Release.ps1 -Architecture Both
```

Use `x86` or `x64` for one package. The command checks runtime hashes,
packages the application, runs all standalone checks with two classpath
layouts, builds the Windows launchers and assembles the portable folders.
It reads back each ZIP and compares its files with the staged content.
It never publishes artifacts or tags the repository.

| Input | Source or cache |
| --- | --- |
| Version, author, dependency versions | [pom.xml](pom.xml) |
| Maven dependencies and plugins | `$HOME\.m2\repository`, overridable with `-Repository` |
| Runtime ZIPs | [Runtime pins](packaging/windows/runtimes.json) and `target\runtimes` |
| Production JAR hashes | [Library pins](packaging/windows/libraries.sha256) |
| Launcher tools | [Launch4j pins](packaging/windows/launch4j.sha256) and `target\launch4j` |

After priming the wrapper and caches, add `-Offline`. To use existing JRE
archives, pass the directory containing the original ZIPs, for example

```powershell
.\scripts\Build-Release.ps1 -Offline -RuntimeDirectory target\phase13a
```

For a fresh dependency cache, set `$env:MAVEN_USER_HOME` to an empty
directory before invoking the wrapper and pass a separate empty directory
to `-Repository` on the first build. Keep both paths for the offline run.
Use a clean checkout so the runtime and Launch4j caches also start empty.

## Verify the result

The final output line before the checksums gives the new directory under
`target\releases`. To choose a location, pass `-OutputDirectory` with a
path that does not exist. Keep the ZIPs and `SHA256SUMS.txt` together.
In that directory run

```powershell
$ErrorActionPreference = 'Stop'
foreach ($line in Get-Content -LiteralPath .\SHA256SUMS.txt) {
    $expected, $name = $line -split '  ', 2
    $actual = (Get-FileHash -LiteralPath $name -Algorithm SHA256).Hash
    if ($actual -ne $expected) { throw "Checksum mismatch for $name" }
    Write-Output "Verified $name"
}
```

The hashes identify this build. Timestamps can differ on another run.
Extract each ZIP into a separate empty test directory. Check the version
in **Help > About**, press **F1**, create a test session, save a link and
reopen it. Keep test sessions and logs out of staged folders.

## Diagnose a failed build

- If Maven Central fails with a PKIX certificate path error on an older
  Java 8 JDK, use the Windows trust store in a new PowerShell session
  with no existing Maven options. Set
  `$env:MAVEN_OPTS='-Djavax.net.ssl.trustStoreType=Windows-ROOT -Djavax.net.ssl.trustStore=NONE'`
  and retry in that session. Close the session afterwards. This keeps
  certificate verification enabled and leaves the JDK trust store unchanged.

- For compilation alone, run `.\mvnw.cmd package`. To exercise the full
  standalone suite without packaging Windows binaries, run
  `.\scripts\Test-LinkManager.ps1 -Layout Both`. Maven alone does not
  execute the standalone checks.
- Look under the printed `target\rc-<id>\build\Separate` and `Combined`
  folders for per-check output and errors. Keep the desktop available.
- If an input hash differs, identify the damaged archive or JAR and restore
  the matching pinned file. Review version and licensing changes before
  updating pins. Exclude incomplete `.partial` and `.pending-*` paths.
- If the destination exists, choose a new directory. Completed outputs
  are preserved. A failed run may leave intermediate files in `target`.

## Test extracted candidates

From the repository root, pass the output directory of a trusted local
build to the [portable test script](scripts/Test-PortableRelease.ps1).
Replace the example path with the one printed by the build.

```powershell
.\scripts\Test-PortableRelease.ps1 -ReleaseDirectory target\releases\2.0.0-rc.1-4176f8a2b9 `
    -RuntimeDirectory target\phase13a -BuildWorkDirectory target\rc-4176f8a2b9
```

Use the same checkout, JDK 8 and runtime archive cache as the build.
Omit `-RuntimeDirectory` for the default target/runtimes cache. For a
single package add `-Architecture x86` or `-Architecture x64`. Supply the
original run's `target\rc-<id>` as `-BuildWorkDirectory` to compare the
launcher and application JAR byte for byte. If the build directory is
unavailable, omit this argument and record that the comparison was skipped.
Both packages must contain the same application JAR when tested together.
The script
executes code from the ZIPs. Only use trusted inputs. A checksum stored
alongside the ZIP cannot establish who built it.

The script checks the archives, extracts into new target/smoke-* folders
and compiles test drivers outside the application. It exercises the packaged
JAR with bundled Java, including missing libraries, first launch, saving,
reopening, Help and Settings. Check the printed folder for per-test logs.
The extracted folders contain test data after the run. Keep them out of
release packages. Test the actual EXE separately as described in
[Phase 13I](docs/PHASE_13_PACKAGING.md#13i--package-integrity-and-preliminary-smoke-tests).

## Test runtime paths

From PowerShell 7 on Windows, use a trusted build verified against the
independent build record. Replace the directory when the candidate changes.

```powershell
.\scripts\Test-RuntimePaths.ps1 -ReleaseDirectory target\releases\2.0.0-rc.1-042f993ad1
```

The script extracts a fresh package for each path and checks java.home,
version and bitness even on exit zero. Inspect results.csv in the printed
target directory. RC1 fails both 東京 checks on the code page 1252 host.
Repeat the [native trials](docs/COMPATIBILITY_MATRIX.md) separately.

## Before distribution

These are local test artifacts. Follow the [packaging review](docs/PHASE_13_PACKAGING.md)
for the outstanding runtime source, redistribution and launcher checks.
Verify the matching application source and build scripts, complete the
[acceptance tests](docs/TEST_STRATEGY.md) and review the
[draft release notes](docs/RELEASE_NOTES.md) before publishing.

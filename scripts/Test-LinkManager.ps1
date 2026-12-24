<#
.SYNOPSIS
Compile a fresh Maven test tree and run every standalone Check with assertions enabled.
.DESCRIPTION
Requires Windows, an interactive desktop, hard links in TEMP and a Java 8 JDK.
Use -Offline with a populated Maven cache. Each check gets its own JVM and output logs.
#>
[CmdletBinding()]
param(
    [ValidateSet('Separate','Combined','Both')][string]$Layout = 'Separate',
    [string]$Repository = "$HOME\.m2\repository",
    [ValidateRange(1,3600)][int]$TimeoutSeconds = 240,
    [switch]$Offline,
    # When building a release, package the same classes that the checks exercise.
    [string]$PackageDirectory
)
$ErrorActionPreference = 'Stop'
if (!$env:JAVA_HOME) { throw 'Set JAVA_HOME to the JDK directory.' }
$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
$repo = Split-Path -Parent $PSScriptRoot
Push-Location -LiteralPath $repo
try {
    [xml]$pom = Get-Content -Raw -LiteralPath pom.xml
    $goal = 'test-compile'
    if ($PackageDirectory) {
        $output = (New-Item -ItemType Directory -Path $PackageDirectory).FullName
        $goal = 'package'
    } else {
        $output = Join-Path $repo ("target\checks-" + [guid]::NewGuid().ToString('N'))
    }
    $options = @("-Dlinkmanager.buildDirectory=$output", "-Dmaven.repo.local=$Repository")
    if ($Offline) { $options += '-o' }
    & .\mvnw.cmd @options $goal
    if ($LASTEXITCODE) { throw 'Maven compilation failed.' }
    # Both current runtime dependencies are direct JARs with explicit versions.
    $jars = foreach ($dep in $pom.project.dependencies.dependency) {
        $group = $dep.groupId.Replace('.', '\')
        $name = $dep.artifactId
        $version = $dep.version
        (Resolve-Path -LiteralPath "$Repository\$group\$name\$version\$name-$version.jar").Path
    }
    $root = (Resolve-Path 'src\test\java').Path
    $checks = @(Get-ChildItem $root -Recurse -Filter '*Check.java' | Sort-Object FullName |
        ForEach-Object { $_.FullName.Substring($root.Length + 1).Replace('\','.').Replace('.java','') })
    if (!$checks.Count) { throw 'No standalone checks discovered.' }
    $layouts = if ($Layout -eq 'Both') { 'Separate','Combined' } else { $Layout }
    $failed = @()
    foreach ($mode in $layouts) {
        $logs = New-Item -ItemType Directory -Path "$output\$mode"
        $classes = @("$output\test-classes","$output\classes")
        if ($mode -eq 'Combined') {
            $combined = New-Item -ItemType Directory -Path "$output\merged"
            foreach ($folder in $classes) {
                Copy-Item "$folder\*" -Destination $combined.FullName -Recurse -Force
            }
            $classes = @($combined.FullName)
        }
        $cp = ($classes + $jars) -join ';'
        foreach ($check in $checks) {
            $prefix = Join-Path $logs.FullName $check
            $arguments = "-ea -cp ""$cp"" $check"
            if ($check -match '\.(Startup|Lifecycle)Check$') { $arguments += ' --aliases' }
            if ($check -match '\.HelpCheck$') { $arguments += ' ' + $pom.project.version }
            $process = Start-Process -FilePath $java -ArgumentList $arguments -PassThru -WindowStyle Hidden -RedirectStandardOutput "$prefix.out" -RedirectStandardError "$prefix.err"
            try {
                if (!$process.WaitForExit($TimeoutSeconds * 1000)) {
                    $process.Kill()
                    throw "Timeout running $check in $mode. See $prefix.err"
                }
                $process.WaitForExit()
                if ($process.ExitCode -ne 0) {
                    $failed += "$mode $check"
                    Write-Warning "FAIL $mode $check. See $prefix.err"
                } else {
                    Write-Output "PASS $mode $check"
                }
            } finally {
                $process.Dispose()
            }
        }
    }
    Write-Output "Ran $($checks.Count) checks per layout. Logs in $output"
    if ($failed.Count) { throw "Failed checks $($failed -join ', ')" }
} finally {
    Pop-Location
}

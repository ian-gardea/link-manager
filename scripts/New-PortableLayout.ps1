<#
.SYNOPSIS
Stage local Windows candidates from built launchers, a Maven package and pinned JRE ZIPs.
.DESCRIPTION
OutputDirectory must be new. Each architecture gets its own LinkManager folder.
This offline step neither creates release ZIPs nor authorizes redistribution.
#>
[CmdletBinding()]
param(
    [ValidateSet('x86','x64','Both')][string]$Architecture = 'Both',
    [string]$BuildDirectory = "$PSScriptRoot\..\target",
    [string]$RuntimeDirectory = "$PSScriptRoot\..\target\runtimes",
    [string]$Repository = "$HOME\.m2\repository",
    [string]$LauncherDirectory = "$PSScriptRoot\..\target\launchers",
    [string]$OutputDirectory = "$PSScriptRoot\..\target\portable"
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$repo = Split-Path -Parent $PSScriptRoot
$assets = "$repo\packaging\windows"
$app = & "$PSScriptRoot\Get-ReleaseMetadata.ps1"
$pom = [xml][IO.File]::ReadAllText("$repo\pom.xml")
$pins = Get-Content -Raw -LiteralPath "$assets\runtimes.json" | ConvertFrom-Json
$output = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputDirectory)
if (Test-Path -LiteralPath $output) { throw "Choose a new output directory. Already exists: $output" }

function Assert-PortableHash($file, $expected) {
    if ((Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -ne $expected) {
        throw "SHA-256 mismatch for $file"
    }
}

function Assert-RuntimeMachine($file, $arch) {
    $reader = [IO.BinaryReader]::new([IO.File]::OpenRead($file))
    try {
        $reader.BaseStream.Position = 60
        $reader.BaseStream.Position = $reader.ReadUInt32()
        $machine = if ($arch -eq 'x86') { 0x014c } else { 0x8664 }
        if ($reader.ReadUInt32() -ne 0x4550 -or $reader.ReadUInt16() -ne $machine) {
            throw "Expected a Windows $arch binary at $file"
        }
    } finally { $reader.Dispose() }
}

$jar = (Get-Item -LiteralPath (Join-Path $BuildDirectory $app.Jar)).FullName
$archive = [IO.Compression.ZipFile]::OpenRead($jar)
try {
    foreach ($entry in 'linkmanager/LinkManagerApp.class','instructions.html','LICENSE','link-manager.ini','application.properties') {
        if (!$archive.GetEntry($entry)) { throw "Missing $entry in $jar" }
    }
    $reader = [IO.StreamReader]::new($archive.GetEntry('application.properties').Open())
    try {
        if (($reader.ReadToEnd() -split '\r?\n') -cnotcontains "version=$($app.Version)") {
            throw "Incorrect application version in $jar"
        }
    } finally { $reader.Dispose() }
} finally { $archive.Dispose() }

$hashes = @{}
foreach ($line in Get-Content -LiteralPath "$assets\libraries.sha256") {
    $hash, $name = $line.Split(' ')
    $hashes[$name] = $hash
}
$libraries = foreach ($dep in $pom.project.dependencies.dependency) {
    $name = "$($dep.artifactId)-$($dep.version).jar"
    $file = Join-Path $Repository "$($dep.groupId.Replace('.','\'))\$($dep.artifactId)\$($dep.version)\$name"
    Assert-PortableHash $file $hashes[$name]
    $file
}
if (@($libraries).Count -ne $hashes.Count) { throw 'Review production dependencies and license inventory.' }

# Assemble outside the destination. A failed build must never leave a publishable partial layout.
$pending = (New-Item -ItemType Directory -Path "$output.pending-$([guid]::NewGuid())").FullName
$targets = if ($Architecture -eq 'Both') { 'x86','x64' } else { $Architecture.ToLowerInvariant() }
foreach ($arch in $targets) {
    $pin = $pins.$arch
    $zip = (Get-Item -LiteralPath (Join-Path $RuntimeDirectory (Split-Path $pin.url -Leaf))).FullName
    Assert-PortableHash $zip $pin.sha256
    $exe = Get-Item -LiteralPath "$LauncherDirectory\$arch\$($app.Executable)"
    if ($exe.VersionInfo.ProductVersion -cne $app.Version) { throw "Stale launcher $exe" }
    $root = "$pending\$arch\LinkManager"
    [void](New-Item -ItemType Directory -Path "$root\app\lib")
    Copy-Item -LiteralPath $exe.FullName -Destination $root
    Copy-Item -LiteralPath $jar -Destination "$root\app\link-manager.jar"
    Copy-Item -LiteralPath $libraries -Destination "$root\app\lib"
    Copy-Item -LiteralPath "$repo\src\main\resources\link-manager.ini" -Destination $root
    Copy-Item -LiteralPath "$repo\LICENSE" -Destination "$root\LICENSE.txt"
    Copy-Item -LiteralPath "$assets\README.txt" -Destination $root
    # The change history uses Markdown that also reads cleanly as plain text.
    Copy-Item -LiteralPath "$repo\CHANGELOG.md" -Destination "$root\CHANGELOG.txt"
    Copy-Item -LiteralPath "$assets\THIRD-PARTY-NOTICES.txt" -Destination $root
    [void](New-Item -ItemType Directory -Path "$root\licenses")
    foreach ($notice in 'Apache-2.0','JNA','Launch4j-head','libffi','MinGW','Zentus') {
        Copy-Item -LiteralPath "$assets\licenses\$notice.txt" -Destination "$root\licenses"
    }
    [IO.Compression.ZipFile]::ExtractToDirectory($zip, $root)
    [IO.Directory]::Move("$root\$([IO.Path]::GetFileNameWithoutExtension($zip))", "$root\runtime")
    foreach ($binary in 'java.exe','javaw.exe') {
        Assert-RuntimeMachine "$root\runtime\bin\$binary" $arch
    }
    $vm = if ($arch -eq 'x86') { 'client' } else { 'server' }
    Assert-RuntimeMachine "$root\runtime\bin\$vm\jvm.dll" $arch
    foreach ($notice in 'LICENSE','ASSEMBLY_EXCEPTION','THIRD_PARTY_README','DISCLAIMER','readme.txt') {
        if (!(Test-Path -LiteralPath "$root\runtime\$notice" -PathType Leaf)) { throw "Missing runtime $notice" }
    }
}
[IO.Directory]::Move($pending, $output)
foreach ($arch in $targets) { Get-Item -LiteralPath "$output\$arch\LinkManager" }

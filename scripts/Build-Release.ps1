<#
.SYNOPSIS
Build and verify local portable Windows candidates. Never tag or publish.
.DESCRIPTION
Requires an interactive Windows desktop, JAVA_HOME pointing to JDK 8 and
the Maven Wrapper. Offline runs need the wrapper, Maven dependencies,
Launch4j tools and pinned runtime ZIPs already cached.
#>
[CmdletBinding()]
param(
    [ValidateSet('x86','x64','Both')][string]$Architecture = 'Both',
    [switch]$Offline,
    [string]$RuntimeDirectory = "$PSScriptRoot\..\target\runtimes",
    [string]$Repository = "$HOME\.m2\repository",
    [string]$OutputDirectory
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$repo = Split-Path -Parent $PSScriptRoot
$app = & "$PSScriptRoot\Get-ReleaseMetadata.ps1"
$targets = if ($Architecture -eq 'Both') { 'x86','x64' } else { $Architecture.ToLowerInvariant() }
$id = [guid]::NewGuid().ToString('N').Substring(0, 10)
if (!$OutputDirectory) { $OutputDirectory = "$repo\target\releases\$($app.Version)-$id" }
$output = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputDirectory)
$Repository = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Repository)
if (Test-Path -LiteralPath $output) { throw "Refusing to overwrite $output" }
if (!$env:JAVA_HOME -or !(Test-Path -LiteralPath "$env:JAVA_HOME\bin\javac.exe")) {
    throw 'Set JAVA_HOME to a Java 8 JDK.'
}
if (!(Select-String -LiteralPath "$env:JAVA_HOME\release" -Pattern '^JAVA_VERSION="1\.8\.' -Quiet)) {
    throw 'This release build requires JDK 8.'
}

function New-VerifiedArchive([string]$root, [string]$file) {
    # Preserve one top-level LinkManager directory and use ZIP-standard separators.
    $expected = @{}
    foreach ($item in Get-ChildItem -LiteralPath $root -Recurse -File -Force) {
        $name = $item.FullName.Substring($root.Length + 1).Replace('\','/')
        $expected[$name] = (Get-FileHash -LiteralPath $item.FullName).Hash
    }
    if (!$expected.ContainsKey("LinkManager/$($app.Executable)")) { throw 'Missing launcher' }
    [IO.Compression.ZipFile]::CreateFromDirectory($root, $file)
    $zip = [IO.Compression.ZipFile]::OpenRead($file)
    try {
        foreach ($entry in $zip.Entries) {
            if (!$entry.Name) { continue }
            $name = $entry.FullName
            if (!$expected.ContainsKey($name)) { throw "Unexpected or duplicate ZIP entry $name" }
            $stream = $entry.Open()
            try {
                if ((Get-FileHash -InputStream $stream).Hash -ne $expected[$name]) {
                    throw "ZIP content mismatch for $name"
                }
            } finally { $stream.Dispose() }
            $expected.Remove($name)
        }
        if ($expected.Count) { throw "Missing ZIP entries: $($expected.Keys -join ', ')" }
    } finally { $zip.Dispose() }
}

$pins = Get-Content -LiteralPath "$repo\packaging\windows\runtimes.json" -Raw | ConvertFrom-Json
foreach ($arch in $targets) {
    $pin = $pins.$arch
    $file = Join-Path $RuntimeDirectory (Split-Path $pin.url -Leaf)
    if (!(Test-Path -LiteralPath $file)) {
        if ($Offline) { throw "Missing cached runtime $file" }
        [void](New-Item -ItemType Directory -Force -Path $RuntimeDirectory)
        $partial = "$file.$id.partial"
        Invoke-WebRequest -UseBasicParsing -Uri $pin.url -OutFile $partial
        if ((Get-FileHash -LiteralPath $partial).Hash -ne $pin.sha256) { throw "Bad download $partial" }
        Move-Item -LiteralPath $partial -Destination $file
    }
    if ((Get-FileHash -LiteralPath $file).Hash -ne $pin.sha256) { throw "Bad runtime cache $file" }
}

$work = (New-Item -ItemType Directory -Path "$repo\target\rc-$id").FullName
Write-Output "Local build and test logs: $work"
& "$PSScriptRoot\Test-LinkManager.ps1" -PackageDirectory "$work\build" -Layout Both -Repository $Repository -Offline:$Offline
& "$PSScriptRoot\Build-Launcher.ps1" -Architecture $Architecture -LauncherDirectory "$work\exe" -Offline:$Offline
& "$PSScriptRoot\New-PortableLayout.ps1" -Architecture $Architecture -BuildDirectory "$work\build" `
    -LauncherDirectory "$work\exe" -RuntimeDirectory $RuntimeDirectory -Repository $Repository -OutputDirectory "$work\stage" | Out-Null

# Expose the complete set in one directory rename only after both verification passes.
$pending = (New-Item -ItemType Directory -Path "$output.pending-$id").FullName
$checksums = foreach ($arch in $targets) {
    $name = $app."Zip$arch"
    $file = Join-Path $pending $name
    New-VerifiedArchive "$work\stage\$arch" $file
    "$((Get-FileHash -LiteralPath $file).Hash.ToLowerInvariant())  $name"
}
Set-Content -LiteralPath "$pending\SHA256SUMS.txt" -Value $checksums -Encoding ascii
[IO.Directory]::Move($pending, $output)
Write-Output "Verified local candidates: $output"
Get-Content -LiteralPath "$output\SHA256SUMS.txt"

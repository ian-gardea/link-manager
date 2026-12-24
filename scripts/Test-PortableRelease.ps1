<# Verify trusted local release candidates against this checkout and the original runtime ZIPs.
   Run on an interactive Windows desktop with JAVA_HOME pointing to JDK 8. #>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$ReleaseDirectory,
    # Optional original target/rc-<id> directory for exact EXE and JAR comparisons.
    [string]$BuildWorkDirectory,
    [string]$RuntimeDirectory = "$PSScriptRoot\..\target\runtimes",
    [ValidateSet('Both','x86','x64')][string]$Architecture = 'Both'
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$repo = Split-Path -Parent $PSScriptRoot
$assets = "$repo\packaging\windows"
$app = & "$PSScriptRoot\Get-ReleaseMetadata.ps1"
$pins = Get-Content "$assets\runtimes.json" -Raw | ConvertFrom-Json
$sums = @{}
foreach ($line in Get-Content -LiteralPath "$ReleaseDirectory\SHA256SUMS.txt") {
    if ($line -notmatch '^([0-9a-f]{64})  (.+)$' -or $sums.ContainsKey($Matches[2])) {
        throw "Malformed or duplicate checksum entry: $line"
    }
    $sums[$Matches[2]] = $Matches[1]
}
$work = (New-Item -ItemType Directory "$repo\target\smoke-$([guid]::NewGuid().ToString('N').Substring(0,10))").FullName
Write-Output "Disposable test files: $work"

function Invoke-PortableCheck([string]$main, [string]$argument, [string]$classpath, [string]$label = $argument) {
    $log = "$work\$arch-$main-$label"
    $arguments = "-ea -Dlinkmanager.portable=true -cp `"$classpath`" $main $argument"
    $process = Start-Process -FilePath "$root\runtime\bin\java.exe" -ArgumentList $arguments `
        -WorkingDirectory $work -WindowStyle Hidden -PassThru -RedirectStandardOutput "$log.out" -RedirectStandardError "$log.err"
    try {
        if (!$process.WaitForExit(60000)) {
            $process.Kill()
            throw "Timeout in $main $argument. See $log.err"
        }
        $process.WaitForExit()
        if ($process.ExitCode) { throw "Failed $main $argument. See $log.err" }
        Write-Output "PASS $arch $main $label"
    } finally { $process.Dispose() }
}

$targets = if ($Architecture -eq 'Both') { 'x86','x64' } else { $Architecture.ToLowerInvariant() }
$commonJarHash = $null
foreach ($arch in $targets) {
    $name = $app."Zip$arch"
    $file = (Get-Item -LiteralPath "$ReleaseDirectory\$name").FullName
    $hash = (Get-FileHash -LiteralPath $file).Hash
    if ($sums[$name] -ne $hash) { throw "Checksum mismatch: $name" }
    $folder = "$work\Test $arch"
    [IO.Compression.ZipFile]::ExtractToDirectory($file, $folder)
    $root = "$folder\LinkManager"
    $exe = Get-Item -LiteralPath "$root\$($app.Executable)"
    if ($exe.VersionInfo.ProductVersion -cne $app.Version) { throw "Wrong version: $exe" }
    $jar = "$root\app\link-manager.jar"
    $jarHash = (Get-FileHash -LiteralPath $jar).Hash
    if ($commonJarHash -and $jarHash -ne $commonJarHash) { throw 'Application JARs differ between architectures' }
    $commonJarHash = $jarHash
    if ($BuildWorkDirectory) {
        $originalExe = "$BuildWorkDirectory\exe\$arch\$($app.Executable)"
        $originalJar = "$BuildWorkDirectory\build\$($app.Jar)"
        if ((Get-FileHash -LiteralPath $originalExe).Hash -ne (Get-FileHash -LiteralPath $exe.FullName).Hash) {
            throw "Launcher differs from original $arch build"
        }
        if ((Get-FileHash -LiteralPath $originalJar).Hash -ne $jarHash) {
            throw "JAR differs from original $arch build"
        }
        Write-Output "PASS $arch original launcher and JAR"
    }
    $expected = @{
        'link-manager.ini' = "$repo\src\main\resources\link-manager.ini"
        'README.txt' = "$assets\README.txt"
        'CHANGELOG.txt' = "$repo\CHANGELOG.md"
        'LICENSE.txt' = "$repo\LICENSE"
        'THIRD-PARTY-NOTICES.txt' = "$assets\THIRD-PARTY-NOTICES.txt"
    }
    foreach ($notice in Get-ChildItem "$assets\licenses" -File) {
        $expected["licenses\$($notice.Name)"] = $notice.FullName
    }
    foreach ($key in $expected.Keys) {
        if ((Get-FileHash -LiteralPath "$root\$key").Hash -ne (Get-FileHash -LiteralPath $expected[$key]).Hash) {
            throw "Incorrect packaged file $key"
        }
    }
    $libs = foreach ($line in Get-Content "$assets\libraries.sha256") {
        $digest, $lib = $line.Split(' ')
        $path = "$root\app\lib\$lib"
        if ((Get-FileHash -LiteralPath $path).Hash -ne $digest) { throw "Incorrect library $lib" }
        $path
    }
    $pin = $pins.$arch
    $vendor = Get-Item -LiteralPath (Join-Path $RuntimeDirectory (Split-Path $pin.url -Leaf))
    if ((Get-FileHash -LiteralPath $vendor.FullName).Hash -ne $pin.sha256) { throw "Bad runtime source $vendor" }
    $runtime = [IO.Compression.ZipFile]::OpenRead($vendor.FullName)
    $count = 0
    try {
        foreach ($entry in $runtime.Entries) {
            if (!$entry.Name) { continue }
            $path = Join-Path "$root\runtime" ($entry.FullName.Split('/',2)[1])
            $stream = $entry.Open()
            try {
                if ((Get-FileHash -InputStream $stream).Hash -ne (Get-FileHash -LiteralPath $path).Hash) {
                    throw "Runtime mismatch $path"
                }
            } finally { $stream.Dispose() }
            $count++
        }
    } finally { $runtime.Dispose() }
    if ((Get-ChildItem -LiteralPath $folder -Recurse -Force -File).Count -ne ($count + $expected.Count + $libs.Count + 2)) {
        throw "Unexpected package contents in $name"
    }
    Write-Output "PASS $name integrity including $count runtime files"
    $classes = (New-Item -ItemType Directory "$work\checks-$arch").FullName
    $cp = (@($jar) + $libs + $classes) -join ';'
    & "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 -cp $cp -d $classes "$PSScriptRoot\PortableSmoke.java" `
        "$repo\src\test\java\linkmanager\ui\swing\HelpCheck.java" "$repo\src\test\java\linkmanager\ui\swing\SettingsCheck.java"
    if ($LASTEXITCODE) { throw 'Smoke driver compilation failed' }
    foreach ($lib in $libs) {
        $remaining = $libs | Where-Object { $_ -ne $lib }
        Invoke-PortableCheck PortableSmoke missing "$jar;$remaining;$classes" "missing-$(Split-Path $lib -Leaf)"
        if (Test-Path "$root\session.xml","$root\link-manager-transactions.db" | Where-Object { $_ }) {
            throw 'Incomplete classpath created session data'
        }
    }
    Invoke-PortableCheck PortableSmoke create $cp
    if (!(Select-String -LiteralPath "$root\session.xml" -SimpleMatch 'Portable smoke' -Quiet)) { throw 'Save failed' }
    Invoke-PortableCheck PortableSmoke reopen $cp
    Invoke-PortableCheck linkmanager.ui.swing.HelpCheck $app.Version $cp
    Invoke-PortableCheck linkmanager.ui.swing.SettingsCheck '' $cp
}

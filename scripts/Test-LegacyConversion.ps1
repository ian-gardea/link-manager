<# Run only with trusted local ZIPs and the original 1.0 source tree.
   The temporary lab contains private session copies. Never publish the directory. #>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$ReleaseDirectory,
    [string]$Fixtures = "$PSScriptRoot\..\shared_files\ChatGPT",
    [switch]$WorkingSource
)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$old = (Resolve-Path -LiteralPath "$Fixtures\Link Manager 1.0 Source\src").Path
$lab = (New-Item -ItemType Directory (Join-Path ([IO.Path]::GetTempPath()) "LM14F-$([guid]::NewGuid().ToString('N').Substring(0,8))")).FullName
Write-Output "Private lab: $lab"
$classes = (New-Item -ItemType Directory "$lab\writer").FullName
$javac = "$env:JAVA_HOME\bin\javac.exe"
& $javac -encoding UTF-8 -d $classes (Get-ChildItem $old -Filter *.java -Recurse).FullName "$PSScriptRoot\LegacyFixtures.java"
if ($LASTEXITCODE) { throw 'Legacy source compilation failed' }
& "$env:JAVA_HOME\bin\java.exe" -cp "$classes;$old" LegacyFixtures "$lab\inputs"
if ($LASTEXITCODE) { throw 'Original writer failed' }
if ((Get-FileHash "$lab\inputs\blank.xml").Hash -ne (Get-FileHash "$Fixtures\session-blank.xml").Hash) {
    throw 'Generated blank differs from the supplied blank'
}
Copy-Item -LiteralPath "$Fixtures\session-complex.xml" -Destination "$lab\inputs\complex.xml"
$extra = @()
if ($WorkingSource) {
    Write-Output 'Testing working source ahead of package classes. Do not score as package acceptance.'
    $extra = (Get-ChildItem "$repo\src\main\java" -Filter *.java -Recurse).FullName
}
$failed = 0
foreach ($arch in 'x86','x64') {
    $files = @(Get-ChildItem -LiteralPath $ReleaseDirectory -Filter "LinkManager-*-windows-$arch.zip")
    if ($files.Count -ne 1) { throw "Expected one $arch ZIP" }
    $zip = $files[0]
    $hash = (Get-FileHash -LiteralPath $zip.FullName).Hash
    if ((Get-Content -LiteralPath "$ReleaseDirectory\SHA256SUMS.txt") -notcontains "$hash  $($zip.Name)") {
        throw "Checksum mismatch for $arch"
    }
    Write-Output "$arch $hash"
    [IO.Compression.ZipFile]::ExtractToDirectory($zip.FullName, "$lab\$arch")
    $root = "$lab\$arch\LinkManager"
    $classes = (New-Item -ItemType Directory "$lab\$arch\test").FullName
    $cp = "$classes;$root\app\link-manager.jar;$root\app\lib\*"
    & $javac -encoding UTF-8 -cp $cp -d $classes "$PSScriptRoot\LegacyAcceptance.java" @extra
    if ($LASTEXITCODE) { throw "Driver compilation failed for $arch" }
    $arguments = "-ea -cp `"$cp`" linkmanager.platform.windows.LegacyAcceptance `"$lab\inputs`" `"$lab\$arch\trials`""
    $p = Start-Process -FilePath "$root\runtime\bin\java.exe" -WorkingDirectory $lab -ArgumentList $arguments -PassThru -WindowStyle Hidden -RedirectStandardOutput "$lab\$arch.out" -RedirectStandardError "$lab\$arch.err"
    try {
        if (!$p.WaitForExit(120000)) { $p.Kill(); throw "Timeout for $arch" }
        $p.WaitForExit()
        if ($p.ExitCode) { $failed++; Write-Warning "Failed $arch. See $lab\$arch.err" }
    } finally { $p.Dispose() }
}
if ($failed) { throw "$failed architecture runs failed" }
& "$PSScriptRoot\Compare-LegacyConversion.ps1" -Lab $lab

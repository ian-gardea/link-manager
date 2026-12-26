<# Run storage integration checks against working source and trusted packaged JVMs.
   Use a dedicated writable parent. All test data goes in a new GUID directory.
   Keep the drive connected. Only disposable Java child processes are interrupted. #>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$ReleaseDirectory,
    [string]$Parent = [IO.Path]::GetTempPath(),
    [ValidateSet('x86','x64','Both')][string]$Architecture = 'Both',
    [ValidateSet('Ownership','Transaction','Recovery','Startup','Lifecycle','PowerLoss')]
    [string[]]$Checks = @('Ownership','Transaction','Recovery','Startup','Lifecycle')
)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$id = [guid]::NewGuid().ToString('N')
$work = (New-Item -ItemType Directory "$repo\target\storage-$id").FullName
$parentPath = (Get-Item -LiteralPath $Parent).FullName
$lab = (New-Item -ItemType Directory (Join-Path $parentPath "LM14G-$id")).FullName
$fs = [IO.DriveInfo]::new([IO.Path]::GetPathRoot($lab)).DriveFormat
Write-Output "Evidence $work"
Write-Output "Fixtures $lab ($fs)"
if ($fs -notin 'NTFS','exFAT') { throw "Unsupported test filesystem $fs" }
$arches = if ($Architecture -eq 'Both') { 'x86','x64' } else { $Architecture }
$failed = 0
foreach ($arch in $arches) {
    $files = @(Get-ChildItem -LiteralPath $ReleaseDirectory -Filter "LinkManager-*-windows-$arch.zip")
    if ($files.Count -ne 1) { throw "Expected one $arch ZIP" }
    $zip = $files[0]
    $hash = (Get-FileHash -LiteralPath $zip.FullName).Hash
    if ((Get-Content -LiteralPath "$ReleaseDirectory\SHA256SUMS.txt") -notcontains "$hash  $($zip.Name)") {
        throw "Checksum mismatch for $arch"
    }
    $dir = "$work\$arch"
    [IO.Compression.ZipFile]::ExtractToDirectory($zip.FullName, $dir)
    $root = "$dir\LinkManager"
    $classes = (New-Item -ItemType Directory "$dir\classes").FullName
    $cp = "$classes;$root\app\link-manager.jar;$root\app\lib\*"
    & "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 -cp $cp -d $classes (Get-ChildItem "$repo\src" -Recurse -Filter *.java).FullName
    if ($LASTEXITCODE) { throw "Compilation failed for $arch" }
    foreach ($case in $Checks) {
        $temp = (New-Item -ItemType Directory "$lab\$arch-$case").FullName
        $test = if ($case -eq 'PowerLoss') { 'TransactionCheck --power-loss' } else { "$($case)Check" }
        $arguments = "-ea `"-Djava.io.tmpdir=$temp`" -cp `"$cp`" linkmanager.storage.session.$test"
        if ($fs -eq 'NTFS' -and $case -in 'Startup','Lifecycle') { $arguments += ' --aliases' }
        $p = Start-Process -FilePath "$root\runtime\bin\java.exe" -ArgumentList $arguments -WorkingDirectory $dir -PassThru -WindowStyle Hidden -RedirectStandardOutput "$dir\$case.out" -RedirectStandardError "$dir\$case.err"
        try {
            if (!$p.WaitForExit(360000)) { $p.Kill(); throw "Timeout $arch $case" }
            $p.WaitForExit()
            $status = if ($p.ExitCode) { $failed++; 'FAIL' } else { 'PASS' }
            Write-Output "$status $fs $arch $case"
            [pscustomobject]@{ Architecture=$arch; SHA256=$hash; Filesystem=$fs; Lab=$lab; Check=$case; Result=$status; ExitCode=$p.ExitCode } |
                Export-Csv -LiteralPath "$work\results.csv" -Append
        } finally { $p.Dispose() }
    }
}
if ($failed) { throw "$failed failures. Inspect $work" }

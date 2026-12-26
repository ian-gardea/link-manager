<#
.SYNOPSIS
Check runtime discovery from trusted local release ZIPs on Windows with PowerShell 7.
.DESCRIPTION
Run independently of the GUI. A successful java.exe exit can hide fallback to
installed Java. Keep the extracted files and results for launcher investigation.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$ReleaseDirectory,
    [ValidateSet('Both','x86','x64')][string]$Architecture = 'Both'
)
$ErrorActionPreference = 'Stop'
$app = & "$PSScriptRoot\Get-ReleaseMetadata.ps1"
$pins = Get-Content -Raw "$PSScriptRoot\..\packaging\windows\runtimes.json" | ConvertFrom-Json
if ($pins.java -notmatch '^8u(\d+)-b(\d+)$') { throw "Review Java version format: $($pins.java)" }
$version = "1.8.0_$($Matches[1])-b$($Matches[2])"
$work = (New-Item -ItemType Directory "$PSScriptRoot\..\target\paths-$([guid]::NewGuid().ToString('N').Substring(0,10))").FullName
Write-Output "Evidence: $work"
$targets = if ($Architecture -eq 'Both') { 'x86','x64' } else { $Architecture }
$failed = 0
foreach ($arch in $targets) {
    $bits = if ($arch -eq 'x86') { 32 } else { 64 }
    $name = $app."Zip$arch"
    $zip = Get-Item -LiteralPath "$ReleaseDirectory\$name"
    $hash = (Get-FileHash -LiteralPath $zip.FullName).Hash
    if ((Get-Content -LiteralPath "$ReleaseDirectory\SHA256SUMS.txt") -notcontains "$hash  $name") {
        throw "Checksum mismatch for $name"
    }
    foreach ($trial in 'space test','café','東京') {
        $dir = "$work\$arch $trial"
        [IO.Compression.ZipFile]::ExtractToDirectory($zip.FullName, $dir)
        $runtime = "$dir\LinkManager\runtime"
        $info = [Diagnostics.ProcessStartInfo]::new()
        $info.FileName = "$runtime\bin\java.exe"
        $info.WorkingDirectory = $work
        $info.Arguments = '-Dfile.encoding=UTF-8 -Dsun.stderr.encoding=UTF-8 -XshowSettings:properties -version'
        $info.UseShellExecute = $false
        $info.CreateNoWindow = $true
        $info.RedirectStandardError = $true
        $info.StandardErrorEncoding = [Text.Encoding]::UTF8
        $process = [Diagnostics.Process]::Start($info)
        try {
            $output = $process.StandardError.ReadToEndAsync()
            if (!$process.WaitForExit(15000)) {
                $process.Kill()
                throw "Runtime probe timed out in $dir"
            }
            $code = $process.ExitCode
            $fields = @{}
            foreach ($line in $output.Result.Split("`n")) {
                if ($line -match '^\s*(java\.home|java\.runtime\.version|sun\.arch\.data\.model)\s*=\s*(.+?)\s*$') {
                    $fields[$Matches[1]] = $Matches[2]
                }
            }
        } finally { $process.Dispose() }
        $ok = $code -eq 0 -and $fields['java.home'] -eq $runtime -and
            $fields['java.runtime.version'] -eq $version -and $fields['sun.arch.data.model'] -eq "$bits"
        $status = if ($ok) { 'PASS' } else { $failed++; 'FAIL' }
        [pscustomobject]@{
            Zip = $name; SHA256 = $hash; Path = $trial; ExitCode = $code
            Home = $fields['java.home']; Java = $fields['java.runtime.version']
            Bits = $fields['sun.arch.data.model']; Result = $status
        } | Export-Csv -LiteralPath "$work\results.csv" -Append
        Write-Output "$status $arch $trial (exit $code) $($fields['java.home'])"
    }
}
if ($failed) { throw "$failed runtime path checks failed. See $work\results.csv" }

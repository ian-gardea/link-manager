<# Run functional checks against trusted candidate JARs and their own Windows JREs.
   Requires a Java 8 JDK for test compilation and an interactive Windows desktop. #>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$ReleaseDirectory,
    [ValidateSet('x86','x64','Both')][string]$Architecture = 'Both'
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$app = & "$PSScriptRoot\Get-ReleaseMetadata.ps1"
$work = (New-Item -ItemType Directory "$PSScriptRoot\..\target\func-$([guid]::NewGuid().ToString('N').Substring(0,10))").FullName
Write-Output "Results: $work"
$src = (Resolve-Path "$PSScriptRoot\..\src\test\java").Path
$sources = Get-ChildItem $src -Recurse -Filter '*.java'
# Leave the longer interruption and concurrent-process matrices for storage qualification.
$checks = $sources | Where-Object {
    $_.Name -like '*Check.java' -and $_.Name -notin 'TransactionCheck.java','RecoveryCheck.java','OwnershipCheck.java'
} | ForEach-Object { $_.FullName.Substring($src.Length+1).Replace('\','.').Replace('.java','') } | Sort-Object
$arches = if ($Architecture -eq 'Both') { 'x86','x64' } else { $Architecture }
$failures = 0
foreach ($arch in $arches) {
    $name = $app."Zip$arch"
    $zip = Get-Item -LiteralPath "$ReleaseDirectory\$name"
    $hash = (Get-FileHash -LiteralPath $zip.FullName).Hash
    if ((Get-Content -LiteralPath "$ReleaseDirectory\SHA256SUMS.txt") -notcontains "$hash  $name") {
        throw "Checksum mismatch for $name"
    }
    $dir = "$work\$arch"
    [IO.Compression.ZipFile]::ExtractToDirectory($zip.FullName, $dir)
    $root = "$dir\LinkManager"
    $java = "$root\runtime\bin\java.exe"
    $classes = (New-Item -ItemType Directory "$dir\checks").FullName
    $cp = (@("$root\app\link-manager.jar") + (Get-ChildItem "$root\app\lib\*.jar").FullName + $classes) -join ';'
    & "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 -cp $cp -d $classes $sources.FullName "$PSScriptRoot\PortableSmoke.java"
    if ($LASTEXITCODE) { throw "Test compilation failed for $arch" }
    foreach ($check in (@('create','reopen','history','moved') + @($checks))) {
        if ($check -eq 'moved') {
            $destination = "$dir\Relocated LinkManager"
            [IO.Directory]::Move($root, $destination)
            $cp = $cp.Replace($root, $destination)
            $java = "$destination\runtime\bin\java.exe"
        }
        $arguments = "-ea -cp `"$cp`" $check"
        if ($check -in 'create','reopen','history','moved') {
            $arguments = "-ea -Dlinkmanager.portable=true -cp `"$cp`" PortableSmoke $check"
        } elseif ($check -match '\.(Startup|Lifecycle)Check$') {
            $arguments += ' --aliases'
        } elseif ($check -like '*.HelpCheck') {
            $arguments += " $($app.Version)"
        }
        $process = Start-Process -FilePath $java -WorkingDirectory $dir -ArgumentList $arguments -WindowStyle Hidden -PassThru -RedirectStandardOutput "$dir\$check.out" -RedirectStandardError "$dir\$check.err"
        try {
            if (!$process.WaitForExit(240000)) {
                $process.Kill()
                throw "Timeout in $arch $check"
            }
            $process.WaitForExit()
            $status = if ($process.ExitCode -eq 0) { 'PASS' } else { $failures++; 'FAIL' }
            Write-Output "$status $arch $check"
            [pscustomobject]@{ Architecture=$arch; SHA256=$hash; Check=$check; Result=$status; ExitCode=$process.ExitCode } |
                Export-Csv -LiteralPath "$work\results.csv" -Append
        } finally { $process.Dispose() }
    }
}
if ($failures) { throw "$failures failures. Inspect $work" }

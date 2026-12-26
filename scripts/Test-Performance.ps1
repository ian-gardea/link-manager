param([Parameter(Mandatory)][string]$ReleaseDirectory)
$ErrorActionPreference='Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$repo=Split-Path -Parent $PSScriptRoot
$work=(New-Item -ItemType Directory "$repo\target\perf-$([guid]::NewGuid().ToString('N').Substring(0,10))").FullName
Write-Output $work
$failed=0
foreach($arch in 'x86','x64'){
    $zip=@(Get-ChildItem -LiteralPath $ReleaseDirectory -Filter "LinkManager-*-windows-$arch.zip")
    if($zip.Count -ne 1){throw "Expected one ZIP for $arch"}
    $hash=(Get-FileHash -LiteralPath $zip[0].FullName).Hash
    if((Get-Content "$ReleaseDirectory\SHA256SUMS.txt") -notcontains "$hash  $($zip[0].Name)"){throw 'Invalid ZIP'}
    $dir="$work\$arch"
    [IO.Compression.ZipFile]::ExtractToDirectory($zip[0].FullName,$dir)
    $root="$dir\LinkManager"
    $classes=(New-Item -ItemType Directory "$dir\classes").FullName
    $cp="$root\app\link-manager.jar;$root\app\lib\*;$classes"
    & "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 -cp $cp -d $classes (Get-ChildItem "$repo\src\test" -Recurse -Filter *.java).FullName "$PSScriptRoot\PerformanceTrial.java"
    if($LASTEXITCODE){throw 'Compilation failed'}
    $cases=@('seed')+@('cold')*5+@('5000')*5+@('10000','25000','29800','50000')
    $n=0
    foreach($case in $cases){
        $n++
        $log="$dir\$n-$case"
        $arguments="-ea -Dlinkmanager.portable=true -cp ""$cp"" linkmanager.ui.swing.PerformanceTrial $case"
        $p=Start-Process "$root\runtime\bin\java.exe" -WorkingDirectory $root -ArgumentList $arguments -WindowStyle Hidden -PassThru -RedirectStandardOutput "$log.out" -RedirectStandardError "$log.err"
        try {
            $start=([DateTimeOffset]$p.StartTime).ToUnixTimeMilliseconds()
            $peak=0
            while(!$p.WaitForExit(100)){
                $p.Refresh()
                if(!$p.HasExited){$peak=[Math]::Max([long]$peak,$p.PeakWorkingSet64)}
                if([DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()-$start -gt 120000){$p.Kill();break}
            }
            $p.WaitForExit()
            $result=Get-Content "$log.out" -Raw
            if($case -eq 'seed'){$result="sha256=$((Get-FileHash -LiteralPath "$root\session.xml").Hash)"}
            if($case -eq 'cold' -and $result -match 'READY (\d+)'){$result="cold=$([long]$Matches[1]-$start)"}
            $limits=@{}
            if($case -eq 'cold'){$limits=@{cold=5000}}
            if($case -eq '5000'){$limits=@{switch=500;pending=500;sort=500;progress=1000;save=2000;capture=10000}}
            foreach($metric in $limits.Keys){
                if($result -notmatch "\b$metric=([0-9.]+)" -or [double]$Matches[1] -gt $limits[$metric]){
                    $result+=" FAIL-$metric"
                    $failed++
                }
            }
            if($p.ExitCode -ne 0){$failed++}
            "$arch $n $case exit=$($p.ExitCode) peakMiB=$([math]::Ceiling($peak/1MB)) $result" | Tee-Object -FilePath "$work\results.txt" -Append
        } finally {$p.Dispose()}
    }
}
if($failed){throw "$failed process or metric failures"}

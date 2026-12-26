# Phase 14J. Run from an ordinary desktop PowerShell session with a Java 8 JDK.
param([string]$ReleaseDirectory='target/releases/2.0.0-rc.1-042f993ad1',
      [string]$Version='2.0.0-rc.1')
$ErrorActionPreference='Stop'
$repo=Split-Path $PSScriptRoot -Parent
$lab=(New-Item -ItemType Directory "$repo\target\j-$([guid]::NewGuid().ToString('N').Substring(0,8))").FullName
$lab
if (!( 'TrialToken' -as [type])) {
Add-Type -TypeDefinition @'
using System;
using System.ComponentModel;
using System.Runtime.InteropServices;
using System.Security.Principal;
public static class TrialToken {
    [DllImport("advapi32.dll",SetLastError=true)]
    static extern bool OpenProcessToken(IntPtr process,int access,out IntPtr token);
    [DllImport("advapi32.dll",SetLastError=true)]
    static extern bool GetTokenInformation(IntPtr token,int kind,out int value,int length,out int needed);
    [DllImport("kernel32.dll")] static extern bool CloseHandle(IntPtr h);
    public static string Check(IntPtr process) {
        IntPtr token;
        // WindowsIdentity checks group membership using an impersonation copy.
        if(!OpenProcessToken(process,10,out token)) throw new Win32Exception();
        try {
            int elevated, type, needed;
            if(!GetTokenInformation(token,20,out elevated,4,out needed) ||
               !GetTokenInformation(token,18,out type,4,out needed)) throw new Win32Exception();
            using(var id=new WindowsIdentity(token))
            using(var current=WindowsIdentity.GetCurrent()) {
                bool admin=new WindowsPrincipal(id).IsInRole(WindowsBuiltInRole.Administrator);
                if(elevated!=0 || admin || !id.User.Equals(current.User))
                    throw new Exception("Expected same non-elevated desktop user without active admin role");
                return type==3 ? "filtered" : "default-"+type;
            }
        } finally { CloseHandle(token); }
    }
}
'@
}
function Get-TrialMachine([string]$Path) {
    $reader=[IO.BinaryReader]::new([IO.File]::OpenRead($Path))
    try {
        $reader.BaseStream.Position=60
        $reader.BaseStream.Position=$reader.ReadInt32()
        if($reader.ReadUInt32() -ne 17744){throw 'Invalid PE'}
        switch($reader.ReadUInt16()){332 {'x86'} 34404 {'x64'} default {throw 'Unexpected PE machine'}}
    } finally {$reader.Dispose()}
}
$hostToken=[TrialToken]::Check((Get-Process -Id $PID).Handle)
"Desktop token $hostToken"
$classes=(New-Item -ItemType Directory "$lab\classes").FullName
$jdk=$env:JAVA_HOME
$oldPath=$env:Path
$failed=0
try {
foreach($arch in 'x86','x64'){
    $name="LinkManager-$Version-windows-$arch.zip"
    $zip=Get-Item -LiteralPath "$ReleaseDirectory\$name"
    $hash=(Get-FileHash $zip.FullName).Hash
    if((Get-Content "$ReleaseDirectory\SHA256SUMS.txt") -notcontains "$hash  $name"){throw 'Checksum mismatch'}
    $dir="$lab\$arch test"
    [IO.Compression.ZipFile]::ExtractToDirectory($zip.FullName,$dir)
    $root="$dir\LinkManager"
    $cp="$root\app\link-manager.jar;$root\app\lib\*;$classes"
    & "$jdk\bin\javac.exe" -encoding UTF-8 -cp $cp -d $classes "$PSScriptRoot\PortableSmoke.java" "$PSScriptRoot\OfflineHelp.java" "$repo\src\test\java\linkmanager\ui\swing\HelpCheck.java"
    if($LASTEXITCODE){throw 'Test compilation failed'}
    $env:JAVA_HOME=$null
    $env:Path="$env:SystemRoot\System32;$env:SystemRoot"
    $ini="$root\link-manager.ini"
    [IO.File]::WriteAllText($ini,[IO.File]::ReadAllText($ini).Replace('level=ERROR','level=DEBUG'))
    foreach($case in 'offline','cancel','create','native','reopen','history','moved','relocated',
                       'custom','customNative','unavailable','missing'){
        $log="$lab\$arch-$case"
        if($case -eq 'moved'){
            $previous=$root
            $root="$dir\Moved café"
            [IO.Directory]::Move($previous,$root)
            $cp=$cp.Replace($previous,$root)
        }
        if($case -eq 'custom'){
            $ini="$root\link-manager.ini"
            $custom="$dir\custom trial.xml"
            [IO.File]::WriteAllText($custom,'<session version="2"><tab name="Custom trial" sort="CUSTOM"/></session>')
            [IO.File]::WriteAllText($ini,[IO.File]::ReadAllText($ini).Replace('startup=default',"startup=$custom"))
            $configured=(Get-FileHash $ini).Hash
        }
        if($case -eq 'unavailable'){Rename-Item -LiteralPath $custom -NewName 'held.xml'}
        if($case -eq 'missing'){Rename-Item -LiteralPath "$root\app\lib\jna-5.18.1.jar" -NewName 'jna.absent'}
        $native=$case -in 'native','relocated','customNative'
        $p=$null
        $j=$null
        try {
            if(!$native){
                $main=if($case -eq 'offline'){"OfflineHelp $Version"}else{"PortableSmoke $case"}
                $p=Start-Process "$root\runtime\bin\java.exe" -ArgumentList "-ea -Dlinkmanager.portable=true -cp ""$cp"" $main" -WorkingDirectory $lab -PassThru -WindowStyle Hidden -RedirectStandardOutput "$log.out" -RedirectStandardError "$log.err"
                if(!$p.WaitForExit(45000)){throw 'Timeout'}
                $p.WaitForExit()
                if($p.ExitCode){throw "Exit $($p.ExitCode)"}
                if($case -eq 'cancel' -and (Test-Path "$root\session.xml")){throw 'Session created after cancel'}
                $detail=(Get-Content "$log.out" -Raw).Trim()
            }else{
                $xml=if($case -eq 'customNative'){$custom}else{"$root\session.xml"}
                $before=(Get-FileHash $xml).Hash
                $exe="$root\LinkManager.exe"
                $p=Start-Process $exe -WorkingDirectory $lab -PassThru -WindowStyle Normal
                $wrapperToken=[TrialToken]::Check($p.Handle)
                for($i=0;$i -lt 100;$i++){
                    Start-Sleep -Milliseconds 150
                    $j=Get-Process javaw -ErrorAction SilentlyContinue | Where-Object Path -eq "$root\runtime\bin\javaw.exe" | Select-Object -First 1
                    if($j -and $j.MainWindowTitle -eq 'Link Manager'){break}
                }
                if(!$j -or $j.MainWindowTitle -ne 'Link Manager'){throw 'Missing bundled application window'}
                $token=[TrialToken]::Check($j.Handle)
                $vm=($j.Modules | Where-Object ModuleName -eq 'jvm.dll').FileName
                $kind=if($arch -eq 'x86'){'client'}else{'server'}
                if($vm -ne "$root\runtime\bin\$kind\jvm.dll" -or (Get-TrialMachine $vm) -ne $arch -or (Get-TrialMachine $j.Path) -ne $arch){throw 'Unexpected runtime'}
                $detail="wrapper=$(Get-TrialMachine $exe) wrapperToken=$wrapperToken token=$token elevated=false admin=false javaw=$arch vm=$vm"
                if(!$j.CloseMainWindow() -or !$j.WaitForExit(15000)){throw 'Failed normal shutdown'}
                if(!$p.WaitForExit(5000) -or $p.ExitCode){throw 'Wrapper exit'}
                if((Get-FileHash $xml).Hash -ne $before){throw 'Session changed'}
                if(!(Test-Path "$root\link-manager-transactions.db") -or !(Test-Path "$root\logs\*")){throw 'Missing local data'}
            }
            if($case -in 'custom','customNative','unavailable'){
                if((Get-FileHash $ini).Hash -ne $configured){throw 'Custom settings changed'}
                if($case -eq 'unavailable' -and (Test-Path $custom)){throw 'Missing file recreated'}
            }
            $status='PASS'
        }catch{
            $status='FAIL'
            $detail=$_.Exception.Message
            $failed++
        }finally{
            foreach($proc in $j,$p){
                if($proc){if(!$proc.HasExited){$proc.Kill();$proc.WaitForExit()};$proc.Dispose()}
            }
        }
        "$arch $case $status $detail"
        [pscustomobject]@{Arch=$arch;Hash=$hash;Case=$case;Result=$status;Detail=$detail} | Export-Csv "$lab\results.csv" -Append
    }
}
} finally {$env:JAVA_HOME=$jdk;$env:Path=$oldPath}
if($failed){throw "$failed failed trials. See $lab"}

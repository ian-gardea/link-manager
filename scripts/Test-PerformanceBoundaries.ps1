# Supply the trusted output directory printed by Test-Performance.ps1.
param([Parameter(Mandatory)][string]$Work)
$ErrorActionPreference='Stop'
foreach($arch in 'x86','x64'){
    $dir=(Resolve-Path -LiteralPath "$Work\$arch").Path
    $root="$dir\LinkManager"
    $cp="$root\app\link-manager.jar;$root\app\lib\*;$dir\classes"
    & "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 -cp $cp -d "$dir\classes" "$PSScriptRoot\BoundaryTrial.java"
    if($LASTEXITCODE){throw "$arch compilation failed"}
    & "$root\runtime\bin\java.exe" -ea -cp $cp BoundaryTrial | Tee-Object "$dir\boundary.out"
    if($LASTEXITCODE){throw "$arch boundary trial failed"}
}

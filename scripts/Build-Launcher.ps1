<# Build only the Windows GUI launchers. Phase 13F supplies app/ and runtime/. #>
[CmdletBinding()]
param(
    [ValidateSet('x86','x64','Both')][string]$Architecture = 'Both',
    [switch]$Offline,
    [string]$LauncherDirectory = "$PSScriptRoot\..\target\launchers"
)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$assets = "$repo\packaging\windows"
$app = & "$PSScriptRoot\Get-ReleaseMetadata.ps1"
$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
$cache = (New-Item -ItemType Directory -Force "$repo\target\launch4j").FullName
$work = (New-Item -ItemType Directory "$cache\build-$([guid]::NewGuid())").FullName
$tools = "$work\launch4j-3.50-workdir-win32"
Add-Type -AssemblyName System.IO.Compression.FileSystem
foreach ($line in Get-Content "$assets\launch4j.sha256") {
    $hash, $path = $line.Split(' ')
    $file = Join-Path $cache (Split-Path $path -Leaf)
    if (!(Test-Path -LiteralPath $file)) {
        if ($Offline) { throw "Missing cached tool $file" }
        Invoke-WebRequest -UseBasicParsing "https://repo.maven.apache.org/maven2/$path" -OutFile $file
    }
    if ((Get-FileHash -LiteralPath $file).Hash -ne $hash) { throw "Checksum mismatch for $file" }
    if ($path.EndsWith('-workdir-win32.jar')) {
        [IO.Compression.ZipFile]::ExtractToDirectory($file, $work)
    } else {
        Copy-Item -LiteralPath $file -Destination $work
    }
}
Copy-Item "$work\*.jar" -Destination $tools
Copy-Item "$assets\LinkManager.ico","$assets\launcher.manifest" -Destination $work
$pom = [xml][IO.File]::ReadAllText("$repo\pom.xml")
$targets = if ($Architecture -eq 'Both') { 'x86','x64' } else { $Architecture }
foreach ($arch in $targets) {
    $xml = [xml][IO.File]::ReadAllText("$assets\launcher.xml")
    $config = $xml.launch4jConfig
    $config.jre.requires64Bit = ($arch -eq 'x64').ToString().ToLowerInvariant()
    $config.outfile = $app.Executable
    $config.errTitle = $app.Name
    foreach ($dep in $pom.project.dependencies.dependency) {
        $entry = $xml.CreateElement('cp')
        $entry.InnerText = "app/lib/$($dep.artifactId)-$($dep.version).jar"
        [void]$config.classPath.AppendChild($entry)
    }
    $v = $config.versionInfo
    $v.fileVersion = $app.WindowsVersion
    $v.productVersion = $app.WindowsVersion
    $v.txtFileVersion = $app.Version
    $v.txtProductVersion = $app.Version
    $v.fileDescription = $app.Description
    $v.copyright = $app.Copyright
    $v.productName = $app.Name
    $v.companyName = $app.Author
    $v.internalName = [IO.Path]::GetFileNameWithoutExtension($app.Executable)
    $v.originalFilename = $app.Executable
    $xml.Save("$work\$arch.xml")
    & $java -cp "$tools\*" net.sf.launch4j.Main "$work\$arch.xml"
    if ($LASTEXITCODE) { throw "Launch4j failed for $arch" }
    $dest = New-Item -ItemType Directory -Force "$LauncherDirectory\$arch"
    Move-Item -LiteralPath "$work\$($app.Executable)" -Destination $dest.FullName -Force
}

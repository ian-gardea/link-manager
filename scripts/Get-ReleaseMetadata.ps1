<# Return packaging fields from the project POM. Reserve the highest Windows
   revision for the final release so it sorts after every candidate. #>
[CmdletBinding()]
param([string]$PomPath = "$PSScriptRoot\..\pom.xml")
$ErrorActionPreference = 'Stop'
$project = ([xml][IO.File]::ReadAllText((Resolve-Path -LiteralPath $PomPath).Path)).project
$version = [string]$project.version
if ($version -cnotmatch '^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:-rc\.([1-9]\d*))?$') {
    throw "Expected major.minor.patch or major.minor.patch-rc.N, found $version"
}
$parts = @($Matches[1], $Matches[2], $Matches[3])
foreach ($part in $parts) {
    if ([int]$part -gt 65535) { throw "Windows version field exceeds 65535 in $version" }
}
$revision = 65535
if ($Matches[4]) {
    $revision = [int]$Matches[4]
    if ($revision -ge 65535) { throw 'Release candidate number must be 1 through 65534.' }
}
$author = $project.properties.'app.author'
$base = $project.name.Replace(' ', '')
[pscustomobject]@{
    Name = $project.name
    Description = $project.description
    Author = $author
    Copyright = $project.properties.'app.copyright'.Replace('${app.author}', $author)
    Url = $project.url
    Version = $version
    WindowsVersion = ($parts + $revision) -join '.'
    Executable = "$base.exe"
    Jar = "$($project.artifactId)-$version.jar"
    ZipX86 = "$base-$version-windows-x86.zip"
    ZipX64 = "$base-$version-windows-x64.zip"
}

# Run from the repository root, then install target/link-manager-java8.vsix in VS Code.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$stage = New-Item -ItemType Directory -Force target/java8-vsix
New-Item -ItemType Directory -Force "$stage/extension" | Out-Null
Copy-Item "$PSScriptRoot/package.json","$PSScriptRoot/extension.js" "$stage/extension"
@"
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="json" ContentType="application/json"/>
  <Default Extension="js" ContentType="application/javascript"/>
  <Default Extension="vsixmanifest" ContentType="text/xml"/>
</Types>
"@ | Set-Content -LiteralPath "$stage/[Content_Types].xml"
@"
<PackageManifest Version="2.0.0" xmlns="http://schemas.microsoft.com/developer/vsx-schema/2011">
  <Metadata>
    <Identity Language="en-US" Id="link-manager-java8" Version="1.0.0" Publisher="linkmanager-local"/>
    <DisplayName>Link Manager Java 8 Classpath</DisplayName>
    <Description>Repair Maven compact profile selection for Link Manager.</Description>
    <Properties><Property Id="Microsoft.VisualStudio.Code.Engine" Value="^1.90.0"/></Properties>
  </Metadata>
  <Installation><InstallationTarget Id="Microsoft.VisualStudio.Code"/></Installation>
  <Dependencies/>
  <Assets><Asset Type="Microsoft.VisualStudio.Code.Manifest" Path="extension/package.json" Addressable="true"/></Assets>
</PackageManifest>
"@ | Set-Content "$stage/extension.vsixmanifest"
$output = Join-Path $PWD 'target/link-manager-java8.vsix'
if (Test-Path $output) { Remove-Item -LiteralPath $output }
[IO.Compression.ZipFile]::CreateFromDirectory($stage.FullName, $output)

<#
.SYNOPSIS
Compile the working tree and create an isolated manual test lab without starting Link Manager.
.DESCRIPTION
Requires a JDK and the dependency JARs in the local Maven cache. Use the returned
paths for the manual trials in docs/TEST_STRATEGY.md. Each run gets a fresh directory
so crash and recovery exercises cannot reuse a previous trial's ledger.
.PARAMETER Launch
Build the launch fixtures and probe instead of the editing and recovery fixtures.
#>
[CmdletBinding()]
param(
    [string]$Jdk = 'C:\Program Files\Java\jdk1.8.0_101',
    [string]$Parent = [IO.Path]::GetTempPath(),
    [switch]$Launch
)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$prefix = if ($Launch) { 'LM-Launch-' } else { 'LM-Editing-' }
$base = Join-Path (Resolve-Path -LiteralPath $Parent).Path ($prefix + [guid]::NewGuid())
$classes = Join-Path $base 'classes'
$program = Join-Path $base 'lab'
$java = Join-Path $Jdk 'bin\java.exe'
$javac = Join-Path $Jdk 'bin\javac.exe'
$jars = @(
    "$HOME\.m2\repository\net\java\dev\jna\jna\5.18.1\jna-5.18.1.jar"
    "$HOME\.m2\repository\org\xerial\sqlite-jdbc\3.49.1.0\sqlite-jdbc-3.49.1.0.jar"
    "$HOME\.m2\repository\org\slf4j\slf4j-api\1.7.36\slf4j-api-1.7.36.jar"
)
foreach ($file in (@($java,$javac) + $jars)) {
    if (!(Test-Path -LiteralPath $file -PathType Leaf)) { throw "Missing $file" }
}
New-Item -ItemType Directory -Path $base | Out-Null
$folders = if ($Launch) { 'classes','lab','lab\Work Area','scale' } else {
    'classes','lab','blank','recovery','scale','Inbox','Inbox\Nested','Empty','Large'
}
foreach ($folder in $folders) {
    New-Item -ItemType Directory -Path (Join-Path $base $folder) | Out-Null
}
$cp = (@($classes) + $jars) -join ';'
$sources = (Get-ChildItem -LiteralPath "$repo\src\main\java" -Recurse -Filter *.java).FullName
& $javac -encoding UTF-8 -cp $cp -d $classes $sources
if ($LASTEXITCODE -ne 0) { throw 'Compilation failed. Do not use this run.' }
Copy-Item -LiteralPath "$repo\src\main\resources\link-manager.ini" -Destination $classes
Copy-Item -LiteralPath "$repo\src\main\resources\icons" -Destination $classes -Recurse
Copy-Item -LiteralPath "$repo\src\main\resources\instructions.html","$repo\LICENSE" -Destination $classes
$utf8 = New-Object System.Text.UTF8Encoding($false)
$app = & "$PSScriptRoot\Get-ReleaseMetadata.ps1"
$metadata = @("name=$($app.Name)", "version=$($app.Version)", "author=$($app.Author)",
    "copyright=$($app.Copyright)", "url=$($app.Url)")
[IO.File]::WriteAllLines("$classes\application.properties", [string[]]$metadata, $utf8)
function Write-LabText([string]$relative, [string]$content) {
    [IO.File]::WriteAllText((Join-Path $base $relative), $content, $utf8)
}
if ($Launch) {
    & $javac -encoding UTF-8 -cp $cp -d $classes "$PSScriptRoot\LaunchProbe.java"
    if ($LASTEXITCODE -ne 0) { throw 'Launch probe compilation failed.' }
    $document = "Report $([char]0x2603).txt"
    Write-LabText "lab\$document" 'Phase 7 local file opened.'
    $shortcut = Join-Path $program 'Report.lnk'
    $writer = New-Object -ComObject WScript.Shell
    $link = $writer.CreateShortcut($shortcut)
    $link.TargetPath = Join-Path $program 'Work Area'
    $link.Save()
    if (!(Test-Path -LiteralPath $shortcut)) { throw 'Shortcut creation failed.' }
    $exe = [Security.SecurityElement]::Escape((Join-Path $Jdk 'bin\javaw.exe'))
    $probe = [Security.SecurityElement]::Escape($classes)
    $app = "<target><executable>$exe</executable><arg>-cp</arg><arg>$probe</arg><arg>LaunchProbe</arg><arg>show</arg><arg>two words</arg><arg/><arg>a&quot;b</arg><arg>trail\</arg><arg>caf&#233;</arg><arg>%WINDIR% &amp; more</arg><workingDirectory>Work Area</workingDirectory></target>"
    $small = @"
<session version="2" commitId="$([guid]::NewGuid())">
<tab id="t1" name="Launch" automaticName="false" sort="CUSTOM">
<section id="s1" name="Mixed" type="section">
<link id="a" name="Zulu missing" targetType="PATH"><target>absent.txt</target></link>
<link id="b" name="Bravo hold" targetType="CMD"><target>echo FIRST &amp; set LM_PHASE7=changed &amp; cd /d "%WINDIR%" &amp; pause</target></link>
<link id="c" name="Echo viewer" targetType="APP">$app</link>
<link id="d" name="Alpha page" targetType="WEB"><target>http://127.0.0.1:18747/phase7?token=hidden-test</target></link>
<link id="e" name="Delta failure" targetType="CMD"><target>echo SECOND &amp; exit 7</target></link>
<link id="f" name="Charlie folder" targetType="PATH"><target>Work Area</target></link>
</section>
<section id="s2" name="Finish" type="section">
<link id="g" name="Final check" targetType="CMD"><target>cd &amp; if defined LM_PHASE7 exit 9</target></link>
<link id="h" name="Pipe check" targetType="CMD"><target>echo THIRD | "%SystemRoot%\System32\find.exe" "THIRD"</target></link>
</section>
</tab>
<tab id="t2" name="Individual" automaticName="false" sort="CUSTOM">
<section id="s3" name="Shell" type="section">
<link id="i" name="Snow report" targetType="PATH"><target>$document</target></link>
<link id="j" name="Folder shortcut" targetType="PATH"><target>Report.lnk</target></link>
<link id="k" name="Windows folder" targetType="PATH"><target>%WINDIR%</target></link>
</section>
<section id="s4" name="Twins" type="section">
<link id="l" name="Viewer one" targetType="APP">$app</link>
<link id="m" name="Viewer two" targetType="APP">$app</link>
</section>
</tab>
</session>
"@
    Write-LabText 'baseline.xml' $small
    Write-LabText 'lab\session.xml' $small
} else {
$small = @"
<session version="2" commitId="$([guid]::NewGuid())">
<tab id="t1" name="Work" automaticName="false" sort="CUSTOM">
<section id="a" name="Alpha" type="section">
<link id="z" name="Zulu" targetType="PATH"><target>files\Z one.txt</target></link>
<link id="b" name="Bravo" targetType="WEB"><target>https://example.invalid/?x=1&amp;y=2</target></link>
<link id="e" name="Echo" targetType="APP"><target><executable>tools\demo app.exe</executable><arg/><arg>"two words"</arg><workingDirectory>tools</workingDirectory></target></link>
<link id="p" name="Able" targetType="PATH"><target>files\A.txt</target></link>
<link id="c" name="Charlie" targetType="CMD"><target>echo "A &amp; B" | find "A"</target></link>
</section>
<section id="d" name="Beta" type="section">
<link id="m" name="Mike" targetType="PATH"><target>m.txt</target></link>
<link id="f" name="Foxtrot" targetType="WEB"><target>https://example.invalid/f</target></link>
</section>
<section id="g" name="Gamma" type="section">
<link id="h" name="Hotel" targetType="PATH"><target>h.txt</target></link>
</section>
<section id="v" name="Vacant" type="section"/>
</tab>
<tab id="t2" name="Archive" automaticName="false" sort="NAME">
<section id="i" name="Incoming" type="section">
<link id="k" name="Kilo" targetType="PATH"><target>k.txt</target></link>
</section>
<section id="l" name="Later" type="section"/>
</tab>
<tab id="t3" name="Tab 1" automaticName="true" sort="CUSTOM"/>
</session>
"@
Write-LabText 'baseline.xml' $small
Write-LabText 'lab\session.xml' $small
Write-LabText 'recovery\session.xml' $small
Write-LabText 'lab\invalid.xml' '<invalid/>'
foreach ($name in @('A.txt','b two.txt',("c" + [char]0x2603 + ".txt"),'Nested\ignore.txt')) {
    Write-LabText "Inbox\$name" ''
}
1..2000 | ForEach-Object { Write-LabText ("Large\{0:D4}.txt" -f $_) '' }
}
$xml = New-Object Text.StringBuilder
[void]$xml.Append('<session version="2" commitId="' + [guid]::NewGuid().ToString() + '">')
foreach ($t in 1..20) {
    [void]$xml.Append("<tab id='t$t' name='Page $t' automaticName='false' sort='CUSTOM'>")
    foreach ($s in 1..5) {
        [void]$xml.Append("<section id='s$t-$s' type='section' name='Group $s'>")
        foreach ($n in 50..1) {
            [void]$xml.Append("<link id='l$t-$s-$n' name='Item $n' targetType='PATH'><target>missing\$n.txt</target></link>")
        }
        [void]$xml.Append('</section>')
    }
    [void]$xml.Append('</tab>')
}
Write-LabText 'scale\session.xml' ($xml.Append('</session>').ToString())
if ($Launch) {
    & $java -cp $cp LaunchProbe verify "$program\session.xml" "$base\scale\session.xml"
    if ($LASTEXITCODE -ne 0) { throw 'Launch lab validation failed.' }
}
$cases = @(Get-Content -LiteralPath "$repo\docs\TEST_STRATEGY.md" -Encoding UTF8 |
    ForEach-Object {
        if ($_ -match '^### ([A-Z]+[0-9]+) (.+)$') {
            if ($Matches[1].StartsWith('LP') -eq [bool]$Launch) {
                [pscustomobject]@{ID=$Matches[1];Test=$Matches[2];Result='Not run';Actual='';Evidence='';Issue='';Retest=''}
            }
        }
    })
if (!$cases.Count) { throw 'No acceptance cases found.' }
$cases | Export-Csv -NoTypeInformation -Encoding UTF8 -LiteralPath "$base\results.csv"
[pscustomobject]@{Root=$base;Java=$java;Classpath=$cp;Cases=$cases.Count}

# Generate disposable fixtures and compile the working tree. Does not start the application.
[CmdletBinding()]
param(
    [string]$Jdk = 'C:\Program Files\Java\jdk1.8.0_101',
    [string]$Parent = [IO.Path]::GetTempPath()
)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$base = Join-Path (Resolve-Path -LiteralPath $Parent).Path ("LM-Editing-" + [guid]::NewGuid())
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
foreach ($folder in @('classes','lab','blank','recovery','scale','Inbox','Inbox\Nested','Empty','Large')) {
    New-Item -ItemType Directory -Path (Join-Path $base $folder) | Out-Null
}
$cp = (@($classes) + $jars) -join ';'
$sources = (Get-ChildItem -LiteralPath "$repo\src\main\java" -Recurse -Filter *.java).FullName
& $javac -encoding UTF-8 -cp $cp -d $classes $sources
if ($LASTEXITCODE -ne 0) { throw 'Compilation failed. Do not use this run.' }
$utf8 = New-Object System.Text.UTF8Encoding($false)
function Write-LabText([string]$relative, [string]$content) {
    [IO.File]::WriteAllText((Join-Path $base $relative), $content, $utf8)
}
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
$cases = Get-Content -LiteralPath "$repo\docs\TEST_STRATEGY.md" -Encoding UTF8 |
    ForEach-Object {
        if ($_ -match '^### ([A-Z]+[0-9]+) (.+)$') {
            [pscustomobject]@{ID=$Matches[1];Test=$Matches[2];Result='Not run';Actual='';Evidence='';Issue='';Retest=''}
        }
    }
$cases | Export-Csv -NoTypeInformation -Encoding UTF8 -LiteralPath "$base\results.csv"
[pscustomobject]@{Root=$base;Java=$java;Classpath=$cp;Cases=$cases.Count}

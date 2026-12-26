<# Compare trusted local legacy fixtures and closed output files, without invoking application code.
   Emit only counts and positions. Do not log user link names, commands or paths. #>
[CmdletBinding()]
param([Parameter(Mandatory)][string]$Lab)
$ErrorActionPreference = 'Stop'

function Read-TrialXml([string]$File) {
    $doc = [Xml.XmlDocument]::new()
    $doc.XmlResolver = $null
    $doc.PreserveWhitespace = $true
    $doc.Load($File)
    return $doc
}

function Get-ExpectedRows($Document) {
    foreach ($tab in $Document.SelectNodes('/Session/Tab')) {
        "tab:$($tab.GetAttribute('Name'))"
        $section = 0
        $started = $false
        foreach ($item in $tab.SelectNodes('Link')) {
            $name = $item.GetAttribute('Name')
            $target = $item.GetAttribute('Target')
            if ($target.Contains('CUSTOM_VAR')) { continue }
            $type = $item.GetAttribute('Type')
            if ($type -eq 'sep') {
                $section++
                if ($name -match '^\s*_*\s*$') { $name = "Section $section" }
                "section:$name"
                $started = $true
                continue
            }
            if (!$started) { 'section:Default'; $started = $true }
            $kind = switch ($type) {
                'cmd' {
                    $target = [Net.WebUtility]::UrlDecode($target) -replace '^command: ?',''
                    'CMD'
                }
                'http' { if ($target -match '^(https?://|www\.)') { 'WEB' } else { 'PATH' } }
                'file' { 'PATH' }
                'ftp' { 'PATH' }
                default { throw 'Unexpected fixture type' }
            }
            "link:$kind"; "name:$name"; "value:$target"
        }
    }
}

function Get-ActualRows($Document) {
    $root = $Document.DocumentElement
    if ($root.LocalName -cne 'session' -or $root.GetAttribute('version') -cne '2') { throw 'Invalid root' }
    $ids = [Collections.Generic.HashSet[guid]]::new()
    foreach ($node in $root.SelectNodes('tab|tab/section|tab/section/link')) {
        if (!$ids.Add([guid]$node.GetAttribute('id'))) { throw 'Duplicate ID' }
        $name = $node.GetAttribute('name')
        switch ($node.LocalName) {
            'tab' {
                if ($node.GetAttribute('sort') -cne 'CUSTOM') { throw 'Unexpected sort' }
                "tab:$name"
            }
            'section' {
                if ($node.GetAttribute('type') -cne 'section') { throw 'Invalid section' }
                "section:$name"
            }
            'link' {
                "link:$($node.GetAttribute('targetType'))"; "name:$name"; "value:$($node.SelectSingleNode('target').InnerText)"
            }
        }
    }
}

$Lab = (Resolve-Path -LiteralPath $Lab).Path
foreach ($inputFile in Get-ChildItem "$Lab/inputs/*.xml") {
    $fixture = $inputFile.BaseName
    $hash = (Get-FileHash $inputFile).Hash
    $expected = @(Get-ExpectedRows (Read-TrialXml $inputFile.FullName))
    foreach ($arch in 'x86','x64') {
        foreach ($mode in 'decline','cancel','same','failure','open','startup') {
            $dir = "$Lab/$arch/trials/$fixture-$mode"
            $file = "$dir/converted.xml"
            if ((Get-FileHash "$dir/legacy.xml").Hash -ne $hash) { throw "$arch $fixture $mode source changed" }
            if ($mode -in 'open','startup') {
                $actual = @(Get-ActualRows (Read-TrialXml $file))
                if ($actual.Count -ne $expected.Count) { throw "$arch $fixture $mode wrong field count" }
                for ($i=0; $i -lt $expected.Count; $i++) {
                    if (![string]::Equals($expected[$i], $actual[$i], [StringComparison]::Ordinal)) {
                        throw "$arch $fixture $mode mismatch at field $i"
                    }
                }
            } elseif (Test-Path -LiteralPath $file) { throw "$arch $fixture $mode unexpected output" }
        }
    }
    "PASS $fixture $(@($expected -like 'tab:*').Count) tabs $(@($expected -like 'section:*').Count) sections $(@($expected -like 'link:*').Count) links"
}

$ErrorActionPreference = 'Continue'
$dev = '127.0.0.1:16384'
$adb = 'C:\Users\92990\Documents\kimi\tasks\2026-10-28\14-45-10-fd450ae6\tools\android-sdk\platform-tools\adb.exe'
$root = 'E:\antigravity\Rhine-Music-Database-Android'
$shots = Join-Path $root '_shots'
$resFile = Join-Path $root '_results.csv'
$anchors = @{}
if (-not (Test-Path $shots)) { New-Item -ItemType Directory -Path $shots | Out-Null }

function Read-Utf8Lines { param([string]$Path) [System.IO.File]::ReadAllLines($Path, [System.Text.Encoding]::UTF8) }
function Load-Anchors {
  $p = Join-Path $root '_anchors.txt'
  if (-not (Test-Path $p)) { return }
  foreach ($l in (Read-Utf8Lines $p)) {
    if ($l -eq '' -or $l.StartsWith('#')) { continue }
    $i = $l.IndexOf('=')
    if ($i -lt 1) { continue }
    $anchors[$l.Substring(0,$i).Trim()] = $l.Substring($i+1)
  }
}
Load-Anchors

function Dump-Ui {
  param([string]$Name = 'ui')
  $local = Join-Path $root ('_u_' + $Name + '.xml')
  & $adb -s $dev shell uiautomator dump /sdcard/ui.xml 2>$null | Out-Null
  & $adb -s $dev pull /sdcard/ui.xml $local 2>$null | Out-Null
  return $local
}
function Get-Nodes {
  param([string]$File)
  $txt = [System.IO.File]::ReadAllText($File, [System.Text.Encoding]::UTF8)
  $doc = New-Object System.Xml.XmlDocument
  $doc.LoadXml($txt)
  $ns = New-Object System.Xml.XmlNamespaceManager($doc.NameTable)
  $ns.AddNamespace('a', 'http://schemas.android.com/apk/res/android')
  $list = @()
  foreach ($n in $doc.SelectNodes('//node', $ns)) {
    $b = $n.GetAttribute('bounds')
    $cx = -1; $cy = -1
    if ($b -match '\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]') {
      $x1 = [int]$Matches[1]; $y1 = [int]$Matches[2]; $x2 = [int]$Matches[3]; $y2 = [int]$Matches[4]
      $cx = [int](($x1 + $x2) / 2); $cy = [int](($y1 + $y2) / 2)
    }
    $list += [pscustomobject]@{
      Text = $n.GetAttribute('text'); Desc = $n.GetAttribute('content-desc');
      Id = $n.GetAttribute('resource-id'); Cls = $n.GetAttribute('class');
      Click = $n.GetAttribute('clickable'); Sel = $n.GetAttribute('selected');
      Chk = $n.GetAttribute('checked'); Scroll = $n.GetAttribute('scrollable');
      X = $cx; Y = $cy; B = $b
    }
  }
  return $list
}
function Find-Term {
  param($Nodes, [string]$Term)
  if ([string]::IsNullOrEmpty($Term)) { return $null }
  if ($Term.StartsWith('~')) {
    $t = $Term.Substring(1)
    foreach ($n in $Nodes) {
      if ((-not [string]::IsNullOrEmpty($n.Text) -and $n.Text.Contains($t)) -or (-not [string]::IsNullOrEmpty($n.Desc) -and $n.Desc.Contains($t))) { return $n }
    }
    return $null
  }
  foreach ($n in $Nodes) { if ($n.Text -eq $Term -or $n.Desc -eq $Term) { return $n } }
  return $null
}
function Save-Shot {
  param([string]$Name)
  $p = Join-Path $shots ($Name + '.png')
  & $adb -s $dev shell screencap -p /sdcard/_s.png 2>$null | Out-Null
  & $adb -s $dev pull /sdcard/_s.png $p 2>$null | Out-Null
  return $p
}
function Add-Res {
  param([string]$Id,[string]$Mod,[string]$Case,[string]$Expect,[string]$Actual,[string]$Verdict,[string]$Evidence,[string]$Dump)
  $esc = { param($s) '"' + ($s -replace '"','""') + '"' }
  if ($Dump.Length -gt 1000) { $Dump = $Dump.Substring(0,1000) }
  $line = (@($Id,$Mod,$Case,$Expect,$Actual,$Verdict,$Evidence,$Dump) | ForEach-Object { & $esc $_ }) -join ','
  [System.IO.File]::AppendAllText($resFile, $line + "`r`n", (New-Object System.Text.UTF8Encoding($false)))
}
function Get-MiniTitleNode {
  param($Nodes)
  foreach ($n in $Nodes) {
    if (-not [string]::IsNullOrEmpty($n.Text) -and $n.Y -ge 2255 -and $n.Y -le 2335 -and $n.X -ge 180 -and $n.X -le 1000) { return $n }
  }
  return $null
}
function Get-ListRowNode {
  param($Nodes, [int]$Idx)
  $rows = @()
  foreach ($n in $Nodes) {
    if (-not [string]::IsNullOrEmpty($n.Text) -and $n.Y -ge 1590 -and $n.Y -le 2130 -and $n.X -ge 180 -and $n.X -le 1000) { $rows += $n }
  }
  if ($Idx -lt $rows.Count) { return $rows[$Idx] }
  return $null
}
function Go-Nav {
  param([string]$Which)
  $map = @{ archive = 151; discover = 455; search = 760; settings = 1066 }
  & $adb -s $dev shell input tap $map[$Which] 2548 2>$null | Out-Null
  Start-Sleep -Milliseconds 1100
}
function Close-Overlay {
  $navText = $anchors['nav']
  for ($i = 0; $i -lt 5; $i++) {
    $nodes = Get-Nodes (Dump-Ui 'cur')
    if ((Find-Term $nodes $navText) -ne $null) { return }
    & $adb -s $dev shell input keyevent 4 2>$null | Out-Null
    Start-Sleep -Milliseconds 800
  }
}
function Open-Detail {
  Close-Overlay
  Go-Nav 'archive'
  $nodes = Get-Nodes (Dump-Ui 'cur')
  $m = Get-MiniTitleNode $nodes
  if ($m -ne $null) { & $adb -s $dev shell input tap $m.X $m.Y 2>$null | Out-Null; Start-Sleep -Milliseconds 1800; return }
}
function Switch-Platform {
  param([string]$Name)
  Close-Overlay
  Go-Nav 'settings'
  $nodes = Get-Nodes (Dump-Ui 'cur')
  $h = Find-Term $nodes $anchors['platformRow']
  if ($h -eq $null) { $h = Find-Term $nodes 'ACCESS' }
  if ($h -eq $null) { Write-Output '  !no-platform-row'; return }
  & $adb -s $dev shell input tap $h.X $h.Y 2>$null | Out-Null
  Start-Sleep -Milliseconds 1600
  $nodes = Get-Nodes (Dump-Ui 'cur')
  $sw = Find-Term $nodes $anchors['switchLink']
  if ($sw -eq $null) { Write-Output '  !no-switch-link'; return }
  & $adb -s $dev shell input tap $sw.X $sw.Y 2>$null | Out-Null
  Start-Sleep -Milliseconds 1600
  $nodes = Get-Nodes (Dump-Ui 'cur')
  $ph = Find-Term $nodes $Name
  if ($ph -eq $null) { Write-Output ('  !no-platform:' + $Name); return }
  & $adb -s $dev shell input tap $ph.X $ph.Y 2>$null | Out-Null
  Start-Sleep -Milliseconds 5000
  Write-Output ('  platform=' + $Name)
}
function Run-Cases {
  param([string]$CaseFile)
  $lines = Read-Utf8Lines $CaseFile
  foreach ($raw in $lines) {
    $line = $raw.Trim()
    if ($line -eq '' -or $line.StartsWith('#')) { continue }
    $parts = $line -split '\|'
    if ($parts.Count -lt 5) { continue }
    $id = $parts[0].Trim(); $mod = $parts[1].Trim(); $case = $parts[2].Trim()
    $steps = $parts[3].Trim(); $expect = $parts[4].Trim()
    $lastShot = ''
    foreach ($st in ($steps -split ';')) {
      $s = $st.Trim()
      if ($s -eq '') { continue }
      $kind = $s.Split(':')[0]
      $arg = ''
      if ($s.Contains(':')) { $arg = $s.Substring($s.IndexOf(':') + 1) }
      if ($kind -eq 't') {
        $xy = $arg -split ','
        & $adb -s $dev shell input tap ([int]$xy[0]) ([int]$xy[1]) 2>$null | Out-Null
      } elseif ($kind -eq 'tt') {
        $nodes = Get-Nodes (Dump-Ui 'cur')
        $h = Find-Term $nodes $arg
        if ($h -ne $null) { & $adb -s $dev shell input tap $h.X $h.Y 2>$null | Out-Null } else { Write-Output ('  !miss:' + $arg) }
      } elseif ($kind -eq 'in') {
        & $adb -s $dev shell input text $arg 2>$null | Out-Null
      } elseif ($kind -eq 'b') {
        & $adb -s $dev shell input keyevent 4 2>$null | Out-Null
      } elseif ($kind -eq 's') {
        Start-Sleep -Milliseconds ([int]$arg)
      } elseif ($kind -eq 'sw') {
        $xy = $arg -split ','
        & $adb -s $dev shell input swipe ([int]$xy[0]) ([int]$xy[1]) ([int]$xy[2]) ([int]$xy[3]) ([int]$xy[4]) 2>$null | Out-Null
      } elseif ($kind -eq 'nav') {
        Go-Nav $arg
      } elseif ($kind -eq 'close') {
        Close-Overlay
      } elseif ($kind -eq 'detail') {
        Open-Detail
      } elseif ($kind -eq 'plat') {
        Switch-Platform $arg
      } elseif ($kind -eq 'search') {
        $lines = Read-Utf8Lines (Join-Path $root '_clips.txt')
        $txt = $lines[[int]$arg].Trim()
        $b64 = [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes($txt))
        & $adb -s $dev shell "echo $b64 | base64 -d > /sdcard/_q.txt" 2>$null | Out-Null
        Start-Sleep -Milliseconds 300
        & $adb -s $dev shell 'cmd clipboard set-text "$(cat /sdcard/_q.txt)"' 2>$null | Out-Null
        Start-Sleep -Milliseconds 600
        & $adb -s $dev shell input tap 608 848 2>$null | Out-Null
        Start-Sleep -Milliseconds 600
        & $adb -s $dev shell input keyevent 279 2>$null | Out-Null
        Start-Sleep -Milliseconds 700
      } elseif ($kind -eq 'row') {
        $nodes = Get-Nodes (Dump-Ui 'cur')
        $r = Get-ListRowNode $nodes ([int]$arg)
        if ($r -ne $null) { & $adb -s $dev shell input tap $r.X $r.Y 2>$null | Out-Null; Start-Sleep -Milliseconds 1600 }
        else { Write-Output '  !no-row' }
      } elseif ($kind -eq 'restart') {
        & $adb -s $dev shell am force-stop com.rmdkotlin.app 2>$null | Out-Null
        Start-Sleep -Milliseconds 700
        & $adb -s $dev shell monkey -p com.rmdkotlin.app -c android.intent.category.LAUNCHER 1 2>$null | Out-Null
        Start-Sleep -Milliseconds 3400
      } elseif ($kind -eq 'shot') {
        $lastShot = Save-Shot $arg
      }
      Start-Sleep -Milliseconds 420
    }
    Start-Sleep -Milliseconds 700
    $nodes = Get-Nodes (Dump-Ui 'cur')
    $miss = @(); $hit = @(); $all = @()
    foreach ($n in $nodes) {
      $lab = $n.Text
      if ([string]::IsNullOrEmpty($lab)) { $lab = $n.Desc }
      if (-not [string]::IsNullOrEmpty($lab)) { $all += $lab }
    }
    if ($expect -ne '' -and $expect -ne '-') {
      foreach ($e in ($expect -split ';')) {
        $e = $e.Trim(); if ($e -eq '') { continue }
        $neg = $false
        if ($e.StartsWith('!')) { $neg = $true; $e = $e.Substring(1) }
        $h = Find-Term $nodes $e
        if ($neg) { if ($h -ne $null) { $miss += $e } } else { if ($h -eq $null) { $miss += $e } else { $hit += $e } }
      }
    }
    if ($lastShot -eq '') { $lastShot = Save-Shot ('auto_' + $id) }
    if ($expect -eq '' -or $expect -eq '-') { $verdict = 'INFO'; $actual = 'stepped' }
    elseif ($miss.Count -eq 0) { $verdict = 'PASS'; $actual = ('hit:' + ($hit -join ' / ')) }
    else { $verdict = 'FAIL'; $actual = ('miss:' + ($miss -join ' / ')) }
    $dumpText = (($all | Select-Object -Unique) -join ' ; ')
    Add-Res $id $mod $case $expect $actual $verdict $lastShot $dumpText
    Write-Output ($id + ' ' + $verdict + ' :: ' + $actual)
  }
}

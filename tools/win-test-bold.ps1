param([string]$Exe = (Join-Path $PSScriptRoot '..\desktop\build\compose\binaries\main\app\RadExpand\RadExpand.exe'))
# Windows uctan uca: (1) yeniden acinca pencere gelir, (2) Word'de kalin, (3) Edge'de bicimli alanda kalin.
# Her tustan once on plandaki pencere denetlenir; baska pencere one gecerse test durur. Yalnizca bilgisayar bostayken calistirin.
$ErrorActionPreference = 'Stop'
if (Get-Process -ErrorAction SilentlyContinue | Where-Object { $_.ProcessName -match '^(espanso|espansod|MedExpand|RadExpand|WINWORD)$' }) { 'TEST BASLATILMADI: Word ya da baska bir metin genisletici acik'; exit 2 }
$h2 = Join-Path $env:TEMP 'radexpand-boldtest'
Remove-Item $h2 -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $h2 | Out-Null
$utf8 = New-Object System.Text.UTF8Encoding($false)
$json = '{"format":"radexpand","version":1,"shortcuts":[{"id":"a","trigger":"snc","replacement":"SONUÇ:","mode":"MANUAL","wordBoundary":true,"propagateCase":true,"enabled":true,"category":"Test","updatedAt":1,"bold":true}],"settings":{"unknownStartIsBoundary":true,"language":"tr","onboardingDone":true,"checkUpdates":false,"suggestionsEnabled":false}}'
[IO.File]::WriteAllText("$h2\radexpand.json", $json, $utf8)
Add-Type @"
using System; using System.Text; using System.Threading; using System.Runtime.InteropServices;
public class BT {
  public delegate bool EP(IntPtr h, IntPtr l);
  [DllImport("user32.dll")] static extern bool EnumWindows(EP e, IntPtr l);
  [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr h);
  [DllImport("user32.dll", CharSet=CharSet.Unicode)] static extern int GetWindowText(IntPtr h, StringBuilder s, int n);
  [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
  [DllImport("user32.dll")] public static extern void keybd_event(byte vk, byte sc, uint f, UIntPtr x);
  public static IntPtr Find(string part, bool exact) { IntPtr r = IntPtr.Zero; EnumWindows(delegate(IntPtr h, IntPtr l) { if (IsWindowVisible(h)) { string t = Title(h); if (exact ? t == part : t.Contains(part)) { r = h; return false; } } return true; }, IntPtr.Zero); return r; }
  public static string Title(IntPtr h) { StringBuilder s = new StringBuilder(400); GetWindowText(h, s, 400); return s.ToString(); }
  public static bool Front(IntPtr h) { for (int i = 0; i < 10; i++) { if (GetForegroundWindow() == h) return true; keybd_event(0xE8,0,0,UIntPtr.Zero); keybd_event(0xE8,0,2,UIntPtr.Zero); SetForegroundWindow(h); Thread.Sleep(300); } return false; }
  public static bool Type(IntPtr h, string s) { foreach (char c in s) { if (GetForegroundWindow() != h) return false; byte vk = c == ' ' ? (byte)0x20 : (byte)char.ToUpperInvariant(c); keybd_event(vk,0,0,UIntPtr.Zero); keybd_event(vk,0,2,UIntPtr.Zero); Thread.Sleep(40); } return true; }
}
"@
$env:RADEXPAND_HOME = $h2
$p = Start-Process $Exe -ArgumentList '--minimized' -PassThru
$word = $null; $edge = $null
try {
    Start-Sleep 7
    "1a kucuk baslayinca pencere yok: $([BT]::Find('RadExpand', $true) -eq [IntPtr]::Zero)"
    $q = Start-Process $Exe -ArgumentList '--minimized' -PassThru; Start-Sleep 5
    "1b --minimized ikinci acilis sessiz: $([BT]::Find('RadExpand', $true) -eq [IntPtr]::Zero), kapandi: $($q.HasExited)"
    $q = Start-Process $Exe -PassThru; Start-Sleep 6
    $w = [BT]::Find('RadExpand', $true)
    "1c normal ikinci acilis: pencere gorunur: $($w -ne [IntPtr]::Zero), en onde: $([BT]::GetForegroundWindow() -eq $w), ikinci kopya kapandi: $($q.HasExited)"
    Set-Clipboard -Value 'onceki pano'

    $word = New-Object -ComObject Word.Application; $word.Visible = $true
    $doc = $word.Documents.Add(); $word.Activate(); Start-Sleep 2
    $hw = [IntPtr]$word.ActiveWindow.Hwnd
    if ([BT]::Front($hw)) {
        $ok = [BT]::Type($hw, 'snc abc '); Start-Sleep 3
        $m = -join (1..$doc.Characters.Count | ForEach-Object { if ($doc.Characters.Item($_).Bold) { '#' } else { '.' } })
        "2 Word (yazildi: $ok): '$($doc.Content.Text.Trim("`r"))' kalin haritasi $m, yazi tipi sayisi: $((1..$doc.Characters.Count | ForEach-Object { $doc.Characters.Item($_).Font.Name } | Sort-Object -Unique).Count)"
    } else { '2 Word one getirilemedi' }
    $doc.Saved = $true; $word.Quit(); $word = $null; Start-Sleep 2

    [IO.File]::WriteAllText("$h2\d.html", '<!doctype html><meta charset=utf-8><title>RXTEST</title><div id=d contenteditable style="font:20px Georgia;min-height:200px"></div><script>d.focus();d.addEventListener("input",()=>document.title="RXTEST "+d.innerHTML)</script>', $utf8)
    $e = @("${env:ProgramFiles(x86)}\Microsoft\Edge\Application\msedge.exe", "$env:ProgramFiles\Microsoft\Edge\Application\msedge.exe") | Where-Object { Test-Path $_ } | Select-Object -First 1
    $edge = Start-Process $e -ArgumentList "--user-data-dir=`"$h2\edge`"", '--no-first-run', '--no-default-browser-check', "--app=file:///$($h2 -replace '\\','/')/d.html" -PassThru
    Start-Sleep 6
    $he = [BT]::Find('RXTEST', $false)
    if ($he -ne [IntPtr]::Zero -and [BT]::Front($he)) {
        $ok = [BT]::Type($he, 'snc abc'); Start-Sleep 2
        "3 Edge (yazildi: $ok): $([BT]::Title($he))"
        "3b pano geri kondu: $((Get-Clipboard -Raw) -like 'onceki pano*')"
    } else { '3 Edge one getirilemedi' }
} finally {
    if ($word) { try { $word.ActiveDocument.Saved = $true; $word.Quit() } catch {} }
    if ($edge) { & taskkill.exe /T /F /PID $edge.Id 2>$null | Out-Null }
    & taskkill.exe /T /F /PID $p.Id 2>$null | Out-Null
}

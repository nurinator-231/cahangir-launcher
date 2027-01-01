# Starts the real program the way a person does, types into it and looks at the screen. start.ps1 <exe> <folder for pictures>
param($exe, $out)
Add-Type -AssemblyName System.Windows.Forms, System.Drawing
Add-Type 'using System;using System.Runtime.InteropServices;using System.Text;public static class W{[DllImport("user32.dll")]public static extern IntPtr GetForegroundWindow();[DllImport("user32.dll")]public static extern int GetWindowText(IntPtr h,StringBuilder s,int n);[DllImport("user32.dll")]public static extern void keybd_event(byte k,byte s,uint f,UIntPtr e);[DllImport("user32.dll",CharSet=CharSet.Unicode)]public static extern IntPtr FindWindow(string c,string t);[DllImport("user32.dll")]public static extern bool IsWindowVisible(IntPtr h);}'
function shot($n) { $b = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds; $i = New-Object Drawing.Bitmap $b.Width, $b.Height; $g = [Drawing.Graphics]::FromImage($i); $g.CopyFromScreen(0, 0, 0, 0, $i.Size); $i.Save("$out\$n.png"); $g.Dispose() }
function front { $s = New-Object Text.StringBuilder 200; [void][W]::GetWindowText([W]::GetForegroundWindow(), $s, 200); "$s" }
function seen { $h = [W]::FindWindow($null, "Cahangir"); $h -ne [IntPtr]::Zero -and [W]::IsWindowVisible($h) }
function keys { foreach ($k in 0x11, 0x20) { [W]::keybd_event($k, 0, 0, [UIntPtr]::Zero) }; foreach ($k in 0x20, 0x11) { [W]::keybd_event($k, 0, 2, [UIntPtr]::Zero) }; Start-Sleep 2 }
$bad = 0; function expect($ok, $what) { if ($ok) { "ok    $what" } else { "WRONG $what"; $script:bad++ } }
$p = Start-Process $exe -PassThru; Start-Sleep 1; shot "real1"; Start-Sleep 5; shot "real2"; $p.Refresh()
expect (-not $p.HasExited) "starts and stays"; expect (seen) "its bar is on the screen"; "      in front: $(front)"
[System.Windows.Forms.SendKeys]::SendWait("notepad"); Start-Sleep 3; shot "real3"
[System.Windows.Forms.SendKeys]::SendWait("{ENTER}"); Start-Sleep 5; expect ([bool](Get-Process notepad -ErrorAction SilentlyContinue)) "typing notepad and Enter opens Notepad"; expect (-not (seen)) "and the bar goes away"; shot "real4"
keys; expect (seen) "Ctrl + Space brings it back"; shot "real5"; [System.Windows.Forms.SendKeys]::SendWait("{ESC}"); Start-Sleep 1; expect (-not (seen)) "Esc puts it away"
$q = Start-Process $exe -PassThru; Start-Sleep 4; expect ($q.HasExited) "a second start does not make a second one"; expect (seen) "it only shows the first"; [System.Windows.Forms.SendKeys]::SendWait("{ESC}"); Start-Sleep 20
$p.Refresh(); $c = $p.TotalProcessorTime.TotalMilliseconds; Start-Sleep 15; $p.Refresh(); "      hidden: $([int]($p.TotalProcessorTime.TotalMilliseconds - $c)) ms of processor in 15 s, memory $([int]($p.WorkingSet64 / 1MB)) MB, private $([int]($p.PrivateMemorySize64 / 1MB)) MB"
expect ((Get-NetTCPConnection -LocalPort 22426 -State Listen -ErrorAction SilentlyContinue).Count -ge 1) "listens for the phone"
"      files beside it: $((Get-ChildItem (Split-Path $exe)).Name -join ', ')"
Stop-Process -Id $p.Id; Get-Process notepad -ErrorAction SilentlyContinue | Stop-Process; "$bad wrong"; exit $bad

Add-Type -AssemblyName System.Windows.Forms,System.Drawing
[Windows.Forms.Application]::EnableVisualStyles()
$adb=(Get-Command adb.exe).Source
$f=New-Object Windows.Forms.Form
$f.Text='UniOne | 安卓预览'
$f.StartPosition='CenterScreen'
$h=[math]::Min(1020,[Windows.Forms.Screen]::PrimaryScreen.WorkingArea.Height-85)
$f.ClientSize=New-Object Drawing.Size([int]($h*0.45),$h)
$f.FormBorderStyle='FixedSingle'
$f.MaximizeBox=$false
$b=New-Object Windows.Forms.PictureBox
$b.Dock='Fill'
$b.SizeMode='StretchImage'
$f.Controls.Add($b)
function Invoke-DeviceCommand($arguments){
 $p=New-Object Diagnostics.Process
 $p.StartInfo.FileName=$adb
 $p.StartInfo.Arguments='-s emulator-5554 '+$arguments
 $p.StartInfo.UseShellExecute=$false
 $p.StartInfo.CreateNoWindow=$true
 $p.StartInfo.RedirectStandardOutput=$true
 [void]$p.Start()
 $p
}
function Send-Gesture($x,$y,$endX,$endY,$ms){
 $x=[int]($x*1080/$b.Width)
 $y=[int]($y*2400/$b.Height)
 $endX=[math]::Max(0,[math]::Min(1079,[int]($endX*1080/$b.Width)))
 $endY=[math]::Max(0,[math]::Min(2399,[int]($endY*2400/$b.Height)))
 $command="shell input swipe $x $y $endX $endY $ms"
 if([math]::Abs($x-$endX)+[math]::Abs($y-$endY) -lt 16){$command="shell input tap $x $y"}
 $p=Invoke-DeviceCommand $command
 $p.Dispose()
}
$b.add_MouseDown({param($sender,$e)
 $script:origin=$e.Location
 $script:timer=[Diagnostics.Stopwatch]::StartNew()
 $b.Capture=$true
})
$b.add_MouseUp({param($sender,$e)
 if(!$script:origin){return}
 $b.Capture=$false
 Send-Gesture $script:origin.X $script:origin.Y $e.X $e.Y ([math]::Min(650,[math]::Max(180,[int]$script:timer.ElapsedMilliseconds)))
 $script:origin=$null
})
$f.add_MouseWheel({param($sender,$e)
 $y=$b.Height/2
 Send-Gesture ($b.Width/2) $y ($b.Width/2) ($y+[math]::Sign($e.Delta)*$b.Height*0.23) 320
})
$t=New-Object Windows.Forms.Timer
$t.Interval=180
$t.add_Tick({
 if($f.WindowState -eq 'Minimized'){return}
 $p=Invoke-DeviceCommand 'exec-out screencap -p'
 $s=New-Object IO.MemoryStream
 try{
 $p.StandardOutput.BaseStream.CopyTo($s)
 $s.Position=0
 $img=[Drawing.Image]::FromStream($s)
 $old=$b.Image
 $b.Image=New-Object Drawing.Bitmap($img)
 $img.Dispose()
 if($old){$old.Dispose()}
 }finally{$p.Dispose();$s.Dispose()}
})
$f.add_Shown({$f.Activate();$t.Start()})
[Windows.Forms.Application]::Run($f)
$t.Stop()



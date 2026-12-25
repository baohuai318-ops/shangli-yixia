$ErrorActionPreference = 'Stop'
$device = 'emulator-5554'
$root = Join-Path $PSScriptRoot '../ui-check'
New-Item -ItemType Directory -Force $root | Out-Null
function Android {
    & adb -s $device @args
    if ($LASTEXITCODE) { throw "ADB failed with code $LASTEXITCODE" }
}
function Tree {

    [xml]$tree = ((Android exec-out uiautomator dump /dev/tty) -join '').Split('UI hier')[0]
    return $tree
}
function Find($tree, $label) {
    $node = $tree.SelectSingleNode("//node[@text='$label' or @content-desc='$label']")
    if (!$node) { throw "Missing UI element: $label" }
    return $node
}
function Tap($tree, $label) {
    $node = Find $tree $label
    $m = [regex]::Matches($node.bounds,'[0-9]+')
    $x = [int](([int]$m[0].Value + [int]$m[2].Value)/2)
    $y = [int](([int]$m[1].Value + [int]$m[3].Value)/2)
    Android shell input tap $x $y
}
function Capture($layout,$page) {
    Android shell screencap -p /sdcard/unione-ui.png
    Android pull /sdcard/unione-ui.png (Join-Path $root "$layout-$page.png") | Out-Null
}
function Home {
    Android shell am force-stop org.unione.app
    Android shell am start -W -n org.unione.app/.MainActivity | Out-Null
}
try {
    foreach ($layout in @('normal','narrow-large','wide')) {
        switch ($layout) {
            normal { Android shell wm size reset; Android shell settings put system font_scale 1.0 }
            narrow-large { Android shell wm size 840x2000; Android shell settings put system font_scale 1.7 }
            wide { Android shell wm size 1680x2200; Android shell settings put system font_scale 1.0 }
        }
        Home
        $tree=Tree
        foreach($pair in @('首页:今日:home','课程:周课表:courses','生活:宿舍剩余电量:life','学习:考试:study','成绩:选择学期:grades','培养计划:全部模块:credits','我的:账号管理:me')){
            $p=$pair.Split(':')
            Tap $tree $p[0]
            Start-Sleep -Milliseconds 500
            Capture $layout $p[2]
            $tree=Tree
            foreach($tab in @('首页','课程','生活','学习','我的')){Find $tree $tab | Out-Null}
            if(!$tree.OuterXml.Contains($p[1])){throw "Missing $($p[1]) in $layout"}
        }
        Tap $tree '账号管理'
        Find (Tree) '校园统一认证' | Out-Null
        Android shell input keyevent 4
        Find (Tree) '我的' | Out-Null
        Write-Output "Passed $layout"
    }
}finally{
    Android shell wm size reset
    Android shell settings put system font_scale 1.0
    Android shell rm -f /sdcard/unione-ui.png
    Home
}


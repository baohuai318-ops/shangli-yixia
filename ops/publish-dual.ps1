#requires -Version 5.1
param([Parameter(Mandatory=$true)][string]$KeyPath,[Parameter(Mandatory=$true)][string]$PagesRoot,[Parameter(Mandatory=$true)][string]$Title,[Parameter(Mandatory=$true)][string]$Content,[switch]$Popup,[int]$UpdateCode,[string]$UpdateName,[string]$ApkPath)
$ErrorActionPreference='Stop'
$repo=Split-Path -Parent $PSScriptRoot
$root=(Resolve-Path -LiteralPath $PagesRoot).Path
if(!(Test-Path -LiteralPath (Join-Path $root 'public/cloud') -PathType Container) -or !(Test-Path -LiteralPath (Join-Path $root 'public/downloads') -PathType Container)){throw 'Expected prepared static Pages project root.'}
$params=@{KeyPath=$KeyPath;Title=$Title;Content=$Content;Popup=$Popup;Push=$false}
function Publish-Pages {
    Push-Location $root
    try{& npx --yes wrangler pages deploy public --project-name shangli-yixia-downloads --branch main;if($LASTEXITCODE -ne 0){throw 'Pages deployment failed.'}}finally{Pop-Location}
}
if($UpdateCode){
    if($UpdateName -notmatch '^\d+\.\d+\.\d+$' -or !(Test-Path -LiteralPath $ApkPath -PathType Leaf)){throw 'Supply signed APK and version.'}
    $filename="shangli-yixia-$UpdateName.apk";Copy-Item -LiteralPath $ApkPath -Destination (Join-Path $root "public/downloads/$filename") -Force
    $url="https://shangli-yixia-downloads.pages.dev/downloads/$filename"
    Publish-Pages
    $check=Join-Path $env:TEMP ('shangli-verify-'+[Guid]::NewGuid().ToString('N')+'.apk')
    try{Invoke-WebRequest -Uri $url -OutFile $check -TimeoutSec 45;if((Get-FileHash -LiteralPath $check).Hash -ne (Get-FileHash -LiteralPath $ApkPath).Hash){throw 'Mirror APK digest mismatch.'}}finally{if(Test-Path -LiteralPath $check){Remove-Item -LiteralPath $check -Force}}
    $html=@"
<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>上理一下 · 下载</title>
<style>body{margin:0;min-height:100vh;display:grid;place-items:center;background:#f5f7fa;font:16px system-ui,sans-serif;color:#26323d}.card{width:min(86%,480px);padding:32px 26px;text-align:center;background:white;border-radius:30px;box-shadow:0 14px 50px #29374514}h1{font-size:40px;margin:8px 0}.muted{color:#62717e;line-height:1.65}.download{display:block;padding:16px;background:#a8334d;color:white;text-decoration:none;border-radius:16px;font-weight:700;margin:28px 0 14px}.repo{color:#a8334d}</style><main class="card"><p class="muted">上海理工大学 · 非官方校园助手</p><h1>上理一下</h1><p class="muted">免费 · 开源 · 校园个人数据保留在本机</p><a class="download" href="/downloads/$filename">下载 $UpdateName (Android 9+)</a><p class="muted">老用户可直接覆盖升级，无需卸载。</p><a class="repo" href="https://github.com/baohuai318-ops/shangli-yixia">GitHub 开源仓库</a></main></html>
"@
    [IO.File]::WriteAllText((Join-Path $root 'public/index.html'),$html,[Text.UTF8Encoding]::new($false))
    $params.UpdateCode=$UpdateCode;$params.UpdateName=$UpdateName;$params.UpdateUrl=$url;$params.ApkPath=$ApkPath
}
# Sign once, copy the exact signed pair to the mirror, and verify the deployment before GitHub commit.
& (Join-Path $PSScriptRoot 'publish-config.ps1') @params
Copy-Item -LiteralPath (Join-Path $repo 'cloud/config.json'),(Join-Path $repo 'cloud/config.json.sig') -Destination (Join-Path $root 'public/cloud') -Force
Publish-Pages
$verifyDir=Join-Path $env:TEMP ('shangli-config-'+[Guid]::NewGuid().ToString('N'))
New-Item -Path $verifyDir -ItemType Directory | Out-Null
foreach($name in @('config.json','config.json.sig')){
    $local=Join-Path $repo "cloud/$name";$remote=Join-Path $verifyDir $name
    Invoke-WebRequest -Uri "https://shangli-yixia-downloads.pages.dev/cloud/$name" -OutFile $remote -TimeoutSec 30
    if((Get-FileHash -LiteralPath $local).Hash -ne (Get-FileHash -LiteralPath $remote).Hash){throw "Pages configuration digest mismatch: $name"}
}
git -C $repo add -- cloud/config.json cloud/config.json.sig
if($LASTEXITCODE -ne 0){throw 'git stage failed'}
git -C $repo commit -m 'Publish signed update configuration to Pages and GitHub'
if($LASTEXITCODE -ne 0){throw 'git commit failed'}
git -C $repo push origin main
if($LASTEXITCODE -ne 0){throw 'GitHub configuration push failed'}
Write-Host 'Signed configuration published to both channels.'

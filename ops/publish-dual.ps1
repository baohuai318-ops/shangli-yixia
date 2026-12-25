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
    $index=Join-Path $root 'public/index.html'
    if(Test-Path -LiteralPath $index){
        $html=[IO.File]::ReadAllText($index)
        $html=[regex]::Replace($html,'shangli-yixia-\d+\.\d+\.\d+\.apk',$filename)
        $html=[regex]::Replace($html,'v\d+\.\d+\.\d+(?=\s*·)',"v$UpdateName")
        [IO.File]::WriteAllText($index,$html,[Text.UTF8Encoding]::new($false))
    }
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
    $verified=$false
    for($attempt=0;$attempt -lt 6;$attempt++){
        try{
            Invoke-WebRequest -Uri "https://shangli-yixia-downloads.pages.dev/cloud/$name" -Headers @{"Cache-Control"="no-cache"} -OutFile $remote -TimeoutSec 30
            if((Get-FileHash -LiteralPath $local).Hash -eq (Get-FileHash -LiteralPath $remote).Hash){$verified=$true;break}
        }catch{}
        Start-Sleep -Seconds 4
    }
    if(!$verified){throw "Pages configuration digest mismatch: $name"}
}
git -C $repo add -- cloud/config.json cloud/config.json.sig
if($LASTEXITCODE -ne 0){throw 'git stage failed'}
git -C $repo commit -m 'Publish signed update configuration to Pages and GitHub'
if($LASTEXITCODE -ne 0){throw 'git commit failed'}
git -C $repo push origin main
if($LASTEXITCODE -ne 0){throw 'GitHub configuration push failed'}
Write-Host 'Signed configuration published to both channels.'

#requires -Version 5.1
param([Parameter(Mandatory=$true)][string]$KeyPath,[string]$Title,[string]$Content,[switch]$Popup,[int]$UpdateCode,[string]$UpdateName,[string]$UpdateUrl,[string]$ApkPath,[switch]$Push)
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
$configFile=Join-Path $root 'cloud/config.json'
$key=(Resolve-Path -LiteralPath $KeyPath).Path
if($key.StartsWith($root+[IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)){throw 'Keep the private key outside this repository.'}
if($Push){git -C $root diff --cached --quiet;if($LASTEXITCODE -ne 0){throw 'Commit or unstage existing changes before publishing config.'}}
$c=Get-Content -LiteralPath $configFile -Raw -Encoding UTF8 | ConvertFrom-Json
$c.revision=[long]$c.revision+1;$c.expires=[DateTimeOffset]::UtcNow.AddYears(1).ToUnixTimeSeconds()
if($PSBoundParameters.ContainsKey('Title')){if([string]::IsNullOrWhiteSpace($Title) -or [string]::IsNullOrWhiteSpace($Content)){throw 'Announcement title and content required.'};$c.announcement=[pscustomobject]@{id=('notice-'+$c.revision);title=$Title;content=$Content;popup=[bool]$Popup}}
if($UpdateCode){if($UpdateCode -lt [int]$c.latestVersion.code -or $UpdateUrl -notmatch '^https://' -or [string]::IsNullOrWhiteSpace($UpdateName) -or !(Test-Path -LiteralPath $ApkPath -PathType Leaf)){throw 'Supply valid future version, HTTPS download URL, and local signed APK.'};$c.latestVersion=[pscustomobject]@{code=$UpdateCode;name=$UpdateName;url=$UpdateUrl;sha256=(Get-FileHash -LiteralPath $ApkPath -Algorithm SHA256).Hash.ToLowerInvariant()}}
[IO.File]::WriteAllText($configFile,($c|ConvertTo-Json -Depth 8),[Text.UTF8Encoding]::new($false))
& node (Join-Path $PSScriptRoot 'sign.mjs') $configFile $key | Out-Null
if($LASTEXITCODE -ne 0){throw 'Signing failed.'}
if($Push){git -C $root add -- cloud/config.json cloud/config.json.sig; if($LASTEXITCODE -ne 0){throw 'git add failed'};git -C $root commit -m ('Publish signed configuration '+$c.revision);if($LASTEXITCODE -ne 0){throw 'commit failed'};git -C $root push origin main;if($LASTEXITCODE -ne 0){throw 'push failed'}}
Write-Host ('Signed configuration revision '+$c.revision)
param(
    [Parameter(Mandatory=$true)][string]$Sdk,
    [switch]$Release,
    [string]$BuildTools = '35.0.0',
    [string]$Output = (Join-Path $PSScriptRoot 'build')
)
$ErrorActionPreference = 'Stop'
function Run([string]$program, [string[]]$arguments) {
    & $program @arguments
    if ($LASTEXITCODE -ne 0) {
        throw "$program exited with code $LASTEXITCODE"
    }
}
$java = (Get-Command javac).Source
$javaBin = Split-Path $java
$env:JAVA_HOME = Split-Path $javaBin
$Sdk = (Resolve-Path $Sdk).Path
$tools = Join-Path $Sdk "build-tools/$BuildTools"
$android = Join-Path $Sdk 'platforms/android-35/android.jar'
$intermediate = Join-Path $Output ("intermediates-"+[guid]::NewGuid().ToString("N"))
$classes = Join-Path $intermediate classes
$dex = Join-Path $intermediate dex
$tests = Join-Path $intermediate tests
New-Item -ItemType Directory -Force $classes,$dex,$tests | Out-Null
$Output = (Resolve-Path $Output).Path
Run (Join-Path $tools 'aapt2.exe') @('compile','--dir',"$PSScriptRoot/res",'-o',"$Output/resources.zip")
Run (Join-Path $tools 'aapt2.exe') @('link','--java',"$Output/generated",'-I',$android,'--manifest',"$PSScriptRoot/AndroidManifest.xml",'-o',"$Output/staging.apk","$Output/resources.zip")
# ZXing Core 3.5.3 (Apache-2.0); pinned checksum before building.
$qrJar=Join-Path $Output 'zxing-core-3.5.3.jar'
if(!(Test-Path $qrJar)){Invoke-WebRequest 'https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar' -OutFile $qrJar -TimeoutSec 30}
if((Get-FileHash $qrJar -Algorithm SHA256).Hash -ne '8D8064C1636FDAEF7189DD9055C7D59950A8940A12F2293956446EC3C109FD82'){throw 'Unexpected ZXing artifact'}
$sources = @("$Output/generated/org/unione/app/R.java") + @(Get-ChildItem "$PSScriptRoot/src" -Recurse -Filter *.java | ForEach-Object FullName)
Run $java (@('--release','17','-encoding','UTF-8','-cp',"$android;$qrJar",'-d',$classes) + $sources)
$compiledJar = Join-Path $intermediate "classes.jar"
Run (Join-Path $javaBin 'jar.exe') @('cf',$compiledJar,'-C',$classes,'.')
Run (Join-Path $tools 'd8.bat') @('--lib',$android,'--min-api','28','--output',$dex,$compiledJar,$qrJar)
Run (Join-Path $javaBin 'jar.exe') @('uf',"$Output/staging.apk",'-C',$dex,'classes.dex','-C',$PSScriptRoot,'ZXING-LICENSE.txt')
Run (Join-Path $tools 'zipalign.exe') @('-f','4',"$Output/staging.apk","$Output/aligned.apk")
if ($Release) {
    if (!$env:UNIONE_KEYSTORE -or !$env:UNIONE_PASS) {throw 'Missing release signing credentials'}
    Run (Join-Path $tools 'apksigner.bat') @('sign','--ks',$env:UNIONE_KEYSTORE,'--ks-pass','env:UNIONE_PASS','--out',"$Output/UniOne-release.apk","$Output/aligned.apk")
    Run (Join-Path $tools 'apksigner.bat') @('verify','--verbose',"$Output/UniOne-release.apk")
} else {
if (!(Test-Path "$Output/debug.jks")) {
    Run (Join-Path $javaBin 'keytool.exe') @('-genkeypair','-keystore',"$Output/debug.jks",'-storepass','android','-keypass','android','-alias','androiddebugkey','-dname','CN=Android Debug','-keyalg','RSA','-keysize','2048','-validity','3650')
}
Run (Join-Path $tools 'apksigner.bat') @('sign','--ks',"$Output/debug.jks",'--ks-pass','pass:android','--out',"$Output/UniOne-debug.apk","$Output/aligned.apk")
Run (Join-Path $tools 'apksigner.bat') @('verify','--verbose',"$Output/UniOne-debug.apk")
}
Run $java @('--release','17','-encoding','UTF-8','-d',$tests,"$PSScriptRoot/src/org/unione/app/SyncState.java","$PSScriptRoot/test/org/unione/app/SyncStateTest.java")
Run (Join-Path $javaBin 'java.exe') @('-cp',$tests,'org.unione.app.SyncStateTest')
Run $java @('--release','17','-encoding','UTF-8','-d',$tests,"$PSScriptRoot/src/org/unione/app/NavMotion.java","$PSScriptRoot/test/org/unione/app/NavMotionTest.java")
Run (Join-Path $javaBin 'java.exe') @('-cp',$tests,'org.unione.app.NavMotionTest')
Run $java @('--release','17','-encoding','UTF-8','-d',$tests,"$PSScriptRoot/src/org/unione/app/CardMotion.java","$PSScriptRoot/test/org/unione/app/CardMotionTest.java")
Run (Join-Path $javaBin 'java.exe') @('-ea','-cp',$tests,'org.unione.app.CardMotionTest')
Run $java @('--release','17','-encoding','UTF-8','-d',$tests,"$PSScriptRoot/src/org/unione/app/ForecastTrackGeometry.java","$PSScriptRoot/test/org/unione/app/ForecastTrackGeometryTest.java","$PSScriptRoot/src/org/unione/app/ScheduleSyncNotice.java","$PSScriptRoot/test/org/unione/app/ScheduleSyncNoticeTest.java")
Run (Join-Path $javaBin 'java.exe') @('-ea','-cp',$tests,'org.unione.app.ForecastTrackGeometryTest')
Run (Join-Path $javaBin 'java.exe') @('-ea','-cp',$tests,'org.unione.app.ScheduleSyncNoticeTest')
Run $java @('--release','17','-encoding','UTF-8','-d',$tests,"$PSScriptRoot/src/org/unione/app/JellySwitchMotion.java","$PSScriptRoot/test/org/unione/app/JellySwitchMotionTest.java")
Run (Join-Path $javaBin 'java.exe') @('-ea','-cp',$tests,'org.unione.app.JellySwitchMotionTest')
Run $java @('--release','17','-encoding','UTF-8','-d',$tests,"$PSScriptRoot/src/org/unione/app/PullRefreshMotion.java","$PSScriptRoot/test/org/unione/app/PullRefreshMotionTest.java")
Run (Join-Path $javaBin 'java.exe') @('-ea','-cp',$tests,'org.unione.app.PullRefreshMotionTest')
Run $java @('--release','17','-encoding','UTF-8','-d',$tests,"$PSScriptRoot/src/org/unione/app/AcademicTerm.java","$PSScriptRoot/src/org/unione/app/ExamTime.java","$PSScriptRoot/test/org/unione/app/AcademicTermTest.java")
Run (Join-Path $javaBin 'java.exe') @('-cp',$tests,'org.unione.app.AcademicTermTest')
Run $java @('--release','17','-encoding','UTF-8','-cp',$tests,'-d',$tests,"$PSScriptRoot/src/org/unione/app/TeachingCalendar.java","$PSScriptRoot/test/org/unione/app/TeachingCalendarTest.java")
Run (Join-Path $javaBin 'java.exe') @('-cp',$tests,'org.unione.app.TeachingCalendarTest')


Run $java @('--release','17','-encoding','UTF-8','-cp',$tests,'-d',$tests,"$PSScriptRoot/src/org/unione/app/Agenda.java","$PSScriptRoot/test/org/unione/app/AgendaTest.java")
Run (Join-Path $javaBin 'java.exe') @('-ea','-cp',$tests,'org.unione.app.AgendaTest')

Run $java @('--release','17','-encoding','UTF-8','-d',$tests,"$PSScriptRoot/src/org/unione/app/GradeMath.java","$PSScriptRoot/test/org/unione/app/GradeMathTest.java")
Run (Join-Path $javaBin 'java.exe') @('-cp',$tests,'org.unione.app.GradeMathTest')

Run $java @('--release','17','-encoding','UTF-8','-d',$tests,"$PSScriptRoot/src/org/unione/app/Policy.java","$PSScriptRoot/test/org/unione/app/PolicyTest.java")
Run (Join-Path $javaBin 'java.exe') @('-cp',$tests,'org.unione.app.PolicyTest')

Run $java @('--release','17','-encoding','UTF-8','-cp',$tests,'-d',$tests,"$PSScriptRoot/src/org/unione/app/ForecastPolicy.java","$PSScriptRoot/src/org/unione/app/HomeGreeting.java","$PSScriptRoot/test/org/unione/app/LatestRequirementsTest.java")
Run (Join-Path $javaBin 'java.exe') @('-cp',$tests,'org.unione.app.LatestRequirementsTest')
Run $java @('--release','17','-encoding','UTF-8','-cp',$tests,'-d',$tests,"$PSScriptRoot/src/org/unione/app/ForegroundQuoteSession.java","$PSScriptRoot/test/org/unione/app/HomeGreetingSessionTest.java")
Run (Join-Path $javaBin 'java.exe') @('-cp',$tests,'org.unione.app.HomeGreetingSessionTest')
Run $java @('--release','17','-encoding','UTF-8','-d',$tests,"$PSScriptRoot/src/org/unione/app/UpdatePolicy.java","$PSScriptRoot/test/org/unione/app/UpdatePolicyTest.java")
Run (Join-Path $javaBin 'java.exe') @('-cp',$tests,'org.unione.app.UpdatePolicyTest')
Run $java @('--release','17','-encoding','UTF-8','-d',$tests,"$PSScriptRoot/src/org/unione/app/WordPreview.java","$PSScriptRoot/test/org/unione/app/WordPreviewTest.java")
Run (Join-Path $javaBin 'java.exe') @('-cp',$tests,'org.unione.app.WordPreviewTest')

Run $java @('--release','17','-encoding','UTF-8','-cp',$tests,'-d',$tests,"$PSScriptRoot/src/org/unione/app/CourseTermMatcher.java","$PSScriptRoot/test/org/unione/app/CourseTermMatcherTest.java")
Run (Join-Path $javaBin 'java.exe') @('-cp',$tests,'org.unione.app.CourseTermMatcherTest')

Run $java @('--release','17','-encoding','UTF-8','-d',$tests,"$PSScriptRoot/src/org/unione/app/CxSubmitScripts.java","$PSScriptRoot/test/org/unione/app/CxSubmitScriptFixture.java")
$cxFixture=Join-Path $tests 'cx-submit-fixtures'
Run (Join-Path $javaBin 'java.exe') @('-cp',$tests,'org.unione.app.CxSubmitScriptFixture',$cxFixture)
$node=Get-Command node -ErrorAction SilentlyContinue
if($node){Run $node.Source @("$PSScriptRoot/test/org/unione/app/CxSubmitScriptsTest.cjs",$cxFixture)}else{Write-Warning 'Node.js unavailable; generated CX fixtures, DOM interaction tests not run.'}
Run $java @('--release','17','-encoding','UTF-8','-cp',$android,'-d',$tests,"$PSScriptRoot/src/org/unione/app/CxNativeDrafts.java","$PSScriptRoot/test/org/unione/app/CxNativeDraftsTest.java")
Run (Join-Path $javaBin 'java.exe') @('-cp',"$tests;$android",'org.unione.app.CxNativeDraftsTest')
# Native read-only answer/grade review fixtures, including strict no-write guards.
Run $java @('--release','17','-encoding','UTF-8','-cp',$tests,'-d',$tests,"$PSScriptRoot/src/org/unione/app/CxReviewScripts.java","$PSScriptRoot/test/org/unione/app/CxReviewScriptFixture.java")
$reviewFixture=Join-Path $tests 'cx-review-fixtures'
Run (Join-Path $javaBin 'java.exe') @('-cp',$tests,'org.unione.app.CxReviewScriptFixture',$reviewFixture)
if($node){Run $node.Source @("$PSScriptRoot/test/org/unione/app/CxReviewScriptsTest.cjs",$reviewFixture)}else{Write-Warning 'Node.js unavailable; CX review fixture interaction tests not run.'}
Run $java @('--release','17','-encoding','UTF-8','-cp',"$classes;$android",'-d',$tests,"$PSScriptRoot/test/org/unione/app/RegistrarOwnerIsolationTest.java")
Run (Join-Path $javaBin 'java.exe') @('-cp',"$tests;$classes;$android",'org.unione.app.RegistrarOwnerIsolationTest')

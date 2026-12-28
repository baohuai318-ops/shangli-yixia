param([Parameter(Mandatory=$true)][string]$Sdk,[Parameter(Mandatory=$true)][string]$JsonTestJar,[string]$Output=(Join-Path $PSScriptRoot 'build-native-tests'))
$ErrorActionPreference='Stop'
$android=Join-Path (Resolve-Path $Sdk) 'platforms/android-35/android.jar'
$json=(Resolve-Path $JsonTestJar).Path
$classes=(New-Item -ItemType Directory -Force $Output).FullName
$src=Join-Path $PSScriptRoot 'src/org/unione/app'
$tests=Join-Path $PSScriptRoot 'test/org/unione/app'
function Run([string]$program,[string[]]$arguments){& $program @arguments;if($LASTEXITCODE -ne 0){throw "$program exited with $LASTEXITCODE"}}
$names=@('SchoolHomeworkApi','SchoolDirectHomework','AttendanceApi','AttendanceWatch','AttendanceNativePolicy','AttendanceOAuth','AttendanceWebIdentity','AttendanceSubmissionResult','ClassroomScanTicket','CasSelfAttendancePolicy','CasInstallationIdentity','UpdatePolicy','CxDirectWorkList','CxDirectWorkFetch','CxDirectWorkDeadline','CxDirectRoster','CxDirectNotices','CxSessionGuard','CxAttachmentPolicy','AcademicTerm','Agenda','TeachingCalendar','ScheduleTermCache','CourseTermMatcher','ExamTime','GradeMath','GradeAttempts','RegistrarDirect','RegistrarPlanDirect','CoursePortalReader','SchoolDirectRoster','SchoolDirectNotices')
$testNames=@('SchoolDirectHomeworkTest','AttendanceApiTest','AttendanceWatchTest','AttendanceNativePolicyTest','AttendanceOAuthTest','AttendanceSubmissionResultTest','ClassroomScanTicketTest','CasSelfAttendancePolicyTest','CasAttendancePolicyTest','CxDirectWorkTest','CxDirectRosterTest','CxDirectNoticesTest','CxSessionGuardTest','CxAttachmentPolicyTest','GradeAttemptsTest','RegistrarDirectTest','RegistrarPlanShapeRecoveryTest','RegistrarTimetableTransportTest','RegistrarInitialSyncTest','ScheduleTermCacheTest','CoursePortalReaderTest','SchoolDirectRosterTest','SchoolDirectNoticesTest')
Run javac (@('--release','17','-encoding','UTF-8','-cp',"$json;$android",'-d',$classes)+@($names|ForEach-Object{Join-Path $src "$_.java"})+@($testNames|ForEach-Object{Join-Path $tests "$_.java"}))
foreach($test in $testNames){Run java @('-cp',"$classes;$json;$android",('org.unione.app.'+$test))}
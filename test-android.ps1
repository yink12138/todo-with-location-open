param([string]$Serial='emulator-5554',[string]$SdkPath='',[string]$JavaPath='')
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'scripts/environment.ps1')
if (-not $IsWindows) { throw 'This helper requires Windows. Use Android Studio/Gradle on macOS/Linux; see README.md.' }
$JavaPath=Resolve-ProjectJava $JavaPath
$SdkPath=Resolve-ProjectSdk $SdkPath $PSScriptRoot
if($Serial -notmatch '^emulator-\d+$'){throw 'This runner replaces app test data. Only an emulator serial is accepted.'}
$adb=Join-Path $SdkPath 'platform-tools/adb.exe'
function Invoke-Adb([string[]]$Arguments){
 & $adb -s $Serial @Arguments
 if($LASTEXITCODE -ne 0){throw "adb failed: $($Arguments[0])"}
}
Invoke-Adb @('get-state')
$testApk=Join-Path $PSScriptRoot 'build-offline/mvp-integration-test.apk'
& (Join-Path $PSScriptRoot 'build-demo.ps1') -SdkPath $SdkPath -JavaPath $JavaPath -IncludeTestHarness -OutputApk $testApk
Invoke-Adb @('install','-r',$testApk)
foreach($permission in @('android.permission.ACCESS_COARSE_LOCATION','android.permission.ACCESS_FINE_LOCATION','android.permission.POST_NOTIFICATIONS')){
 Invoke-Adb @('shell','pm','grant','cn.nearby.todo.demo',$permission)
}
Invoke-Adb @('shell','appops','set','cn.nearby.todo.demo','android:mock_location','allow')
$results=Join-Path $PSScriptRoot 'test-results'
New-Item -ItemType Directory -Path $results -Force | Out-Null
try {
 $output=@(& $adb -s $Serial shell am instrument -w cn.nearby.todo.demo/.MvpInstrumentation | Tee-Object -FilePath (Join-Path $results 'android-integration.txt'))
} finally {
 & $adb -s $Serial shell appops set cn.nearby.todo.demo android:mock_location default | Out-Null
}
if($LASTEXITCODE -ne 0 -or ($output -join "`n") -notmatch 'INSTRUMENTATION_RESULT: result=PASS'){throw 'Android integration failed; see test-results/android-integration.txt'}

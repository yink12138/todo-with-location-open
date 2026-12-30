param(
    [string]$Serial='emulator-5554',
    [string]$SdkPath='',
    [string]$JavaPath=''
)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'scripts/environment.ps1')
if (-not $IsWindows) { throw 'This helper requires Windows. Use Android Studio/Gradle on macOS/Linux; see README.md.' }
$JavaPath=Resolve-ProjectJava $JavaPath
$SdkPath=Resolve-ProjectSdk $SdkPath $PSScriptRoot
if($Serial -notmatch '^emulator-\d+$'){throw 'Live SDK checks only accept an emulator serial.'}
$adb=Join-Path $SdkPath 'platform-tools\adb.exe'
function Invoke-Adb([string[]]$Arguments){
    & $adb -s $Serial @Arguments
    if($LASTEXITCODE -ne 0){throw "ADB failed: $($Arguments[0])"}
}
$avd=@(Invoke-Adb @('emu','avd','name'))
if($avd -notcontains 'NearbyTodoTest'){throw 'Use the dedicated NearbyTodoTest AVD; no app data changed.'}
$results=Join-Path $PSScriptRoot 'test-results'
New-Item -ItemType Directory -Path $results -Force | Out-Null
$testApk=Join-Path $PSScriptRoot 'build-offline\amap-integration-test.apk'
$normalApk=Join-Path $PSScriptRoot "build-offline/nearby-todo-mvp-$((Get-ProjectVersion $PSScriptRoot).Name).apk"
& (Join-Path $PSScriptRoot 'build-demo.ps1') -SdkPath $SdkPath -JavaPath $JavaPath -IncludeTestHarness -OutputApk $testApk
if($LASTEXITCODE -ne 0){throw 'Live SDK test build failed'}
Invoke-Adb @('install','--no-incremental','-r',$testApk)
$passed=$false
try{
    foreach($permission in @('android.permission.ACCESS_COARSE_LOCATION','android.permission.ACCESS_FINE_LOCATION','android.permission.POST_NOTIFICATIONS')){
        Invoke-Adb @('shell','pm','grant','cn.nearby.todo.demo',$permission)
    }
    Invoke-Adb @('shell','appops','set','cn.nearby.todo.demo','android:mock_location','allow')
    Invoke-Adb @('shell','run-as','cn.nearby.todo.demo','rm','-f','files/amap-integration.json')
    $output=@(& $adb -s $Serial shell am instrument -w cn.nearby.todo.demo/.AmapInstrumentation | Tee-Object -FilePath (Join-Path $results 'amap-integration.txt'))
    $instrumentExit=$LASTEXITCODE
    $reportText=@(Invoke-Adb @('shell','run-as','cn.nearby.todo.demo','cat','files/amap-integration.json')) -join [Environment]::NewLine
    $report=$reportText | ConvertFrom-Json
    $reportText | Set-Content -LiteralPath (Join-Path $results 'amap-integration.json') -Encoding utf8
    $passed=$instrumentExit -eq 0 -and $report.result -eq 'PASS' -and ($output -join [Environment]::NewLine) -match 'INSTRUMENTATION_RESULT: result=PASS'
    Write-Host "Live SDK result: $($report.result); checks: $($report.checks); keyword code: $($report.keywordCode); nearby status: $($report.nearbyStatus)"
}finally{
    & $adb -s $Serial shell appops set cn.nearby.todo.demo android:mock_location default | Out-Null
    & (Join-Path $PSScriptRoot 'build-demo.ps1') -SdkPath $SdkPath -JavaPath $JavaPath -OutputApk $normalApk
    if($LASTEXITCODE -ne 0){throw 'Restoring normal APK failed'}
    Invoke-Adb @('install','--no-incremental','-r',$normalApk)
    Invoke-Adb @('shell','am','start','-n','cn.nearby.todo.demo/.MainActivity')
}
if(-not $passed){throw "AMap live checks failed. See $results\amap-integration.json; the normal APK has been restored."}
Write-Host 'PASS: real Android SDK requests and selected-place notifications. Key stays in private app configuration.' -ForegroundColor Green

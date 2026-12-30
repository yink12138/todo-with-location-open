param(
    [Parameter(Position=0)][ValidateSet('Test','Open','Home','Outside','Inside')][string]$Mode='Test',
    [string]$SdkPath='',
    [string]$JavaPath='',
    [string]$AvdHome='',
    [ValidatePattern('^[A-Za-z0-9_.-]+$')][string]$AvdName='NearbyTodoTest',
    [ValidateRange(5554,5584)][int]$Port=5554
)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'scripts/environment.ps1')
if (-not $IsWindows) { throw 'This helper requires Windows. Use Android Studio/Gradle on macOS/Linux; see README.md.' }
$JavaPath=Resolve-ProjectJava $JavaPath
$SdkPath=Resolve-ProjectSdk $SdkPath $PSScriptRoot
if ($PSVersionTable.PSVersion.Major -lt 7) { throw 'Use PowerShell 7 to run this script.' }
if ($Port % 2 -ne 0) { throw 'The emulator console port must be even.' }
$localConfig=Join-Path $PSScriptRoot 'simulator.local.json'
if (-not $AvdHome -and (Test-Path -LiteralPath $localConfig)) {
    $AvdHome=(Get-Content -LiteralPath $localConfig -Raw | ConvertFrom-Json).avdHome
}
if (-not $AvdHome) { $AvdHome=$env:ANDROID_AVD_HOME }
if (-not $AvdHome -and $env:ANDROID_USER_HOME) { $AvdHome=Join-Path $env:ANDROID_USER_HOME 'avd' }
if (-not $AvdHome) { $AvdHome=Join-Path ([Environment]::GetFolderPath('UserProfile')) '.android/avd' }
$env:ANDROID_AVD_HOME=[IO.Path]::GetFullPath($AvdHome)
$env:ANDROID_HOME=$SdkPath
$env:ANDROID_SDK_ROOT=$SdkPath
$adb=Join-Path $SdkPath 'platform-tools\adb.exe'
$emulator=Join-Path $SdkPath 'emulator\emulator.exe'
foreach ($requiredPath in @($adb,$emulator,(Join-Path $JavaPath 'bin\java.exe'))) {
    if (-not (Test-Path -LiteralPath $requiredPath)) { throw "Required tool missing: $requiredPath" }
}
$serial="emulator-$Port"
$results=Join-Path $PSScriptRoot 'test-results'
New-Item -ItemType Directory -Path $results -Force | Out-Null
function Invoke-SimAdb([string[]]$Arguments) {
    & $adb -s $serial @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Emulator command failed: $($Arguments[0])" }
}
$devices=@(& $adb devices)
if ($LASTEXITCODE -ne 0) { throw 'ADB is unavailable; check the SDK installation.' }
$launched=$false
if (-not ($devices -match "^$serial\s")) {
    $available=@(& $emulator -list-avds)
    if ($LASTEXITCODE -ne 0 -or $available -notcontains $AvdName) {
        throw "AVD $AvdName not found under $AvdHome. Supply -AvdHome or create this test AVD in Android Studio."
    }
    $stamp=Get-Date -Format 'yyyyMMdd-HHmmss'
    Start-Process -FilePath $emulator -ArgumentList @('-avd',$AvdName,'-port',"$Port",'-no-snapshot-save','-no-boot-anim','-no-audio','-gpu','swiftshader_indirect') -WindowStyle Normal -RedirectStandardOutput (Join-Path $results "emulator-$stamp-out.log") -RedirectStandardError (Join-Path $results "emulator-$stamp-error.log") | Out-Null
    $launched=$true
}
$deadline=[DateTime]::UtcNow.AddMinutes(3)
$ready=$false
while ([DateTime]::UtcNow -lt $deadline) {
    $boot=@(& $adb -s $serial shell getprop sys.boot_completed 2>$null)
    if ($LASTEXITCODE -eq 0 -and $boot -contains '1') { $ready=$true;break }
    Start-Sleep -Seconds 2
}
if (-not $ready) { throw "Emulator boot timed out; see $results" }
$actualAvd=@(Invoke-SimAdb @('emu','avd','name'))
if ($actualAvd -notcontains $AvdName) { throw "Port $Port belongs to a different AVD; no application data changed." }
Invoke-SimAdb @('shell','input','keyevent','KEYCODE_WAKEUP') | Out-Null
Invoke-SimAdb @('shell','wm','dismiss-keyguard') | Out-Null
if ($launched) { Start-Sleep -Seconds 10 }
$normalApk=Join-Path $PSScriptRoot "build-offline/nearby-todo-mvp-$((Get-ProjectVersion $PSScriptRoot).Name).apk"
if ($Mode -eq 'Test') {
    Write-Host 'Automatic simulation: resets only this app in the dedicated emulator.' -ForegroundColor Yellow
    try {
        & (Join-Path $PSScriptRoot 'test-android.ps1') -Serial $serial -SdkPath $SdkPath -JavaPath $JavaPath
        if ($LASTEXITCODE -ne 0) { throw 'Android simulation failed.' }
        Write-Host 'PASS: simulated arrival, background notification, deduplication and completion.' -ForegroundColor Green
    } finally {
        # Restore a normal build, without the instrumentation entry point.
        & (Join-Path $PSScriptRoot 'build-demo.ps1') -SdkPath $SdkPath -JavaPath $JavaPath -OutputApk $normalApk
        if ($LASTEXITCODE -ne 0) { throw 'Normal APK build failed.' }
        Invoke-SimAdb @('install','--no-incremental','-r',$normalApk)
    }
}
if ($Mode -eq 'Open') {
    if (-not (Test-Path -LiteralPath $normalApk)) {
        & (Join-Path $PSScriptRoot 'build-demo.ps1') -SdkPath $SdkPath -JavaPath $JavaPath -OutputApk $normalApk
        if ($LASTEXITCODE -ne 0) { throw 'Normal APK build failed.' }
    }
    Invoke-SimAdb @('install','--no-incremental','-r',$normalApk)
}
if ($Mode -in @('Test','Open')) {
    Invoke-SimAdb @('shell','am','start','-n','cn.nearby.todo.demo/.MainActivity')
}
$metres=switch ($Mode) { 'Outside' {900} 'Inside' {50} default {0} }
$latitude=(31.2305+$metres/111195.0).ToString('F8',[Globalization.CultureInfo]::InvariantCulture)
$longitude='121.47200000'
# geo fix uses longitude first. Feed fresh fixes across the app's 20-second sampling interval.
if ($Mode -ne 'Test') {
    Write-Host "Sending emulator GPS: $Mode / about $metres metres from the demo point (45 seconds)."
    for ($fixIndex=0;$fixIndex -lt 10;$fixIndex++) {
        Invoke-SimAdb @('emu','geo','fix',$longitude,$latitude,'0','8') | Out-Null
        if ($fixIndex -lt 9) { Start-Sleep -Seconds 5 }
    }
}
Write-Host "Ready. Emulator: $serial. Results: $results"
Write-Host 'Manual flow: Open -> create a task at current location -> enable reminders -> Outside -> Inside.'

#requires -Version 7.0
# Shared dependency discovery. Explicit arguments and environment variables take priority.
function Resolve-ProjectJava {
    param([string]$JavaPath = '')
    if (-not $JavaPath) { $JavaPath = $env:JAVA_HOME }
    if (-not $JavaPath) {
        $compiler = Get-Command javac -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($compiler) {
            $compilerFile = Get-Item -LiteralPath $compiler.Source
            if ($compilerFile.LinkType) { $compilerFile = $compilerFile.ResolveLinkTarget($true) }
            $JavaPath = Split-Path (Split-Path $compilerFile.FullName)
        }
    }
    if (-not $JavaPath) { throw 'JDK 17 not found. Set JAVA_HOME to the JDK directory, add javac to PATH, or pass -JavaPath.' }
    $JavaPath = [IO.Path]::GetFullPath($JavaPath)
    foreach ($tool in @('java','javac','keytool')) {
        $toolPath = Get-ProjectJavaTool $JavaPath $tool
        if (-not (Test-Path -LiteralPath $toolPath -PathType Leaf)) { throw "JDK tool missing: $toolPath. JAVA_HOME/-JavaPath must point to a full JDK, not its bin directory." }
    }
    $release = Join-Path $JavaPath 'release'
    if (Test-Path -LiteralPath $release) {
        $version = [regex]::Match([IO.File]::ReadAllText($release),'(?m)^JAVA_VERSION="(\d+)')
        if ($version.Success -and [int]$version.Groups[1].Value -lt 17) { throw 'JDK 17 or later is required; use JDK 17 for the documented build.' }
    }
    return $JavaPath
}

function Get-ProjectJavaTool {
    param([string]$JavaPath, [string]$Name)
    $suffix = if ($IsWindows) { '.exe' } else { '' }
    return Join-Path $JavaPath "bin/$Name$suffix"
}

function Resolve-ProjectSdk {
    param([string]$SdkPath = '', [string]$ProjectDir)
    if (-not $SdkPath) { $SdkPath = $env:ANDROID_HOME }
    if (-not $SdkPath) { $SdkPath = $env:ANDROID_SDK_ROOT }
    if (-not $SdkPath) {
        $properties = Join-Path $ProjectDir 'local.properties'
        if (Test-Path -LiteralPath $properties) {
            $property = [regex]::Match([IO.File]::ReadAllText($properties),'(?m)^\s*sdk\.dir\s*[=:]\s*(.+?)\s*$')
            if ($property.Success) { $SdkPath = $property.Groups[1].Value.Replace('\\','\').Replace('\:',':').Replace('\ ',' ') }
        }
    }
    if (-not $SdkPath) {
        $candidates = @()
        if ($env:LOCALAPPDATA) { $candidates += Join-Path $env:LOCALAPPDATA 'Android/Sdk' }
        $userDirectory = [Environment]::GetFolderPath('UserProfile')
        if ($userDirectory) {
            $candidates += Join-Path $userDirectory 'Library/Android/sdk'
            $candidates += Join-Path $userDirectory 'Android/Sdk'
        }
        $adbCommand = Get-Command adb -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($adbCommand) { $candidates += Split-Path (Split-Path $adbCommand.Source) }
        foreach ($candidate in $candidates) {
            if ((Test-Path -LiteralPath (Join-Path $candidate 'platforms')) -and (Test-Path -LiteralPath (Join-Path $candidate 'platform-tools'))) { $SdkPath = $candidate; break }
        }
    }
    if (-not $SdkPath) { throw 'Android SDK not found. Set ANDROID_HOME, create local.properties with sdk.dir, or pass -SdkPath. See README.md.' }
    $SdkPath = [IO.Path]::GetFullPath($SdkPath,$ProjectDir)
    if (-not (Test-Path -LiteralPath $SdkPath -PathType Container)) { throw "Android SDK directory does not exist: $SdkPath" }
    return $SdkPath
}

function Get-ProjectVersion {
    param([string]$ProjectDir)
    $config = [IO.File]::ReadAllText((Join-Path $ProjectDir 'app/build.gradle'))
    $name = [regex]::Match($config,"versionName\s+'([^']+)'")
    $code = [regex]::Match($config,'versionCode\s+(\d+)')
    if (-not $name.Success -or -not $code.Success) { throw 'Cannot read versionName/versionCode from app/build.gradle.' }
    return [pscustomobject]@{ Name=$name.Groups[1].Value; Code=[int]$code.Groups[1].Value }
}

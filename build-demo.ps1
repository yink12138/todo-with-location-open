param(
    [string]$SdkPath = '',
    [string]$JavaPath = '',
    [string]$BuildDir = '',
    [string]$DependencyDir = '',
    [string]$OutputApk = '',
    [ValidateRange(33,99)][int]$CompileSdk = 33,
    [ValidatePattern('^\d+\.\d+\.\d+$')][string]$BuildToolsVersion = '33.0.2',
    [switch]$IncludeTestHarness
)
$ErrorActionPreference = 'Stop'
$projectDir = $PSScriptRoot
. (Join-Path $projectDir 'scripts/environment.ps1')
if (-not $IsWindows) { throw 'build-demo.ps1 is the Windows fallback. Use ./gradlew :app:assembleDebug on macOS/Linux.' }
$JavaPath = Resolve-ProjectJava $JavaPath
$SdkPath = Resolve-ProjectSdk $SdkPath $projectDir
$version = Get-ProjectVersion $projectDir
if (!$BuildDir) { $BuildDir = Join-Path $projectDir 'build-offline' }
if (!$DependencyDir) { $DependencyDir = Join-Path $BuildDir 'deps' }
if (!$OutputApk) { $OutputApk = Join-Path $BuildDir "nearby-todo-mvp-$($version.Name).apk" }
$BuildDir = [IO.Path]::GetFullPath($BuildDir)
$DependencyDir = [IO.Path]::GetFullPath($DependencyDir)
$OutputApk = [IO.Path]::GetFullPath($OutputApk)
$toolsDir = Join-Path $SdkPath "build-tools/$BuildToolsVersion"
$androidJar = Join-Path $SdkPath "platforms/android-$CompileSdk/android.jar"
foreach ($requiredFile in @($androidJar,(Join-Path $toolsDir 'aapt.exe'),(Join-Path $toolsDir 'zipalign.exe'),(Join-Path $toolsDir 'core-lambda-stubs.jar'),(Join-Path $toolsDir 'lib/d8.jar'),(Join-Path $toolsDir 'lib/apksigner.jar'))) {
    if (-not (Test-Path -LiteralPath $requiredFile -PathType Leaf)) { throw "Build dependency missing: $requiredFile. Install platforms;android-$CompileSdk and build-tools;$BuildToolsVersion in SDK Manager." }
}
Write-Host "SDK: $SdkPath; JDK: $JavaPath; compile SDK: $CompileSdk; Build Tools: $BuildToolsVersion"
function Run-Tool([string]$Tool, [string[]]$ToolArgs) {
    & $Tool @ToolArgs
    if ($LASTEXITCODE -ne 0) { throw "Tool failed: $Tool (exit $LASTEXITCODE)" }
}
$buildAbsolute = [IO.Path]::GetFullPath($BuildDir).TrimEnd([IO.Path]::DirectorySeparatorChar)
if ($buildAbsolute -eq [IO.Path]::GetPathRoot($buildAbsolute).TrimEnd([IO.Path]::DirectorySeparatorChar)) { throw 'BuildDir must not be a drive root' }
foreach ($sub in @('classes','gen','dex','tests')) {
    $generatedPath = [IO.Path]::GetFullPath((Join-Path $buildAbsolute $sub))
    if (!$generatedPath.StartsWith($buildAbsolute + [IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)) { throw 'Generated path escaped BuildDir' }
    if (Test-Path -LiteralPath $generatedPath) {
        if ((Get-Item -LiteralPath $generatedPath -Force).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Refusing to clean a linked generated directory' }
        Remove-Item -LiteralPath $generatedPath -Recurse -Force
    }
    New-Item -ItemType Directory -Path $generatedPath -Force | Out-Null
}
New-Item -ItemType Directory -Path $DependencyDir -Force | Out-Null
New-Item -ItemType Directory -Path (Split-Path $OutputApk) -Force | Out-Null
$depFile = Join-Path $DependencyDir 'amap-10.1.200.jar'
if (!(Test-Path -LiteralPath $depFile)) { Invoke-WebRequest -Uri 'https://repo.maven.apache.org/maven2/com/amap/api/3dmap-location-search/10.1.200_loc6.4.9_sea9.7.4/3dmap-location-search-10.1.200_loc6.4.9_sea9.7.4.jar' -OutFile $depFile }
$sdkJars = @($depFile)
$manifestText = [IO.File]::ReadAllText((Join-Path $projectDir 'app/src/main/AndroidManifest.xml')).Replace('<manifest xmlns:android="http://schemas.android.com/apk/res/android">',('<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="cn.nearby.todo.demo" android:versionCode="{0}" android:versionName="{1}">' -f $version.Code,$version.Name))
$manifestText = $manifestText.Replace('<application ','<application android:debuggable="true" ')
if ($IncludeTestHarness) { $manifestText = $manifestText.Replace('</manifest>','<instrumentation android:name="cn.nearby.todo.demo.MvpInstrumentation" android:targetPackage="cn.nearby.todo.demo" android:label="MVP controlled integration checks" /><instrumentation android:name="cn.nearby.todo.demo.AmapInstrumentation" android:targetPackage="cn.nearby.todo.demo" android:label="AMap live integration checks" /></manifest>') }
$manifestPath = Join-Path $BuildDir 'AndroidManifest.xml'
[IO.File]::WriteAllText($manifestPath,$manifestText,[Text.UTF8Encoding]::new($false))
$unsigned = Join-Path $BuildDir 'unsigned.apk'
Run-Tool (Join-Path $toolsDir 'aapt.exe') @('package','-f','-m','-M',$manifestPath,'-S',(Join-Path $projectDir 'app/src/main/res'),'-A',(Join-Path $projectDir 'app/src/main/assets'),'-I',$androidJar,'-J',(Join-Path $BuildDir 'gen'),'-F',$unsigned)
$sourceRoots = @((Join-Path $projectDir 'app/src/main/java'),(Join-Path $BuildDir 'gen'))
if ($IncludeTestHarness) { $sourceRoots += (Join-Path $projectDir 'tests/android') }
$sources = @(Get-ChildItem -LiteralPath $sourceRoots -Filter '*.java' -Recurse | ForEach-Object { '"' + $_.FullName.Replace('\','/') + '"' })
$sourceList = Join-Path $BuildDir 'sources.txt'
[IO.File]::WriteAllLines($sourceList,$sources,[Text.UTF8Encoding]::new($false))
Run-Tool (Join-Path $JavaPath 'bin/javac.exe') @('-J-Duser.language=en','-J-Duser.country=US','-encoding','UTF-8','-source','8','-target','8','-bootclasspath',($androidJar+';'+(Join-Path $toolsDir 'core-lambda-stubs.jar')),'-classpath',($sdkJars -join ';'),'-d',(Join-Path $BuildDir 'classes'),"@$sourceList")
$classesJar = Join-Path $BuildDir 'app-classes.jar'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$classesStream = [IO.File]::Open($classesJar,[IO.FileMode]::Create)
$classesZip = [IO.Compression.ZipArchive]::new($classesStream,[IO.Compression.ZipArchiveMode]::Create)
try { foreach ($classFile in Get-ChildItem -LiteralPath (Join-Path $BuildDir 'classes') -Filter '*.class' -Recurse) { $entryName = [IO.Path]::GetRelativePath((Join-Path $BuildDir 'classes'),$classFile.FullName).Replace('\','/'); [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($classesZip,$classFile.FullName,$entryName) | Out-Null } } finally { $classesZip.Dispose(); $classesStream.Dispose() }
Run-Tool (Join-Path $JavaPath 'bin/java.exe') (@('-cp',(Join-Path $toolsDir 'lib/d8.jar'),'com.android.tools.r8.D8','--min-api','26','--lib',$androidJar,'--output',(Join-Path $BuildDir 'dex'),$classesJar)+$sdkJars)
Add-Type -AssemblyName System.IO.Compression.FileSystem
$apkZip = [IO.Compression.ZipFile]::Open($unsigned,[IO.Compression.ZipArchiveMode]::Update)
try { foreach ($dexFile in Get-ChildItem -LiteralPath (Join-Path $BuildDir 'dex') -Filter '*.dex') { [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($apkZip,$dexFile.FullName,$dexFile.Name,[IO.Compression.CompressionLevel]::Optimal) | Out-Null } } finally { $apkZip.Dispose() }
$aligned = Join-Path $BuildDir 'aligned.apk'
Run-Tool (Join-Path $toolsDir 'zipalign.exe') @('-f','4',$unsigned,$aligned)
$keystore = Join-Path $BuildDir 'demo-debug.keystore'
if (!(Test-Path -LiteralPath $keystore)) { Run-Tool (Join-Path $JavaPath 'bin/keytool.exe') @('-genkeypair','-keystore',$keystore,'-storepass','android','-keypass','android','-alias','androiddebugkey','-keyalg','RSA','-keysize','2048','-validity','10000','-dname','CN=Nearby Todo Demo,O=Local Development,C=CN') }
Run-Tool (Join-Path $JavaPath 'bin/java.exe') @('-jar',(Join-Path $toolsDir 'lib/apksigner.jar'),'sign','--ks',$keystore,'--ks-key-alias','androiddebugkey','--ks-pass','pass:android','--key-pass','pass:android','--out',$OutputApk,$aligned)
Run-Tool (Join-Path $JavaPath 'bin/java.exe') @('-jar',(Join-Path $toolsDir 'lib/apksigner.jar'),'verify','--verbose','--print-certs',$OutputApk)
& (Join-Path $projectDir 'test-rules.ps1') -JavaPath $JavaPath
Write-Output "APK: $OutputApk"

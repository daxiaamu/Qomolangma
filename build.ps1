[CmdletBinding()]
param(
    [string]$AndroidSdk = $env:ANDROID_SDK_ROOT,
    [string]$Platform = 'android-37.0',
    [string]$BuildToolsVersion = '36.0.0',
    [string]$SigningKey,
    [string]$SigningAlias,
    [string]$SigningPasswordFile,
    [string]$DexKitNativeDir,
    [string]$MavenRepository = 'https://repo.maven.apache.org/maven2'
)

$ErrorActionPreference = 'Stop'

if (!$AndroidSdk) {
    $AndroidSdk = $env:ANDROID_HOME
}
if (!$AndroidSdk -and $env:LOCALAPPDATA) {
    $AndroidSdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
}
if (!$AndroidSdk) {
    throw 'Set ANDROID_SDK_ROOT or pass -AndroidSdk.'
}
if ($DexKitNativeDir) {
    $DexKitNativeDir = (Resolve-Path -LiteralPath $DexKitNativeDir).Path
}

$sign = $SigningKey -or $SigningAlias -or $SigningPasswordFile
if ($sign) {
    if (!$SigningKey -or !$SigningAlias -or !$SigningPasswordFile) {
        throw 'Pass all three signing parameters to sign the APK.'
    }
    $SigningKey = (Resolve-Path -LiteralPath $SigningKey).Path
    $SigningPasswordFile = (Resolve-Path -LiteralPath $SigningPasswordFile).Path
}

$androidJar = Join-Path $AndroidSdk "platforms\$Platform\android.jar"
$toolsBin = Join-Path $AndroidSdk "build-tools\$BuildToolsVersion"
if (!(Test-Path -LiteralPath $androidJar -PathType Leaf)) {
    throw "Android platform jar not found at $androidJar"
}
if (!(Test-Path -LiteralPath (Join-Path $toolsBin 'aapt2.exe') -PathType Leaf)) {
    throw "Android build tools not found at $toolsBin"
}

function Invoke-BuildTool {
    param([string]$Tool, [string[]]$Arguments)
    & $Tool @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "$Tool failed with exit code $LASTEXITCODE"
    }
}

function Export-ArchiveEntry {
    param($Archive, [string]$Name, [string]$Destination)
    $entry = $Archive.GetEntry($Name)
    if (!$entry) {
        throw "$Name is missing from the dependency archive"
    }
    $path = Join-Path (Get-Location).Path $Destination
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $path) | Out-Null
    [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $path, $false)
}

$dependencies = [ordered]@{
    api = @('io/github/libxposed/api/102.0.0/api-102.0.0.aar',
        '423484A6E1807E7A423C4B88FCD8176D104318259D91791877FED88FE91479D0')
    service = @('io/github/libxposed/service/102.0.0/service-102.0.0.aar',
        'A665E4AF4638924047F5D5CB610553E15BC2C0EA2CE64A27AFB6DEE257FF014C')
    interface = @('io/github/libxposed/interface/102.0.0/interface-102.0.0.aar',
        '4E0B76D6050BE1D3DC0D35525180AD7D9B60A47FD8D8FE1D18C2BDC840BE9DDB')
    dexkit = @('org/luckypray/dexkit/2.3.0/dexkit-2.3.0.aar',
        '8DF532C4126B58490667F71127DC57AEF62CCF3578D1D17330F2A1CB8836218E')
    flatbuffers = @('com/google/flatbuffers/flatbuffers-java/23.5.26/flatbuffers-java-23.5.26.jar',
        '8D10CAC2EA9878896077BA437D76FDB1B9A07F55A863C560BB8A024B04103F8B')
    kotlin = @('org/jetbrains/kotlin/kotlin-stdlib/1.5.0/kotlin-stdlib-1.5.0.jar',
        '52283996FE4067CD7330288B96AE67ECD463614DC741172C54D9D349AB6A9CD7')
    annotations = @('org/jetbrains/annotations/13.0/annotations-13.0.jar',
        'ACE2A10DC8E2D5FD34925ECAC03E4988B2C0F851650C94B8CEF49BA1BD111478')
}

Push-Location -LiteralPath $PSScriptRoot
try {
    $cache = '.build/dependencies'
    $run = '.build/run-' + [Guid]::NewGuid().ToString('N')
    New-Item -ItemType Directory -Force -Path $cache, "$run/classes", "$run/dex", 'out' | Out-Null
    Copy-Item -LiteralPath $androidJar -Destination "$run/android.jar"

    Add-Type -AssemblyName System.IO.Compression.FileSystem
    foreach ($name in $dependencies.Keys) {
        $artifact, $sha256 = $dependencies[$name]
        $archiveName = Split-Path -Leaf $artifact
        $archive = "$cache/$archiveName"
        if (!(Test-Path -LiteralPath $archive -PathType Leaf)) {
            $url = $MavenRepository.TrimEnd('/') + '/' + $artifact
            Invoke-WebRequest -Uri $url -OutFile "$run/$archiveName"
            if ((Get-FileHash -LiteralPath "$run/$archiveName" -Algorithm SHA256).Hash -ne $sha256) {
                throw "Checksum mismatch for $archiveName"
            }
            Move-Item -LiteralPath "$run/$archiveName" -Destination $archive
        }
        if ((Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash -ne $sha256) {
            throw "Checksum mismatch for cached dependency $archive"
        }
        if ($archiveName.EndsWith('.jar')) {
            Copy-Item -LiteralPath $archive -Destination "$run/$name.jar"
            continue
        }
        $zip = [IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $archive).Path)
        try {
            Export-ArchiveEntry $zip 'classes.jar' "$run/$name.jar"
            if ($name -eq 'dexkit') {
                Export-ArchiveEntry $zip 'proguard.txt' "$run/dexkit.pro"
                foreach ($abi in 'arm64-v8a', 'armeabi-v7a', 'x86', 'x86_64') {
                    $destination = "$run/native/lib/$abi/libdexkit.so"
                    if ($DexKitNativeDir) {
                        New-Item -ItemType Directory -Force -Path (Split-Path -Parent $destination) | Out-Null
                        Copy-Item -LiteralPath (Join-Path $DexKitNativeDir "$abi/libdexkit.so") -Destination $destination
                    } else {
                        Export-ArchiveEntry $zip "jni/$abi/libdexkit.so" $destination
                    }
                }
            }
        } finally {
            $zip.Dispose()
        }
    }

    $sourceDir = 'src/main/java/com/daxiaamu/xposed/qomolangma'
    $javaFiles = (Get-ChildItem -LiteralPath $sourceDir -File -Filter '*.java').FullName
    $classpath = "$run/android.jar;$run/api.jar;$run/service.jar;$run/interface.jar;$run/dexkit.jar;$run/kotlin.jar;$run/annotations.jar"
    Invoke-BuildTool 'javac' (@('--release', '8', '-Xlint:-options', '-encoding', 'UTF-8',
        '-cp', $classpath, '-d', "$run/classes") + $javaFiles)
    Invoke-BuildTool 'jar' @('--create', '--file', "$run/code.jar", '-C', "$run/classes", '.')
    Invoke-BuildTool 'java' @('-cp', (Join-Path $toolsBin 'lib/d8.jar'), 'com.android.tools.r8.R8',
        '--release', '--lib', "$run/android.jar", '--classpath', "$run/api.jar",
        '--classpath', "$run/annotations.jar", '--min-api', '28', '--output', "$run/dex",
        '--pg-conf', 'proguard-rules.pro', '--pg-conf', "$run/dexkit.pro",
        '--pg-map-output', "$run/mapping.txt", "$run/code.jar", "$run/service.jar",
        "$run/interface.jar", "$run/dexkit.jar", "$run/flatbuffers.jar", "$run/kotlin.jar")
    Invoke-BuildTool (Join-Path $toolsBin 'aapt2.exe') @('compile', '--dir', 'src/main/res',
        '-o', "$run/resources.zip")
    Invoke-BuildTool (Join-Path $toolsBin 'aapt2.exe') @('link', '-I', "$run/android.jar",
        '--manifest', 'src/main/AndroidManifest.xml', '-o', "$run/unsigned.apk", "$run/resources.zip")
    Invoke-BuildTool 'jar' @('--update', '--file', "$run/unsigned.apk", '--no-manifest',
        '-C', "$run/dex", 'classes.dex', '-C', 'src/main/resources', 'META-INF/xposed',
        '-C', "$run/native", 'lib', '-C', '.', 'LICENSES')
    Invoke-BuildTool (Join-Path $toolsBin 'zipalign.exe') @('-f', '4', "$run/unsigned.apk", "$run/aligned.apk")

    if ($sign) {
        $apk = 'out/Qomolangma.apk'
        $apksigner = Join-Path $toolsBin 'apksigner.bat'
        Invoke-BuildTool $apksigner @('sign', '--ks', $SigningKey, '--ks-pass', "file:$SigningPasswordFile",
            '--ks-key-alias', $SigningAlias, '--v4-signing-enabled', 'false', '--out', $apk,
            "$run/aligned.apk")
        Invoke-BuildTool $apksigner @('verify', $apk)
    } else {
        $apk = 'out/Qomolangma-unsigned.apk'
        Copy-Item -LiteralPath "$run/aligned.apk" -Destination $apk -Force
    }

    Copy-Item -LiteralPath "$run/mapping.txt" -Destination 'out/mapping.txt' -Force
    Get-FileHash -LiteralPath $apk -Algorithm SHA256
} finally {
    if ($run -and (Test-Path -LiteralPath $run -PathType Container)) {
        $buildRoot = (Resolve-Path -LiteralPath '.build').Path + [IO.Path]::DirectorySeparatorChar
        $runPath = (Resolve-Path -LiteralPath $run).Path
        if ($runPath.StartsWith($buildRoot, [StringComparison]::OrdinalIgnoreCase)) {
            Remove-Item -LiteralPath $runPath -Recurse -Force
        }
    }
    Pop-Location
}

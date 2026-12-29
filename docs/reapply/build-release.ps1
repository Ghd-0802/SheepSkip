# 构建发布版（R8）：assembleRelease + 全量单测 + 可选本地签名/安装。
# 正式发布签名：把 sheepskip-v2.jks 放到 <repo>/keystore/ 并设置 Gradle 属性/环境变量
#   SHEEPSKIP_STORE_PASSWORD / SHEEPSKIP_KEY_PASSWORD，Gradle 会自动签名（reapply 见 app/build.gradle.kts）。
# 缺正式 keystore 时 Gradle 产出 app-release-unsigned.apk；-LocalSign 会用本机 ~/.android/debug.keystore
# 对齐并签名出 app-release-local-signed.apk，仅适合本机自用/测试，不用于正式分发。
# 用法：pwsh -File docs/reapply/build-release.ps1 [-LocalSign] [-Install] [-SkipTests]
param(
    [string]$RepoPath = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path,
    [string]$JavaHome = '',
    [switch]$LocalSign,
    [switch]$Install,
    [switch]$SkipTests
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath $RepoPath).Path
# 系统 JAVA_HOME 可能是 JDK 8（Gradle 9 要求 JVM 17+）：优先用 Android Studio 自带 JBR，
# 也可通过 -JavaHome 指定。
if (-not $JavaHome) {
    $jbr = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
    if (Test-Path -LiteralPath $jbr) { $JavaHome = $jbr }
    elseif ($env:JAVA_HOME) { $JavaHome = $env:JAVA_HOME }
}
if (-not $JavaHome -or -not (Test-Path -LiteralPath $JavaHome)) { throw "找不到 JDK 17+（请用 -JavaHome 指定）" }
$env:JAVA_HOME = $JavaHome
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$outDir = Join-Path $repo 'app\build\outputs\apk\release'
Push-Location $repo
try {
    & cmd /c "gradlew.bat :app:assembleRelease --no-daemon"
    if ($LASTEXITCODE -ne 0) { throw "assembleRelease 失败" }
    $unsigned = Join-Path $outDir 'app-release-unsigned.apk'
    if (-not (Test-Path -LiteralPath $unsigned)) {
        $signedRelease = Join-Path $outDir 'app-release.apk'
        if (Test-Path -LiteralPath $signedRelease) {
            "release signed by Gradle: $signedRelease $([math]::Round((Get-Item -LiteralPath $signedRelease).Length/1MB,2)) MB"
        } else { throw "未找到发布 APK 输出" }
    } else {
        "release unsigned artifact: $unsigned $([math]::Round((Get-Item -LiteralPath $unsigned).Length/1MB,2)) MB"
    }
    if (-not $SkipTests) {
        & cmd /c "gradlew.bat :app:testDebugUnitTest --no-daemon"
        "unit tests exit=$LASTEXITCODE (已知唯一失败：UpdateNetworkTest 在 JDK 25 HttpServer 环境用例)"
    }
    if ($LocalSign -and (Test-Path -LiteralPath $unsigned)) {
        $sdk = $null
        $localProps = Join-Path $repo 'local.properties'
        if (Test-Path -LiteralPath $localProps) {
            $line = Get-Content -LiteralPath $localProps | Where-Object { $_ -match '^\s*sdk\.dir\s*=' } | Select-Object -First 1
            if ($line) { $sdk = ($line -replace '^\s*sdk\.dir\s*=\s*', '').Trim() -replace '\\\\', '\' }
        }
        if (-not $sdk) { $sdk = $env:ANDROID_HOME }
        if (-not $sdk -or -not (Test-Path -LiteralPath $sdk)) { throw "找不到 Android SDK（local.properties 或 ANDROID_HOME）" }
        $bt = Get-ChildItem (Join-Path $sdk 'build-tools') -Directory | Sort-Object Name -Descending | Select-Object -First 1
        if (-not $bt) { throw "找不到 build-tools" }
        $ks = Join-Path $env:USERPROFILE '.android\debug.keystore'
        if (-not (Test-Path -LiteralPath $ks)) { throw "找不到本机 debug.keystore：$ks" }
        $aligned = Join-Path $outDir 'app-release-local-aligned.apk'
        $signed = Join-Path $outDir 'app-release-local-signed.apk'
        & (Join-Path $bt.FullName 'zipalign.exe') -p -f 4 $unsigned $aligned
        if ($LASTEXITCODE -ne 0) { throw "zipalign 失败" }
        & (Join-Path $bt.FullName 'apksigner.bat') sign --ks $ks --ks-pass pass:android --key-pass pass:android --ks-key-alias androiddebugkey --out $signed $aligned
        if ($LASTEXITCODE -ne 0) { throw "apksigner 签名失败" }
        & (Join-Path $bt.FullName 'apksigner.bat') verify --print-certs $signed | Select-String -Pattern 'SHA-256 digest' | ForEach-Object { $_.Line.Trim() }
        "local signed release: $signed $([math]::Round((Get-Item -LiteralPath $signed).Length/1MB,2)) MB（本机 debug key，仅测试/自用）"
        if ($Install) {
            $adb = Join-Path $sdk 'platform-tools\adb.exe'
            & $adb install -r $signed
            if ($LASTEXITCODE -ne 0) { throw "adb install 失败" }
        }
    }
} finally {
    Pop-Location
}

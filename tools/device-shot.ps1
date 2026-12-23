# 构建 -> 安装 -> 启动 -> 截图。用于快速查看界面实际效果。
#
#   .\tools\device-shot.ps1                    # java debug，默认输出到临时目录
#   .\tools\device-shot.ps1 -SkipBuild         # 跳过构建，直接装已有的包
#   .\tools\device-shot.ps1 -Flavor java -Out .\shot.png
#
param(
    [string]$Flavor = "java",
    [string]$Out = "$env:TEMP\koreplay-shot.png",
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
if (-not (Test-Path $adb)) { throw "找不到 adb: $adb" }

$appId = "com.koreplay.mobile.debug"
$activity = "com.github.tvbox.osc.mobile.MainActivity"

if (-not $SkipBuild) {
    $env:JAVA_HOME = "C:\Users\wang\.jdks\jbr-17.0.14"
    & (Join-Path $root "gradlew.bat") ":app-mobile:assemble$($Flavor.Substring(0,1).ToUpper())$($Flavor.Substring(1))Debug" --console=plain
    if ($LASTEXITCODE -ne 0) { throw "构建失败" }
}

$apk = Join-Path $root "app-mobile\build\outputs\apk\$Flavor\debug\Koreplay_Mobile_debug-$Flavor.apk"
& $adb install -r $apk | Select-Object -Last 1

& $adb shell am force-stop $appId
& $adb shell am start -n "$appId/$activity"
Start-Sleep -Seconds 5
& $adb shell cmd statusbar collapse | Out-Null
Start-Sleep -Seconds 1

# PowerShell 的 > 会按 UTF-16 写，破坏 PNG，必须走 cmd
cmd /c "`"$adb`" exec-out screencap -p > `"$Out`""
Write-Output "截图: $Out"
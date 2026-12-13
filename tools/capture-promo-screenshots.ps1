param([Parameter(Mandatory=$true)][string]$ViewerSerial)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$adb = if ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME 'platform-tools/adb.exe' } else { Join-Path $env:LOCALAPPDATA 'Android/Sdk/platform-tools/adb.exe' }
function Invoke-Adb { & $adb -s $ViewerSerial @args; if ($LASTEXITCODE -ne 0) { throw 'ADB command failed' } }
Push-Location $root
try {
    & ./gradlew.bat :app:assembleDebugAndroidTest --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Test APK build failed' }
    Invoke-Adb shell mkdir -p /sdcard/Android/data/com.dualview.camera/files/promo-scenes
    Invoke-Adb shell run-as com.dualview.camera mkdir -p files/promo-scenes
    foreach ($file in @('campsite-tents.png', 'campsite-entrance.png')) {
        Invoke-Adb push "docs/media/$file" "/sdcard/Android/data/com.dualview.camera/files/promo-scenes/$file"
        Invoke-Adb shell run-as com.dualview.camera cp "/sdcard/Android/data/com.dualview.camera/files/promo-scenes/$file" "files/promo-scenes/$file"
    }
    Invoke-Adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
    $result = Invoke-Adb shell am instrument -w -e class com.dualview.camera.PromotionScreenshotTest -e promo true -e sceneDir /data/user/0/com.dualview.camera/files/promo-scenes com.dualview.camera.test/androidx.test.runner.AndroidJUnitRunner
    $result | Write-Output
    if (($result -join "`n") -notmatch 'OK \(1 test\)') { throw 'Screenshot fixture failed' }
    foreach ($file in @('dashboard-campsite-demo.png', 'fullscreen-campsite-demo.png', 'developer-info.png')) {
        Invoke-Adb pull "/sdcard/Android/data/com.dualview.camera/files/promo-screenshots/$file" "docs/media/$file"
    }
} finally {
    foreach ($file in @('campsite-tents.png', 'campsite-entrance.png')) {
        & $adb -s $ViewerSerial shell rm -f "/sdcard/Android/data/com.dualview.camera/files/promo-scenes/$file"
        & $adb -s $ViewerSerial shell run-as com.dualview.camera rm -f "files/promo-scenes/$file"
    }
    foreach ($file in @('dashboard-campsite-demo.png', 'fullscreen-campsite-demo.png', 'developer-info.png')) {
        & $adb -s $ViewerSerial shell rm -f "/sdcard/Android/data/com.dualview.camera/files/promo-screenshots/$file"
    }
    & $adb -s $ViewerSerial uninstall com.dualview.camera.test
    & $adb -s $ViewerSerial shell am start -n com.dualview.camera/.MainActivity
    Pop-Location
}

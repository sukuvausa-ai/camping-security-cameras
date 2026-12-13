param(
    [Parameter(Mandatory)][string]$ViewerSerial,
    [Parameter(Mandatory)][string]$CameraSerial,
    [string]$AdbPath = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
)
# Requires the two phones to be paired and their Viewer / Camera roles selected.
$ErrorActionPreference = 'Stop'
function Invoke-Phone([string]$Serial, [string[]]$Arguments) {
    $taskResult = & $AdbPath -s $Serial @Arguments
    if ($LASTEXITCODE -ne 0) { throw "ADB command failed on $Serial" }
    return $taskResult
}
function Read-Viewer {
    Invoke-Phone $ViewerSerial @('shell','uiautomator','dump','/sdcard/dualview-window.xml') | Out-Null
    return [xml]((Invoke-Phone $ViewerSerial @('shell','cat','/sdcard/dualview-window.xml')) -join "`n")
}
function Wait-Mode([string]$Mode) {
    for ($taskAttempt = 0; $taskAttempt -lt 8; $taskAttempt++) {
        $taskUi = Read-Viewer
        if ($taskUi.SelectNodes('//node[@package="com.dualview.camera"]') | Where-Object { $_.text -eq "● LIVE · $Mode" }) { return }
        Start-Sleep -Milliseconds 400
    }
    throw "Live $Mode preview did not appear."
}
function Tap-Control([string]$Label) {
    $taskUi = Read-Viewer
    $taskButton = $taskUi.SelectNodes('//node[@package="com.dualview.camera" and @class="android.widget.Button"]') |
        Where-Object { $_.text -eq $Label } | Select-Object -First 1
    if ($null -eq $taskButton) { throw "Control not found: $Label" }
    $taskNumbers = [regex]::Matches($taskButton.bounds, '\d+') | ForEach-Object { [int]$_.Value }
    Invoke-Phone $ViewerSerial @('shell','input','tap', "$([int](($taskNumbers[0]+$taskNumbers[2])/2))", "$([int](($taskNumbers[1]+$taskNumbers[3])/2))") | Out-Null
}
function Assert-Cameras([string[]]$Expected) {
    $taskDump = (Invoke-Phone $CameraSerial @('shell','dumpsys','media.camera')) -join "`n"
    $taskGlobal = ($taskDump -split '== Camera service events')[0]
    $taskClients = @([regex]::Matches($taskGlobal, '\(Camera ID: ([^,]+),[^\r\n]+Client Package Name: com\.dualview\.camera,') | ForEach-Object { $_.Groups[1].Value } | Sort-Object)
    if (($taskClients -join ',') -ne (($Expected | Sort-Object) -join ',')) { throw "Unexpected active source cameras: $($taskClients -join ',')" }
}

foreach ($taskSerial in @($CameraSerial,$ViewerSerial)) {
    Invoke-Phone $taskSerial @('shell','input','keyevent','KEYCODE_WAKEUP') | Out-Null
    Invoke-Phone $taskSerial @('shell','am','start','--user','0','-n','com.dualview.camera/.MainActivity') | Out-Null
}
Start-Sleep -Milliseconds 1200
$taskUi = Read-Viewer
if ($taskUi.SelectNodes('//node[@text="Single view"]')) { Tap-Control 'Single view'; Start-Sleep -Milliseconds 1000 }
$taskUi = Read-Viewer
if ($taskUi.SelectNodes('//node[@text="● LIVE · Front"]')) { Tap-Control 'Switch camera' }
Wait-Mode 'Rear'; Assert-Cameras @('0')
Tap-Control 'Switch camera'; Wait-Mode 'Front'; Assert-Cameras @('1')
Tap-Control 'Both views'; Wait-Mode 'Both cameras'; Assert-Cameras @('0','1')
Tap-Control 'Single view'; Wait-Mode 'Front'; Assert-Cameras @('1')
Tap-Control 'Switch camera'; Wait-Mode 'Rear'; Assert-Cameras @('0')
Write-Output 'PASS: rear, front, both, and single-view controls matched the actual cameras open on the source.'
Invoke-Phone $CameraSerial @('shell','input','keyevent','KEYCODE_HOME') | Out-Null
Invoke-Phone $CameraSerial @('shell','input','keyevent','KEYCODE_SLEEP') | Out-Null
Start-Sleep -Milliseconds 3000
Wait-Mode 'Rear'
Write-Output 'PASS: named rear-camera preview remained live while the camera phone was in the background with its screen locked.'
foreach ($taskSerial in @($CameraSerial,$ViewerSerial)) {
    Invoke-Phone $taskSerial @('shell','rm','-f','/sdcard/dualview-window.xml') | Out-Null
}

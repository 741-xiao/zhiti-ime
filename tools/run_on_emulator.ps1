# For a fresh, disposable Android 10+ emulator only.
param([Parameter(Mandatory)][ValidatePattern('^emulator-[0-9]+$')][string]$Serial,
      [string]$SdkRoot=$env:ANDROID_HOME)
$ErrorActionPreference='Stop'
$adb=Join-Path $SdkRoot 'platform-tools\adb.exe'
$project=Split-Path -Parent $PSScriptRoot
function Invoke-EmulatorCommand {
    & $adb -s $Serial @args
    if($LASTEXITCODE -ne 0){throw "adb failed ($LASTEXITCODE)"}
}
if ((Invoke-EmulatorCommand shell getprop ro.kernel.qemu).Trim() -ne '1') {throw 'Use a disposable emulator only.'}
if ((Invoke-EmulatorCommand shell getprop sys.boot_completed).Trim() -ne '1') {throw 'Wait for Android to finish booting.'}
Invoke-EmulatorCommand install --no-streaming -t -r "$project\app\build\outputs\apk\debug\app-debug.apk"
Invoke-EmulatorCommand install --no-streaming -t -r "$project\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk"
Invoke-EmulatorCommand shell settings put secure show_ime_with_hard_keyboard 1
Invoke-EmulatorCommand shell input keyevent 82
Invoke-EmulatorCommand shell ime enable cn.xstudy.ime/.Keyboard
Invoke-EmulatorCommand shell ime set cn.xstudy.ime/.Keyboard
Invoke-EmulatorCommand shell svc wifi disable
Invoke-EmulatorCommand shell svc data disable
$check=Invoke-EmulatorCommand shell am instrument -w cn.xstudy.ime.test/cn.xstudy.ime.ImeCheck
$check
if(($check -join [Environment]::NewLine) -notmatch '(?m)^PASS\s*$'){throw 'IME test did not pass'}
Invoke-EmulatorCommand shell dumpsys meminfo cn.xstudy.ime
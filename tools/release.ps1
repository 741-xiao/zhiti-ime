# Run in PowerShell 7 on Windows after :app:assembleRelease.
param([string]$SdkRoot=$env:ANDROID_HOME)
$ErrorActionPreference='Stop'
if (!$SdkRoot) { $SdkRoot="$HOME\Android\sdk" }
$base=Split-Path -Parent $PSScriptRoot
$unsigned=Join-Path $base 'app\build\outputs\apk\release\app-release-unsigned.apk'
if (!(Test-Path $unsigned)) {throw 'Build assembleRelease first.'}
$bin=Join-Path $SdkRoot 'build-tools\35.0.0'
$dir=Join-Path $HOME '.android\zhiti-signing'
$cert=Join-Path $dir 'release.p12'
$secret=Join-Path $dir 'password.dpapi'
$dist=Join-Path $base 'dist'
New-Item -ItemType Directory -Force -Path $dir,$dist | Out-Null
$apk=Join-Path $dist 'ZhiTi-1.0.apk'
try {
    if (!(Test-Path $cert) -and !(Test-Path $secret)) {
        $env:ZHITI_KEY_PASS=[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
        ConvertTo-SecureString $env:ZHITI_KEY_PASS -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -LiteralPath $secret
        & keytool.exe -genkeypair -keystore $cert -alias zhiti -keyalg RSA -keysize 3072 -storetype PKCS12 -validity 12000 -storepass:env ZHITI_KEY_PASS -keypass:env ZHITI_KEY_PASS -dname 'CN=ZhiTi Local'
        if ($LASTEXITCODE -ne 0){throw 'Key generation failed'}
    }
    if (!(Test-Path $cert) -or !(Test-Path $secret)) {throw 'Incomplete signing material. Restore backup first.'}
    $secure=Get-Content -LiteralPath $secret | ConvertTo-SecureString
    $env:ZHITI_KEY_PASS=[Net.NetworkCredential]::new('local',$secure).Password
    & "$bin\apksigner.bat" sign --ks $cert --ks-key-alias zhiti --ks-pass env:ZHITI_KEY_PASS --v4-signing-enabled false --out $apk $unsigned
    if($LASTEXITCODE -ne 0){throw 'Signing failed'}
    & "$bin\apksigner.bat" verify --verbose --print-certs $apk
    if($LASTEXITCODE -ne 0){throw 'Verification failed'}
    & "$bin\zipalign.exe" -c 4 $apk
    if($LASTEXITCODE -ne 0){throw 'Alignment check failed'}
    (Get-FileHash $apk -Algorithm SHA256).Hash | Set-Content -LiteralPath "$apk.sha256" -Encoding ascii
} finally { $env:ZHITI_KEY_PASS=$null }
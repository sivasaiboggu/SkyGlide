# Run only in the disposable build job, after the unsigned installer smoke tests.
# Never import a root or change the verification policy for production updates.
$ErrorActionPreference = 'Stop'
$dist = (Resolve-Path "$PSScriptRoot\..\dist").Path
$out = Join-Path $dist development
New-Item -ItemType Directory -Path $out | Out-Null
$compiler = (Get-Command ISCC.exe -ErrorAction SilentlyContinue).Source
if (!$compiler) { $compiler = Join-Path ([Environment]::GetFolderPath('ProgramFilesX86')) 'Inno Setup 6\ISCC.exe' }
$sdk = Join-Path ([Environment]::GetFolderPath('ProgramFilesX86')) 'Windows Kits\10\bin\*\x64\signtool.exe'
$tool = (Get-ChildItem $sdk | Sort-Object FullName -Descending | Select-Object -First 1).FullName
if (!$tool -or !(Test-Path $compiler)) { throw 'Install the Windows SDK and Inno Setup 6.' }

function Add-TestSignature([string]$File) {
    & $tool sign /fd SHA256 /sha1 $cert.Thumbprint /s My $File
    if ($LASTEXITCODE) { throw "Could not sign $File" }
    $s = Get-AuthenticodeSignature -LiteralPath $File
    if ($s.SignerCertificate.Thumbprint -ne $cert.Thumbprint -or $s.Status -notin 'NotTrusted','UnknownError','Valid') {
        throw "Unexpected signature on $File"
    }
}
$cert = New-SelfSignedCertificate -Type CodeSigningCert -Subject 'CN=SkyGlide Development Test Only' -KeyExportPolicy NonExportable -KeyAlgorithm RSA -KeyLength 3072 -HashAlgorithm SHA256 -CertStoreLocation Cert:\CurrentUser\My -NotAfter (Get-Date).AddDays(30)
try {
    Export-Certificate -Cert $cert -FilePath "$out\SkyGlide-Test.cer" | Out-Null
    foreach ($file in 'SkyGlide.exe','SkyAccount.exe','SkyNotes.exe','SkyVoice.dll') {
        Add-TestSignature "$dist\Windows\$file"
    }
    $name = 'SkyGlide-Setup-x64-development-signed'
    & $compiler /Qp "/O$out" "/F$name" "$PSScriptRoot\setup.iss"
    if ($LASTEXITCODE) { throw 'Test installer compilation failed.' }
    Add-TestSignature "$out\$name.exe"
    (Get-FileHash "$out\$name.exe").Hash.ToLower() + "  $name.exe" | Set-Content "$out\$name.exe.sha256" -Encoding ascii
} finally {
    Remove-Item "Cert:\CurrentUser\My\$($cert.Thumbprint)" -DeleteKey -Force
}

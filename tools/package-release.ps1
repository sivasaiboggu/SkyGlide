# Use a clean, freshly built checkout on a trusted Windows signing host.
[CmdletBinding(DefaultParameterSetName='Release')]
param(
    [Parameter(Mandatory,ParameterSetName='Release')]
    [ValidatePattern('^[a-fA-F0-9]{40}$')][string]$Thumbprint,
    [Parameter(Mandatory,ParameterSetName='Release')][string]$Store,
    [Parameter(Mandatory,ParameterSetName='Release')][string]$KeyAlias,
    [Parameter(Mandatory,ParameterSetName='Release')]
    [ValidatePattern('^[a-fA-F0-9]{64}$')][string]$AndroidPin,
    [Parameter(ParameterSetName='Release')][switch]$CheckOnly,
    [Parameter(Mandatory,ParameterSetName='Test')][switch]$SelfTest
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/..").Path
$destination = "$root/dist/0.12.0"
$names = 'SkyGlide-Setup-x64.exe','SkyGlide.apk'

function Write-ReleaseManifest([string]$Folder) {
    $lines = foreach ($name in $names) {
        $file = Get-Item -LiteralPath "$Folder/$name"
        if (!$file.Length) { throw "Empty package $name" }
        (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant() + "  $name"
    }
    $lines | Set-Content -LiteralPath "$Folder/SHA256SUMS.txt" -Encoding ascii
}

function Assert-AndroidPublisher([string]$CertificatePath, [string]$Expected) {
    $actual = (Get-FileHash -LiteralPath $CertificatePath -Algorithm SHA256).Hash
    if ($actual -ine $Expected) { throw 'Unexpected Android publisher certificate.' }
}

# Validate both signing identities before signing either package. Export
# only the public certificate. Never place a keystore in a build artifact.
function Test-ReleaseIdentities([string]$Folder) {
    $cert = Get-Item -LiteralPath "Cert:\CurrentUser\My\$Thumbprint"
    $now = Get-Date
    if (!$cert.HasPrivateKey -or $cert.NotBefore -gt $now -or $cert.NotAfter -le $now -or
        !($cert.Extensions | Where-Object { $_ -is [System.Security.Cryptography.X509Certificates.X509EnhancedKeyUsageExtension] -and
            $_.EnhancedKeyUsages.Value -contains '1.3.6.1.5.5.7.3.3' })) {
        throw 'A current Windows code-signing certificate and its private key are required.'
    }
    if (!(Test-Path -LiteralPath $Store -PathType Leaf) -or !$env:SKY_STORE_PASS -or !$env:SKY_KEY_PASS) {
        throw 'Missing Android signing store or password environment variables.'
    }
    $public = Join-Path $Folder 'publisher.der'
    try {
        & keytool -exportcert -keystore $Store -alias $KeyAlias -storepass:env SKY_STORE_PASS -file $public
        if ($LASTEXITCODE) { throw 'Could not read the Android signing certificate.' }
        Assert-AndroidPublisher $public $AndroidPin
    } finally {
        if (Test-Path -LiteralPath $public) { Remove-Item -LiteralPath $public -Force }
    }
}

$stage = Join-Path "$root/dist" ([guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $stage | Out-Null
try {
    if ($SelfTest) {
        foreach ($name in $names) { [IO.File]::WriteAllText("$stage/$name",'abc') }
        Assert-AndroidPublisher "$stage/$($names[0])" 'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad'
        $rejected = $false
        try { Assert-AndroidPublisher "$stage/$($names[0])" ('0' * 64) }
        catch { $rejected = $_.Exception.Message -eq 'Unexpected Android publisher certificate.' }
        if (!$rejected) { throw 'Unexpected Android certificate was accepted.' }
        Write-ReleaseManifest $stage
        $lines = @(Get-Content "$stage/SHA256SUMS.txt")
        if ($lines.Count -ne 2 -or $lines[0] -cne 'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad  SkyGlide-Setup-x64.exe') {
            throw 'Invalid release manifest.'
        }
        return
    }
    Test-ReleaseIdentities $stage
    if ($CheckOnly) {
        Write-Output 'Publisher identity checks passed. No packages were signed.'
        return
    }
    if (Test-Path -LiteralPath $destination) { throw 'Release directory already exists.' }
    $apk = @(Get-ChildItem "$root/android/build/outputs/apk/release/*-unsigned.apk" -File)
    if ($apk.Count -ne 1) { throw 'Build exactly one unsigned Android release.' }
    $tool = "$env:ANDROID_HOME/build-tools/35.0.0/apksigner.bat"
    try {
        python "$root/android/sign.py" $apk[0].FullName --tool $tool --store $Store --alias $KeyAlias --fingerprint $AndroidPin --out "$stage/SkyGlide.apk"
        if ($LASTEXITCODE) { throw 'Android signing failed.' }
    } finally {
        # Do not pass Android passwords to the Windows compiler or signer.
        $env:SKY_STORE_PASS = $null
        $env:SKY_KEY_PASS = $null
    }
    & "$root/desktop_agent/build.ps1"
    & "$root/windows/installer.ps1" -Thumbprint $Thumbprint
    Copy-Item -LiteralPath "$root/dist/SkyGlide-Setup-x64.exe" -Destination $stage
    & "$root/windows/verify.ps1" -Path "$stage/SkyGlide-Setup-x64.exe" -Thumbprint $Thumbprint
    Write-ReleaseManifest $stage
    [IO.Directory]::Move($stage, $destination)
    Write-Output "Signed files prepared for review in $destination"
} finally {
    if (!$SelfTest) {
        $env:SKY_STORE_PASS = $null
        $env:SKY_KEY_PASS = $null
    }
    if (Test-Path -LiteralPath $stage) { Remove-Item -LiteralPath $stage -Recurse -Force }
}

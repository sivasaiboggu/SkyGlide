# Run against a fresh Windows package built from this checkout.
[CmdletBinding(DefaultParameterSetName='Signed')]
param(
    [Parameter(Mandatory,ParameterSetName='Signed')]
    [ValidatePattern('^[a-fA-F0-9]{40}$')] [string]$Thumbprint,
    [Parameter(Mandatory,ParameterSetName='Preview')] [switch]$UnsignedPreview
)
$ErrorActionPreference = 'Stop'
$dist = Join-Path $PSScriptRoot '..\dist'
$iscc = Get-Command ISCC.exe -ErrorAction SilentlyContinue
if ($iscc) {
    $compiler = $iscc.Source
} else {
    $compiler = Join-Path ([Environment]::GetFolderPath('ProgramFilesX86')) 'Inno Setup 6\ISCC.exe'
}
if (!(Test-Path $compiler)) { throw 'Install Inno Setup 6 first.' }

function Set-SkyGlideSignature([string]$Path) {
    $cert = Get-Item "Cert:\CurrentUser\My\$Thumbprint"
    if (!$cert.HasPrivateKey) { throw 'The signing key is unavailable.' }
    $result = Set-AuthenticodeSignature -FilePath $Path -Certificate $cert -HashAlgorithm SHA256 -TimestampServer 'http://timestamp.digicert.com'
    if ($result.Status -ne 'Valid' -or !$result.TimeStamperCertificate) { throw "Signing failed for $Path" }
    & "$PSScriptRoot\verify.ps1" -Path $Path -Thumbprint $Thumbprint
}

if ($UnsignedPreview) {
    & $compiler /Qp "$PSScriptRoot\setup.iss"
} else {
    & "$PSScriptRoot\publisher.ps1" -Thumbprint $Thumbprint
    # Rebuild with the independent release identity and stable version.
    Push-Location "$PSScriptRoot\account"
    try {
        go build -trimpath -buildvcs=false -ldflags "-s -w -X main.productionPin=$Thumbprint -X main.installedTag=v0.12.0" -o "$dist\Windows\SkyAccount.exe" .
        if ($LASTEXITCODE) { throw 'Could not embed the production update policy.' }
    } finally { Pop-Location }
    Set-SkyGlideSignature "$dist\Windows\SkyNotes.exe"
    Set-SkyGlideSignature "$dist\Windows\SkyVoice.dll"
    Set-SkyGlideSignature "$dist\Windows\SkyGlide.exe"
    Set-SkyGlideSignature "$dist\Windows\SkyAccount.exe"
    & $compiler /Qp /DSkyGlideProduction=1 "$PSScriptRoot\setup.iss"
}
if ($LASTEXITCODE -ne 0) { throw 'Inno Setup compilation failed.' }
$setup = Join-Path $dist 'SkyGlide-Setup-x64.exe'
$expected = if ($UnsignedPreview) { '0.12.0-rc.44' } else { '0.12.0' }
$version = [Diagnostics.FileVersionInfo]::GetVersionInfo($setup).ProductVersion.Trim()
if ($version -cne $expected) { throw "Incorrect installer version '$version', expected '$expected'." }
if ($UnsignedPreview) {
    Move-Item $setup "$dist\SkyGlide-Setup-x64-unsigned.exe" -Force
} else {
    Set-SkyGlideSignature $setup
}

# Supply a publisher thumbprint obtained independently from the download.
param(
    [Parameter(Mandatory)] [string]$Path,
    [Parameter(Mandatory)] [ValidatePattern('^[a-fA-F0-9]{40}$')] [string]$Thumbprint
)
$ErrorActionPreference = 'Stop'
$signature = Get-AuthenticodeSignature -LiteralPath $Path
if ($signature.Status -ne 'Valid' -or !$signature.TimeStamperCertificate -or
    !($signature.SignerCertificate.Extensions | Where-Object {
        $_ -is [System.Security.Cryptography.X509Certificates.X509EnhancedKeyUsageExtension] -and
        $_.EnhancedKeyUsages.Value -contains '1.3.6.1.5.5.7.3.3' }) -or
    $signature.SignerCertificate.Thumbprint -ne $Thumbprint) {
    throw 'The file is unsigned, untrusted, changed or from another publisher.'
}
Write-Output 'Valid Authenticode signature from the expected publisher.'

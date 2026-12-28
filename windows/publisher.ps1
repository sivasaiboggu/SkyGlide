# Read-only production preflight. The signing key stays in the Windows store.
[CmdletBinding()]
param([Parameter(Mandatory)][ValidatePattern('^[a-fA-F0-9]{40}$')][string]$Thumbprint)
$ErrorActionPreference = 'Stop'
if (!(Test-Path -LiteralPath "Cert:\CurrentUser\My\$Thumbprint")) {
    throw 'No matching signing identity in the current user store.'
}
$certificate = Get-Item -LiteralPath "Cert:\CurrentUser\My\$Thumbprint"
$usage = '1.3.6.1.5.5.7.3.3'
if (!$certificate.HasPrivateKey -or $certificate.Subject -eq $certificate.Issuer -or
    $certificate.Thumbprint -ine $Thumbprint -or
    !($certificate.Extensions | Where-Object {
        $_ -is [System.Security.Cryptography.X509Certificates.X509EnhancedKeyUsageExtension] -and
        $_.EnhancedKeyUsages.Value -contains $usage })) {
    throw 'Expected a non-self-signed code signing certificate with an available key.'
}
$chain = [System.Security.Cryptography.X509Certificates.X509Chain]::new()
try {
    $chain.ChainPolicy.RevocationMode = 'Online'
    $chain.ChainPolicy.RevocationFlag = 'ExcludeRoot'
    $chain.ChainPolicy.VerificationFlags = 'NoFlag'
    $chain.ChainPolicy.UrlRetrievalTimeout = [TimeSpan]::FromSeconds(20)
    [void]$chain.ChainPolicy.ApplicationPolicy.Add([System.Security.Cryptography.Oid]::new($usage))
    if (!$chain.Build($certificate)) { throw 'Publisher trust, validity or revocation could not be verified.' }
} finally { $chain.Dispose() }
Write-Output 'Publisher preflight passed on this host. No files signed.'

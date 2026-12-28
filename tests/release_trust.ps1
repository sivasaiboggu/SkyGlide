# Synthetic decision tests only. No signing or modifications to certificate stores.
$ErrorActionPreference = 'Stop'
$pin = '1' * 40
$missing = $false
try { & "$PSScriptRoot/../windows/publisher.ps1" -Thumbprint ('0' * 40) }
catch { $missing = $_.Exception.Message -eq 'No matching signing identity in the current user store.' }
if (!$missing) { throw 'Missing publisher not rejected.' }

function Get-AuthenticodeSignature([string]$LiteralPath) {
    $oids = [System.Security.Cryptography.OidCollection]::new()
    [void]$oids.Add([System.Security.Cryptography.Oid]::new($usage))
    $eku = [System.Security.Cryptography.X509Certificates.X509EnhancedKeyUsageExtension]::new($oids,$true)
    return [pscustomobject]@{
        Status = $status
        TimeStamperCertificate = $stamped
        SignerCertificate = [pscustomobject]@{ Thumbprint = $signer; Extensions = @($eku) }
    }
}
foreach ($case in 'valid','missingTimestamp','wrongPublisher','wrongUsage','badTrust') {
    $status = if ($case -eq 'badTrust') {'NotTrusted'} else {'Valid'}
    $signer = if ($case -eq 'wrongPublisher') {'a' * 40} else {$pin}
    $usage = if ($case -eq 'wrongUsage') {'1.3.6.1.5.5.7.3.1'} else {'1.3.6.1.5.5.7.3.3'}
    $stamped = $case -ne 'missingTimestamp'
    $ok = $true
    try { $null = & "$PSScriptRoot/../windows/verify.ps1" -Path 'fixture.exe' -Thumbprint $pin }
    catch {
        if ($_.Exception.Message -notlike 'The file is unsigned*') { throw }
        $ok = $false
    }
    if ($ok -ne ($case -eq 'valid')) { throw "Unexpected verification result for $case" }
}
Write-Output 'PASS missing publisher and five simulated signature decisions'

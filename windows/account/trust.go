package main

import (
	"context"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"time"
)

// Set only by the production installer build. Never derive the publisher
// from release metadata, the candidate, or a credential stored by the user.
var productionPin string

const stableSetup = "SkyGlide-Setup-x64.exe"

func eligible(tag string, prerelease bool, asset releaseAsset) bool {
	if productionPin == "" {
		return true
	}
	return regexp.MustCompile("^[a-fA-F0-9]{40}$").MatchString(productionPin) &&
		!prerelease && releasePattern.MatchString(tag) && !strings.Contains(tag, "-") &&
		asset.Name == stableSetup
}

// No script or installer from the download is executed. Use the same checks
// as the opt-in installer, including the signed ProductVersion.
func trustedStage(tag string, asset releaseAsset) bool {
	if productionPin == "" {
		return true
	}
	if runtime.GOOS != "windows" || !eligible(tag, false, asset) {
		return false
	}
	root, err := os.UserCacheDir()
	if err != nil {
		return false
	}
	setup := filepath.Join(root, "SkyGlide", "Updates", tag+"-"+asset.Name)
	script := `$ErrorActionPreference='Stop'
    $s=Get-AuthenticodeSignature -LiteralPath $env:SKY_CANDIDATE
    if ($s.Status -ne 'Valid' -or !$s.TimeStamperCertificate -or
        $s.SignerCertificate.Thumbprint -ine $env:SKY_EXPECTED -or
        !($s.SignerCertificate.Extensions | Where-Object {
            $_ -is [System.Security.Cryptography.X509Certificates.X509EnhancedKeyUsageExtension] -and
            $_.EnhancedKeyUsages.Value -contains '1.3.6.1.5.5.7.3.3' }) -or
        [Diagnostics.FileVersionInfo]::GetVersionInfo($env:SKY_CANDIDATE).ProductVersion.Trim() -cne $env:SKY_VERSION) {exit 1}
    exit 0`
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	shell := filepath.Join(os.Getenv("SystemRoot"), "System32", "WindowsPowerShell", "v1.0", "powershell.exe")
	if !filepath.IsAbs(shell) {
		return false
	}
	cmd := exec.CommandContext(ctx, shell, "-NoProfile", "-NonInteractive", "-Command", script)
	cmd.Env = append(os.Environ(), "SKY_CANDIDATE="+setup, "SKY_EXPECTED="+productionPin, "SKY_VERSION="+tag[1:])
	return cmd.Run() == nil && matches(setup, strings.TrimPrefix(asset.Digest, "sha256:"), 100<<20)
}

# Run a previously provisioned Linux environment on the same PC, in the foreground.
# No package installation, shell evaluation, privileged access or port proxy.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidatePattern('^/[A-Za-z0-9._/-]+$')][string]$LinuxDirectory,
    [ValidatePattern('^[a-zA-Z0-9][a-zA-Z0-9._-]*$')][string]$Distribution = 'Ubuntu',
    [switch]$Original
)
$ErrorActionPreference = 'Stop'
if ($LinuxDirectory -match '(^|/)\.\.(/|$)') { throw 'Use an absolute Linux path without parent directory components.' }
$wsl = Join-Path $env:SystemRoot 'System32\wsl.exe'
if (!(Test-Path -LiteralPath $wsl)) { throw 'WSL is unavailable. See docs/RC36.md for supported voice servers.' }
$base = @('--distribution', $Distribution, '--cd', $LinuxDirectory, '--exec')
foreach ($file in @('liquidlilly/server.py', 'web/call.js', '.venv/bin/python')) {
    & $wsl @base /usr/bin/test -f $file
    if ($LASTEXITCODE -ne 0) { throw "Missing $file in the selected distribution. Complete setup in Linux first." }
}
$revision = & $wsl @base /usr/bin/git rev-parse HEAD
if ($LASTEXITCODE -ne 0 -or $revision -ne '15d5376b6cfed5b052c5966864ac3d741e02a299') {
    throw 'Use the reviewed LiquidLilly revision in docs/RC36.md.'
}
& $wsl @base /usr/bin/git diff --quiet HEAD --
if ($LASTEXITCODE -ne 0) { throw 'Tracked files changed. Review your server checkout before running it.' }
$launch = @('.venv/bin/python', '-m', 'liquidlilly', '--port', '8765')
if (!$Original) { $launch += @('--quantize', 'int8') }
Write-Host 'Wait for the server URL. Check local server in SkyGlide. Use Ctrl+C here to exit.'
& $wsl @base @launch
if ($LASTEXITCODE -ne 0) { throw 'Local server stopped with an error. Check GPU, driver and checkpoint compatibility.' }

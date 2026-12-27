param([Parameter(Mandatory)][string]$WhisperSource)
$ErrorActionPreference = 'Stop'
$source = (Resolve-Path $WhisperSource).Path
$root = (Resolve-Path "$PSScriptRoot/../..").Path
$out = "$root/dist/Windows"
$build = "$root/dist/voice-build"
$sha = '422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898'
$pin = git -C $source rev-parse HEAD
if ($LASTEXITCODE -or $pin -ne '4979e04f5dcaccb36057e059bbaed8a2f5288315') { throw 'Use whisper.cpp v1.8.2' }
cmake -S $PSScriptRoot -B $build -A x64 "-DWHISPER_SOURCE=$($source.Replace('\','/'))" -DBUILD_SHARED_LIBS=OFF -DGGML_NATIVE=OFF -DGGML_OPENMP=OFF
if ($LASTEXITCODE) { throw 'Voice configuration failed' }
cmake --build $build --config Release --target SkyVoice QuietCapture --parallel 4
if ($LASTEXITCODE) { throw 'Voice compilation failed' }
$model = "$build/ggml-base-q5_1.bin"
if (!(Test-Path $model) -or (Get-FileHash $model).Hash -ne $sha) {
    curl.exe --fail --silent --show-error --proto '=https' --proto-redir '=https' -L --retry 3 --max-time 240 -o $model 'https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base-q5_1.bin?download=true'
    if ($LASTEXITCODE -or (Get-FileHash $model).Hash -ne $sha) { throw 'Speech model download or checksum failed' }
}
Copy-Item "$build/Release/SkyVoice.dll",$model,"$PSScriptRoot/Whisper-LICENSE.txt" -Destination $out
Copy-Item "$source/LICENSE" "$out/whisper.cpp-LICENSE.txt"
powershell.exe -NoProfile -NonInteractive -File "$PSScriptRoot/fixtures.ps1" -Folder $build
if ($LASTEXITCODE) { throw 'Speech fixture creation failed' }
# Only the disposable Windows test runner compares the optional model.
# Never package it, download it on a user's PC or trust a release-provided hash.
if ($env:RUNNER_ENVIRONMENT -eq 'github-hosted' -and (Test-Path "$root/dist/speech-probes")) {
    $small = "$build/ggml-small-q5_1.bin"
    $digest = 'ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb'
    curl.exe --fail --silent --show-error --proto '=https' --proto-redir '=https' -L --retry 1 --max-time 120 --max-filesize 190085487 -o $small 'https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/ggml-small-q5_1.bin?download=true'
    if ($LASTEXITCODE -or !(Test-Path $small) -or (Get-FileHash $small).Hash -ne $digest) {
        Remove-Item $small -ErrorAction SilentlyContinue
        Write-Host '::warning::Optional Small comparison unavailable. No unverified weights loaded.'
    }
}
python "$root/tests/voice.py" $out "$source/samples/jfk.wav" $build
if ($LASTEXITCODE) { throw 'Bundled speech recognition failed' }

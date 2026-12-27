$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot\..").Path
$out = "$root\dist\Windows"
python -m pip install -r "$root\sketch_engine\requirements.txt"
if ($LASTEXITCODE) { throw 'Sketch dependencies failed.' }
python -m PyInstaller --paths "$root" --clean --noconfirm --onefile --noupx --workpath "$root\dist\worker" --specpath "$root\dist\worker" --distpath "$out" --name SkyNotes "$PSScriptRoot\notes.py"
if ($LASTEXITCODE) { throw 'Windows notes build failed.' }
Copy-Item "$PSScriptRoot\LICENSE.zerodive" "$out\ZeroDive-LICENSE.txt"
$python = python -c 'import sys; print(sys.base_prefix)'
Copy-Item "$python\LICENSE.txt" "$out\Python-LICENSE.txt"
$request = '{"verb":"create","name":"smoke.txt","target":"","text":"review only","stamp":""}'
$response = $request | & "$out\SkyNotes.exe"
if ($LASTEXITCODE -or (($response | ConvertFrom-Json).stamp -notmatch '^[a-f0-9]{64}$')) { throw 'Packaged worker preview failed.' }

python "$PSScriptRoot\notices.py" "$out\Sketch-LICENSE.txt"
if ($LASTEXITCODE) { throw 'Sketch license collection failed.' }
$response = '{"goal":"sketch a cat"}' | & "$out\SkyNotes.exe" --sketch
if ($LASTEXITCODE -or (($response | ConvertFrom-Json).ink -notmatch '^iVBORw0KGgo')) { throw 'Packaged sketch failed.' }

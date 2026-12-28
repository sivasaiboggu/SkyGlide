$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot\..").Path
$out = "$root\dist\Windows"
python -m pip install -r "$root\sketch_engine\requirements.txt"
if ($LASTEXITCODE) { throw 'Sketch dependencies failed.' }
python -m pip install -r "$PSScriptRoot\preview-requirements.txt"
if ($LASTEXITCODE) { throw 'Preview dependencies failed.' }
python -m unittest discover -s tests -p test_gemini_preview.py -v
if ($LASTEXITCODE) { throw 'Preview checks failed.' }
python -m PyInstaller --collect-data tzdata --add-data "$PSScriptRoot\gemini_fixture.json;desktop_agent" --paths "$root" --clean --noconfirm --onefile --noupx --workpath "$root\dist\worker" --specpath "$root\dist\worker" --distpath "$out" --name SkyNotes "$PSScriptRoot\notes.py"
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

Get-Content -Raw "$PSScriptRoot\LICENSE.wind" | Add-Content -Encoding utf8 "$out\Sketch-LICENSE.txt"
$response = '{"mode":"demo"}' | & "$out\SkyNotes.exe" --gemini-preview
if ($LASTEXITCODE -or (($response | ConvertFrom-Json).proposal.action.x -ne 500)) { throw 'Offline Gemini preview failed.' }
$response = '{"mode":"usage"}' | & "$out\SkyNotes.exe" --gemini-preview
if ($LASTEXITCODE -or ($null -eq ($response | ConvertFrom-Json).usage)) { throw 'Preview counters failed.' }

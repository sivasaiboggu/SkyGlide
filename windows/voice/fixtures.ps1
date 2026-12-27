# Optional local Windows voice. These PCM samples stay in the build directory.
param([Parameter(Mandatory)][string]$Folder)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Speech
$speaker = New-Object System.Speech.Synthesis.SpeechSynthesizer
try {
    $voice = $speaker.GetInstalledVoices() | Where-Object { $_.Enabled -and $_.VoiceInfo.Culture.TwoLetterISOLanguageName -eq 'en' } | Select-Object -First 1
    if (!$voice) { Write-Host 'No English synthesis voice available.'; return }
    $speaker.SelectVoice($voice.VoiceInfo.Name)
    $format = [System.Speech.AudioFormat.SpeechAudioFormatInfo]::new(16000, [System.Speech.AudioFormat.AudioBitsPerSample]::Sixteen, [System.Speech.AudioFormat.AudioChannel]::Mono)
    foreach ($words in 'open pictures','scroll down','show grid','hey sky glide','hey glide','hey glide, scroll down','hey sky glide, scroll down','go to sleep','stop listening',
      'open calculator','open notepad','open paint','open explorer','snap left','snap right',
      'scroll up','new tab','next tab','previous tab','close tab','zoom in','zoom out','volume up','volume down',
      'show desktop','maximize','minimize','open calculator then snap left then open notepad then snap right',
      'where is the search button','open outlook','send this email','open notepad then snap right') {
        $speaker.SetOutputToWaveFile("$Folder/$words.wav", $format)
        $speaker.Speak($words)
        $speaker.SetOutputToNull()
    }
    $handoff = Join-Path $Folder 'handoff'
    New-Item -ItemType Directory -Path $handoff -Force | Out-Null
    $speaker.SetOutputToWaveFile("$handoff/request.wav", $format)
    $speaker.Speak('Open Chrome then go to GitHub then open Notepad then type review issues')
    $speaker.SetOutputToNull()
    # Keep the original 32-command benchmark comparable across releases.
    $turns = Join-Path $Folder 'english-turns'
    New-Item -ItemType Directory -Path $turns -Force | Out-Null
    foreach ($words in 'open chrome then open notepad','open settings then scroll down',
        'open calculator then open paint','wait for the link next then click it',
        'please open notepad then snap left','open a new tab then zoom in') {
        $speaker.SetOutputToWaveFile("$turns/$words.wav", $format)
        $speaker.Speak($words)
        $speaker.SetOutputToNull()
    }
} finally { $speaker.Dispose() }

# Windows Gemini guide · step 3

This branch adds a one-turn, read-only guide to the existing SkyGlide bar. The RC43 downloads and the standalone Windows ZIP lack this worker. Use a source build with SkyNotes or the matching installer from the branch checks. The CI installer is an unsigned test build.

## Try it without an account

1. Open a disposable window with a public document. Keep its center clear of other windows.
2. Enter **Gemini demo** in the bar. The bundled JSON example should mark the center without moving the mouse, clicking, sending keys, recording or contacting Google.
3. Try selecting another window while the preview is loading. SkyGlide should discard the result.

## Optional live test for eligible adults

Use your own key from [Google AI Studio](https://aistudio.google.com/apikey). Check [applicable terms](https://ai.google.dev/gemini-api/terms), [pricing](https://ai.google.dev/gemini-api/docs/pricing) and project limits first. Free inputs may be reviewed by humans and used to improve products. Never use private, personal or confidential data. Charges can apply on billed projects. Keep the key out of chat, command lines, source control and screenshots.

1. In **Settings → Gemini preview · API key**, paste the key and choose **Save key**. The preview has a separate Windows Credential Manager entry. Saving alone makes no Google request. The settings show local attempts today by model, including retries and unsuccessful attempts. The day changes at midnight Pacific time. Google measures some quotas in tokens or time and can include other apps on the same project.
2. Open a public test window. Enter **Gemini preview find Save**. Inspect the image. Cancel once and check the count stays unchanged. Repeat and choose **I’m 18+ · Share** only if eligible. A unique visible UI Automation name takes priority. Otherwise the guide uses normalized image coordinates. Duplicate names stop the preview. A non-pointer proposal is text only.
3. To try voice, check **Review Gemini sharing on my next mic tap** in the same settings, return to the bar and press the mic. Alternatively enter **Gemini preview** alone. Approve and wait for “Listening” before speaking. Say “Find the Save button” and pause. Only one utterance is accepted. Microphone and live image updates end together. The next normal mic press uses the existing local behavior.
4. Try **Gemini flash find Save** to select Flash-Lite directly. **Gemini helium find Save** is manual only. Omitting the words after each prefix starts voice review.
5. Press **Stop** or **Esc** while connecting, listening or waiting. The native host terminates the preview job and revokes its window grant. Verify there is no late mark, mouse movement, speech or application input. Data already sent cannot be recalled.
6. Use **Forget key** in Settings to delete this credential. Revoke the key in AI Studio if exposed. No live account is needed for automated tests.

## How it works

The existing native host captures a masked JPEG at quality 75 and up to 1280 pixels on the long edge. Approval expires after 30 seconds. The host checks window identity, foreground, geometry and protected controls. Voice streams 16 kHz mono PCM in 40 ms packets and at most one image per second for a single request of up to 12 seconds. A roughly 720 ms quiet pause ends the prompt. Device changes stop the turn. Automated masking is imperfect, especially on canvas applications.

The [Python worker](../desktop_agent/gemini_preview.py) connects directly to [Gemini Live](https://ai.google.dev/gemini-api/docs/live) over TLS. It accepts one blocking preview function, validates the fields, ignores model audio and cannot dispatch input. Only the existing native marker renders. Local UI Automation names stay in the app. For fallback the worker sends one JPEG plus the typed prompt or a WAV of the same utterance in one structured request. There is no separate speech recognition call.

[Model policy](../desktop_agent/gemini_config.py) selects Gemini 4 Live, then 3.5 Flash-Lite and 3.1 Flash-Lite. Estimates are hints, not guaranteed free allowances. Requests are spaced by at least four seconds across worker launches. An unavailable model, exhausted day or service failure can trigger fallback. A short rate limit allows one bounded retry. Access errors, interrupted responses and invalid proposals stop the guide. A schema-valid proposal can still be mistaken. No action loop, automated click, synthetic keystroke or spoken model response is enabled in this guide.

## Build and test in PowerShell

Use a clean branch checkout, x64 Windows with WebView2, Python 3.12, Go and Node 22. Run from the repository root.

~~~powershell
git fetch origin
git switch feature/local-sketch-and-voice
git pull --ff-only
python -m pip install ziglang==0.13.0 pyinstaller==6.16.0 playwright -r desktop_agent/preview-requirements.txt -r sketch_engine/requirements.txt
python -m playwright install chromium
python -m unittest discover -s tests -p test_gemini_preview.py -v
node --test tests/gemini-preview.test.js
python tests/glide_panel.py
python windows/build.py
./desktop_agent/build.ps1
'{"mode":"demo"}' | ./dist/Windows/SkyNotes.exe --gemini-preview
./dist/Windows/SkyGlide.exe
~~~

The host build creates a lean ZIP before the worker build. Launch the executable in the build directory with its sibling SkyNotes.exe. The package script tests the frozen worker offline. The existing CI installer job adds the other Windows components. Hardware, live key access and provider accuracy require separate checks.

## Troubleshooting and undo

- **Preview unavailable** — Check SkyNotes.exe is beside SkyGlide.exe and both come from the same build. A bare ZIP lacks the worker.
- **Rejected access or input** — Check key permissions, region and the model enabled for your project. Re-enter the key in the preview section. Do not paste it into the temporary token field.
- **No clear speech** — Check Windows microphone access for desktop apps, use the existing mic test and wait for Listening. Try a short phrase in a quiet room.
- **Target unavailable** — Move the bar away from the control and review again. Keep the target window visible, unchanged and unlocked. Avoid password fields.
- **Quota or short-term limit** — Wait for the project limit to reset. Do not repeatedly submit a failed request.

To undo locally, forget the preview key, quit SkyGlide and build the step 2 version in a separate clean worktree. This leaves unrelated changes intact.

~~~powershell
git worktree add --detach ../SkyGlide-step2 65009aa65cf57724dbc365a3f8bf4f451929c7a9
Set-Location ../SkyGlide-step2
python windows/build.py
./desktop_agent/build.ps1
./dist/Windows/SkyGlide.exe
~~~

Design reference: [Wind](https://github.com/anshkumarjain2/skywindows-voice) and its Python voice and screen approach. SkyGlide keeps its own UI, consent boundary and native marker. See the [MIT notice](../desktop_agent/LICENSE.wind), also bundled with worker notices.

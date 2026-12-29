# Gemini on Windows · Preview, single actions and tasks

The Windows source build adds a read-only guide and opt-in actions to the existing SkyGlide bar. The RC43 downloads and the standalone Windows ZIP lack this worker. Use a source build with SkyNotes or the matching installer from the matching GitHub Actions run. The CI installer is an unsigned test build.

## Try it without an account

1. Open a disposable window with a public document. Keep its center clear of other windows.
2. Enter **Gemini demo** in the bar. The bundled JSON example should mark the center without moving the mouse, clicking, sending keys, recording or contacting Google.
3. Try selecting another window while the preview is loading. SkyGlide should discard the result.

4. Try **Guide me to the Edit button** in a public window with a unique visible Edit control. The existing bar checks local Windows accessibility names first. Confirm a ring appears and the menu stays closed. Duplicate names should stop. A missing name may open a separate Gemini review if configured. Cancel it to stay local.

## Optional live test for eligible adults

Use your own key from [Google AI Studio](https://aistudio.google.com/apikey). Check [applicable terms](https://ai.google.dev/gemini-api/terms), [pricing](https://ai.google.dev/gemini-api/docs/pricing) and project limits first. Free inputs may be reviewed by humans and used to improve products. Never use private, personal or confidential data. Charges can apply on billed projects. Keep the key out of chat, command lines, source control and screenshots.

1. In **Settings → Set up Gemini**, paste the key, confirm that billing is disabled in AI Studio and choose **Save key**. The preview has a separate Windows Credential Manager entry. Saving alone makes no Google request. The settings show local attempts today by model, including retries and unsuccessful attempts. The day changes at midnight Pacific time. Google measures some quotas in tokens or time and can include other apps on the same project.
2. Open a public test window. Enter **Gemini preview find Save**. Inspect the image. Cancel once and check the count stays unchanged. Repeat and choose **I’m 18+ · Share** only if eligible. A unique visible UI Automation name takes priority. Otherwise the guide uses normalized image coordinates. Duplicate names stop the preview. A non-pointer proposal is text only.
3. To try voice, check **Review Gemini sharing on my next mic tap** in the same settings, return to the bar and press the mic. Alternatively enter **Gemini preview** alone. Approve and wait for “Listening” before speaking. Say “Find the Save button” and pause. Only one utterance is accepted. Microphone and live image updates end together. The next normal mic press uses the existing local behavior.
4. Try **Gemini flash find Save** to select Flash-Lite directly. **Gemini helium find Save** is manual only. Omitting the words after each prefix starts voice review.
5. Press **Stop** or **Esc** while connecting, listening or waiting. The native host terminates the preview job and revokes its window grant. Verify there is no late mark, mouse movement, speech or application input. Data already sent cannot be recalled.
6. Use **Forget key** in Settings to delete this credential. Revoke the key in AI Studio if exposed. No live account is needed for automated tests.

## Run one Windows action

Use a disposable public window. Follow the account and consent instructions above. The existing **Gemini preview** commands, **Gemini desktop**, **Guide me** and the one-shot preview checkbox remain read-only. The separate **Gemini act** command requests one action in the foreground window. It never grants input on all displays.

1. Open a public test page. Type **Gemini act zoom in**, check the window image and the one-action consent text, and approve. Check the browser zoom changes once. Use **Gemini act zoom out** to restore it. For an offline zoom command, just say **Zoom in**.
2. Type **Gemini act** alone, or say it in a local listening session. Review the window, approve microphone and image sharing, wait for Listening, then say **Scroll down**. Pause. The bar should report input delivery and stop. To hear the short reply through the selected Windows output, enable the existing read-aloud setting. No model audio is played. During capture use the Stop button or Esc immediately. Spoken cancellation can only be recognized after transcription.
3. Try **Gemini act click Search** on a uniquely named public button. The marker highlights the target as the system cursor travels for about 300 ms. Reduced motion skips the travel. A recognizable routine request can proceed after sharing consent. A sensitive, uncertain or coordinate-only click needs a separate **Allow once**. If the displayed target is wrong, cancel. Some protected contexts are refused entirely.
4. Use a local test button labelled Send with no real recipient or submission. Request **Gemini act click Send**. Cancel. Verify the counter stays at zero. Try again and switch windows while waiting. There must be no delayed input. A model reply, spoken approval or synthetic page click cannot approve a pending action.
5. On an empty Notepad document or an empty, recognized writable field such as City, request **Gemini act type Hyderabad**. The text must match the literal command. Confirm exactly one paste and readback. Test a populated field, rich clipboard data and a password box separately. Each should refuse. Use public text only. The clipboard is shared with other apps. Avoid using it during this test.
6. Check **Gemini act flash scroll down** for explicit Flash-Lite selection. **Gemini act helium zoom in** selects Helium manually. Account access, rate limits and fees apply.

The action vocabulary includes click, double click, right click, four-way scroll, short literal typing, wait, no input, zoom and a restricted shortcut list. Keyboard shortcuts include Find, browser navigation, Tab, Escape and reviewed Enter. Arbitrary shortcuts, shell commands and pasting whatever happens to be on the clipboard are unavailable. [Local intent checks](../ui/gemini-preview.js) and the [native one-use dispatcher](../windows/gemini_action.h) apply before input. The host compares window, control identity, bounds, focus, manual activity and protected fields again. It uses the reviewed coordinates only inside the bound app. The single-action route ends here. For a sequence, [use Gemini task](GEMINI-TASKS.md). A status of **Input sent** means Windows accepted the input. Check the actual result before repeating it.

### Offline and hosted checks

The packaged panel test simulates proposals, native input and speech callbacks. The Windows browser fixture uses the compiled bridge, local HTML, a visible system cursor and a disposable editor. Run that fixture only on an isolated Windows desktop with no personal windows or clipboard contents. See [the build commands](DEVICE-VERIFICATION.md#prepare-probes). The GitHub Actions job also enables a host-only Notepad paste probe. These tests use no Google account.

~~~powershell
python windows/build.py --ui
node --test tests/gemini-preview.test.js
python -m unittest discover -s tests -p test_gemini_preview.py -v
python tests/glide_panel.py
$env:SKYGLIDE_DISPOSABLE_CAPTURE = '1'
python tests/browser_native.py
Remove-Item Env:SKYGLIDE_DISPOSABLE_CAPTURE
~~~

## Review all displays separately

Enable **Window previews** for this session. Close private apps and use a clean test desktop. Enter **Gemini desktop find Save** to review one screenshot across displays. The review must say **ALL displays**. Cancel and verify no request. Repeat only with public test data. Compare a known control on each display, including a monitor left of primary. The pointer should stay still, and a point outside an approved app or under a mask should be refused.

Enter **Gemini desktop** without a question to review a short voice session. On a disposable desktop, approve, wait for Listening, then ask about a counter changing in a visible window. The existing “Explain changes across my desktop” route also goes to this review when no separate desktop assistant is installed. A typed question shares just the reviewed image. A voice turn samples changes during the utterance, up to 12 seconds. Only updated JPEGs are forwarded after the initial frame. The REST fallback sees just the latest frame and cannot verify motion. This is sampled observation, with no unattended or background stream.

Repeat with a public window renamed or moved after review. A changed set of participating windows, title, bounds or foreground should end the turn. Also try a password field, lock, Stop and Esc. Check that a previous approval cannot be reused. Password detection depends on accessible controls. Window contents can change after review. Stop with the button or Esc during Gemini recording. A spoken word in this turn goes to the model and cannot act as a local emergency stop.

## How it works

The Windows app uses its existing Win32 host for consent, capture, audio and marking. Python owns the provider protocol in the bundled worker. This keeps window identity and the Stop control in the process that owns them. Replacing the host with a second mouse controller would duplicate those checks. The separate temporary-token speech integration and optional text providers stay independent. No ChatGPT login is required.

The existing native host captures a masked JPEG at quality 75 and up to 1280 pixels on the long edge. Approval expires after 30 seconds. The host checks window identity, foreground, geometry and protected controls. Voice streams 16 kHz mono PCM in 40 ms packets and at most one image per second for a single request of up to 12 seconds. A roughly 720 ms quiet pause ends the prompt. Device changes stop the turn. Automated masking is imperfect, especially on canvas applications.

The [Python worker](../desktop_agent/gemini_preview.py) connects directly to [Gemini Live](https://ai.google.dev/gemini-api/docs/live) over TLS. It accepts one blocking preview function, validates the fields, ignores model audio and cannot dispatch input. The native host alone can mark or operate a target. Local UI Automation names stay in the app. For fallback the worker sends one JPEG plus the typed prompt or a WAV of the same utterance in one structured request. There is no separate speech recognition call.

[Model policy](../desktop_agent/gemini_config.py) selects Gemini 4 Live, then 3.5 Flash-Lite and 3.1 Flash-Lite. Estimates are hints, not guaranteed free allowances. A four-second cooldown after each response covers retries, fallback and new worker launches. The initial reservation also limits rapid restarts after Stop. An unavailable model or service failure can trigger fallback. RC47 stops on HTTP 429. The screen worker stops after 100 attempts per Pacific day on this device. Access errors, interrupted responses and invalid proposals stop the guide. A schema-valid proposal can still be mistaken. Preview commands never deliver input. Gemini act requests one action. Gemini task enables up to ten steps after separate consent.

## Build and test in PowerShell

Use a clean branch checkout, x64 Windows with WebView2, Python 3.12, Go and Node 22. Run from the repository root.

~~~powershell
git fetch origin
git switch main
git pull --ff-only
python -m pip install ziglang==0.13.0 pyinstaller==6.16.0 playwright -r desktop_agent/preview-requirements.txt -r sketch_engine/requirements.txt
python -m playwright install chromium
python -m unittest discover -s tests -p test_gemini_preview.py -v
node --test tests/gemini-preview.test.js
python -m unittest discover -s tests -p test_desktop_comparison.py -v
python tests/voice_dispatch.py
python tests/desktop_observation.py
python tests/glide_panel.py
python windows/build.py
./desktop_agent/build.ps1
'{"mode":"demo"}' | ./dist/Windows/SkyNotes.exe --gemini-preview
./dist/Windows/SkyGlide.exe
~~~

The Gemini tests use generated media, saved replies, a local WebSocket peer and simulated provider errors. They check packet order, malformed replies, quota handling, interrupted streams and credential isolation. The browser tests run the built panel against a simulated host. They cannot establish Google access, microphone quality or actual window alignment. See [device, signing and comparison checks](DEVICE-VERIFICATION.md) for the separate gates.

The host build creates a lean ZIP before the worker build. Launch the executable in the build directory with its sibling SkyNotes.exe. The package script tests the frozen worker offline. The existing CI installer job adds the other Windows components. Hardware, live key access and provider accuracy require separate checks.

## Troubleshooting and undo

- **Preview unavailable** — Check SkyNotes.exe is beside SkyGlide.exe and both come from the same build. A bare ZIP lacks the worker.
- **Rejected access or input** — Check key permissions, region and the model enabled for your project. Re-enter the key in the preview section. Do not paste it into the temporary token field.
- **No clear speech** — Check Windows microphone access for desktop apps, use the existing mic test and wait for Listening. Try a short phrase in a quiet room.
- **Target unavailable** — Move the bar away from the control and review again. Keep the target window visible, unchanged and unlocked. Avoid password fields.
- **Input refused** — Focus a public app and release modifier keys. Try an empty field with a plain-text clipboard. Check whether anything was already entered before retrying.
- **Quota or short-term limit** — Wait for the project limit to reset. Do not repeatedly submit a failed request.

To undo Step 4 locally, quit SkyGlide and build the read-only Step 3 version in a separate clean worktree. This leaves unrelated changes intact.

~~~powershell
git worktree add --detach ../SkyGlide-step3 29f7a94809e9bbc2bdc59daa3667fd421e5175ee
Set-Location ../SkyGlide-step3
python windows/build.py
./desktop_agent/build.ps1
./dist/Windows/SkyGlide.exe
~~~

Design reference: [Wind](https://github.com/anshkumarjain2/skywindows-voice) and its Python voice and screen approach. SkyGlide keeps its own UI, consent boundary and native marker. See the [MIT notice](../desktop_agent/LICENSE.wind), also bundled with worker notices.

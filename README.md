<div align="center">
  <img src="windows/skyglide.svg" width="80" alt="">
  <h1>SkyGlide</h1>
  <p><strong>Voice and keyboard control for Windows and Android</strong></p>
  <p>Open apps, guide the pointer, fill drafts and save routines. Start without an account or API key.</p>
  <p><a href="https://skyglide.pages.dev/">Website</a> · <a href="https://skyglide.pages.dev/#demo">Interactive tour</a> · <a href="https://skyglide.pages.dev/practice">Practice page</a> · <a href="PRIVACY.md">Privacy</a> · <a href="https://github.com/sivasaiboggu/SkyGlide/issues">Report a problem</a></p>
  <a href="https://github.com/sivasaiboggu/SkyGlide/actions/workflows/build.yml"><img src="https://github.com/sivasaiboggu/SkyGlide/actions/workflows/build.yml/badge.svg?branch=main" alt="Build and check"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-15488f" alt="MIT license"></a>
</div>

[Redesign preview and diagnostics on main](docs/REDESIGN.md) · [20 everyday tasks](docs/REBUILD-CHECKS.md)

## Try a task

Use the floating bar over the [delayed Edit exercise](https://skyglide.pages.dev/practice.html?example=wait). Say “In this website wait for Edit then tap it and set City to Hyderabad”. The page checks the draft locally. [Hindi](https://skyglide.pages.dev/practice.html?example=hi) and [Telugu](https://skyglide.pages.dev/practice.html?example=te) exercises separate typed command support from experimental microphone recognition.

## Download SkyGlide

**[RC49 preview](https://github.com/sivasaiboggu/SkyGlide/releases/tag/v0.12.0-rc.49)** · [Windows and Android checks](https://github.com/sivasaiboggu/SkyGlide/actions/runs/53115168427)

| Platform | Preview | Requirements |
| --- | --- | --- |
| Windows | [Development-signed installer](https://github.com/sivasaiboggu/SkyGlide/releases/download/v0.12.0-rc.49/SkyGlide-Setup-x64-development-signed.exe) · [Unsigned build](https://github.com/sivasaiboggu/SkyGlide/releases/download/v0.12.0-rc.49/SkyGlide-Setup-x64-unsigned.exe) | Windows 10 or 11 x64 with WebView2 |
| Android | [Download the development APK](https://github.com/sivasaiboggu/SkyGlide/releases/download/v0.12.0-rc.49/SkyGlide-rc.apk) | Android 8 or newer |

[SHA-256 checksums](https://github.com/sivasaiboggu/SkyGlide/releases/download/v0.12.0-rc.49/SHA256SUMS.txt) · [Release notes](https://github.com/sivasaiboggu/SkyGlide/releases/tag/v0.12.0-rc.49)

**Download didn’t start?** Try the [Windows link](https://skyglide.pages.dev/download/windows) or [Android link](https://skyglide.pages.dev/download/android). In an in-app browser, open [GitHub Assets](https://github.com/sivasaiboggu/SkyGlide/releases/tag/v0.12.0-rc.49) in your regular browser and select `SkyGlide-Setup-x64-development-signed.exe` or `SkyGlide-rc.apk`. Keep browser security checks enabled.

**For testing only.** The Windows test certificate is self-signed, so Windows may warn about an unknown publisher. Never add it to your trusted roots. Check the SHA-256 hash and GitHub build attestation before installing. [Read the verification steps and test report](docs/RC47.md).

A temporary Android signing key can prevent an in-place upgrade. Use a separate test device or profile to avoid losing existing app data.

## Start locally

1. Choose **Local**. Type **Open Calculator** and check which app comes forward.
2. Run **Voice Doctor** before trying a spoken action. Saying **Open Calculator** in Doctor checks recognition without launching anything. A moving meter alone only proves there was a signal.
3. Return to the bar, tap the mic, wait for **Listening** and repeat the command. Use Stop before switching microphones.

On Windows, drag the logo to reposition the bar. On Android, tap the bubble to type, hold to start a voice request or drag onto **Hide Glide**. Hiding the bubble leaves Accessibility enabled.

### Change a running task

**Windows** — While SkyGlide is waiting for an empty City field, type **Pause task**. Enter **Actually set City to Pune** to change the pending draft and continue. If the field has already been written, SkyGlide leaves it alone. Use Stop to discard the remaining steps.

**Android** — In the floating bar, enable **Quick navigation** and choose **Hands-free navigation** on a phone with local recognition. Try **Tap Library then scroll down** in a public test app. Speaking pauses a running sequence. Say **Resume** to continue or **Instead scroll up** to replace the remaining steps. The pause budget is 15 seconds. Use the visible Stop control if the microphone misses you.

Hands-free sequences accept up to six scrolls and supported navigation taps inside the original window. They need matching recognition alternatives and a confidence score of at least 0.80. Some speech services omit that score. Use the foreground bar on those devices.

### Setup by device

Try **Open Calculator** before connecting a model. If typing works but speech does not, you have isolated the issue to the voice path.

| Windows | Android |
| --- | --- |
| Install the full preview and choose **Allow & test mic**. Use **Ctrl + Shift + Space** to bring up the bar. | Open Home, allow microphone access and try **Microphone test**. Home works without Accessibility. |
| Open a public test window. Type **Gemini demo** to check the marker without a key, network or click. | To control another app, review **Set up Glide** and grant Accessibility only if you trust the build. Tap the floating logo over a public app. |
| Open the gear and find **Gemini** for screen tasks. The separate provider list handles text replies only. | Screen tasks require Android 11+. In **Choose a model → Google Gemini**, save your own key and choose **Use Gemini**. |

If Android blocks Accessibility, see the [sideloading and restricted settings guide](docs/GEMINI-TASKS.md). Device policy can prevent enabling this permission.

## Which mode should I use?

| Goal | Mode | Try |
| --- | --- | --- |
| Use a built-in command | Local | Open Notepad |
| Locate a control without clicking | Guide | Gemini preview find Search |
| Request an action in the current app | Task | Gemini task click Search |

To use the local microphone, say **“Gemini, click Search”** on Windows or **“Gemini, tap Search”** on Android. Check the recognized words before sharing. Decline if they are wrong.

To speak directly to Gemini, enter **Gemini task**, review sharing and wait for **Listening**. Speak one request. On Windows, editing the command stops the current task. Sending a replacement requires fresh consent.

**Gemini is optional.** Use your own [Google AI Studio key](https://aistudio.google.com/apikey). For zero spend, use a [Free Tier project with billing disabled](https://ai.google.dev/gemini-api/docs/billing). Confirm this in AI Studio before enabling Gemini. A key alone cannot prove billing is off. Google may review free requests. Use public test content only.

The Windows screen worker and Android Gemini client stop on a quota response and cap counted requests at 100 per device per Pacific day, including failures. This local ceiling does not measure your bill. Other apps and separate provider integrations can have their own costs. Automatic mode can switch from Live to Flash-Lite if a model is unavailable. Check [your quota](https://aistudio.google.com/rate-limit) before use. Windows stores the key in Credential Manager. Android encrypts it using Keystore.

**Use public test content only.** Adults who consent can share the requested screen and voice or text directly with Google. People may review data to improve products. Android 11–13 captures the full display, including notifications. Android 14+ uses the selected app window. Sensitive actions require review. Stop ends the session. Windows also supports Escape in the bar. [Privacy](PRIVACY.md) · [What each mode sends](docs/GEMINI-TASKS.md)

## Try a task

- **Windows** — “Open Chrome then go to GitHub then open Notepad then type Review issues”. Use a blank document.
- **Android** — “Open Settings then scroll down then open Clock”. Enable Accessibility and Quick navigation first.
- **Drawing** — “Draw freehand on this window” starts a temporary Windows overlay. For a Paint grid try “Drag from cell 32 to cell 39”.
- **Screen changes** — “Watch this window until I stop” checks local changes on Windows. “Explain changes in this window” belongs to an earlier assistant workflow.

[Test action reviews](https://skyglide.pages.dev/safety) · [30-target test](https://skyglide.pages.dev/targets) · [Practice on a sample page](https://skyglide.pages.dev/practice) · [Windows guide](docs/GEMINI-WINDOWS.md) · [Feature coverage](FEATURES.md) · [Voice architecture](docs/VOICE-RECOVERY.md)

## Troubleshooting

| Symptom | First check |
| --- | --- |
| No microphone signal | Replay a short sample. Check OS permissions, mute and the selected input. Repeat the request after changing headsets. |
| Speech is visible but nothing happens | Try a typed local command. Use Task for a screen action. Guide only points. A low-confidence draft requires review. |
| A model replies instead of clicking | Set up Gemini in the floating bar settings. The text provider page cannot grant screen access. |
| Wrong key or access denied | Use an API key instead of a model ID. Check project permissions, region and quota. Never post keys in issues. |
| Task stops after a window changes | Open the target again. Tasks stay within the approved window, run up to ten steps and stop before a third identical action. |

## Verification

[RC49 verification](https://github.com/sivasaiboggu/SkyGlide/actions/runs/53115168427) · [Latest builds](https://github.com/sivasaiboggu/SkyGlide/actions/workflows/build.yml) · [Device checklist](docs/DEVICE-VERIFICATION.md) · [Comparison methodology](SKYDIVE-COMPARISON.md)

Automated tests use simulated speech, disposable browser profiles and Android emulators. Read the [20-task checklist](docs/GEMINI-TASKS.md#twenty-trials-per-physical-platform) before comparing real microphones, devices or model response times.

## Build and verify

Use Python 3.12, Go, Node.js and Zig 0.13. Android uses JDK 21, SDK 35, build tools 35.0.0 and Gradle 8.11.1.

~~~sh
python -m pip install ziglang==0.13.0 playwright
python -m playwright install chromium
node --test tests/*.test.js
node tools/benchmark-commands.js
(cd windows/account && go test ./...)
python tests/glide_panel.py
python tests/voice_dispatch.py
python tests/player_browser.py
python windows/build.py
python tests/windows_icon.py
gradle -p android testDebugUnitTest testReleaseUnitTest assembleRelease lintDebug lintRelease
python tests/practice_page.py
python tests/site_tour.py
~~~

The portable Windows archive is in dist and omits the bundled recognizer and file worker. For the full installer, use Python 3.12 with PyInstaller 6.16.0 and follow the [installer job](.github/workflows/build.yml). Run desktop_agent/build.ps1 after extracting the Windows archive. It builds the pinned whisper.cpp recognizer with MSVC, verifies the model and packages the app with Inno Setup 6. For a new release, bump the candidate tag in the workflow, installer, Settings and both update clients. Increment the Android version code. For Android signing and emulator tests see the [build workflow](.github/workflows/build.yml). The panel tests simulate the provider and microphone. Verify the final action on your own device before relying on a workflow.

[Hardware test checklist](DEVICE-CHECKS.md) · [How to contribute](CONTRIBUTING.md)

## Credits

[MIT license](LICENSE) · [Third-party notices](NOTICE.txt) · [Wind license](desktop_agent/LICENSE.wind)

SkyGlide is an independent project. Design references include [Freedive](https://github.com/sivasaiboggu/freedive), [Wind](https://github.com/anshkumarjain2/skywindows-voice), [SkydiveLight](https://github.com/skydivelight/SkydiveLight), [whisper.cpp](https://github.com/ggml-org/whisper.cpp) and [Playwright MCP](https://github.com/microsoft/playwright-mcp). The optional [Nyx](https://github.com/Kryzern/Nyx) integration requires a separate installation.

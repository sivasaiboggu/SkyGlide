# Windows voice recovery after RC44

RC45 includes the Windows endpoint changes. The direct route selector and Android queue described below came later. Start with a blank public test window. Leave private tabs, credentials and notifications out of view.

## First reproduction and fix

* The normal mic uses the local route by default. A saved Gemini key does not switch it to automation. The old next-tap option only reviewed a preview, and the native dock mic event had no handler in the bundled panel. The new one-use task choice opens a separate review. Both mic entry points share the same dispatcher. Never interpret a wake word, saving a key or a preview grant as permission to run a task.
* In the old panel, a 40 ms packet over a fixed RMS threshold counted toward speech even when several quiet packets separated impulses. Gain was applied before the threshold. A generated 400 Hz signal with a floor of 420 PCM peak and a burst of 1800 timed out. A floor of 5 and burst of 110 returned no speech. Four isolated 40 ms bursts of 900 triggered a false end. These are reproducible failure modes, not a diagnosis of a specific device.
* Windows now checks 10 ms raw frames before gain, streams from sample zero, and sends one endpoint after the last full 40 ms packet. It retains the 11.8 s budget. Noise estimation, an onset run, clipped input rejection and invalidation on a gap protect the task boundary. The existing continuous temporary-token transport stays separate. The worker still receives 16 kHz mono audio. The panel no longer receives the task PCM. Device errors now reach the existing status area.
* Spoken tasks lacked the multi-step context of typed tasks. Live and REST now explicitly request the full utterance and a single first proposal. Each subsequent request keeps the original goal and bounded history. Model output is a proposal. Local checks, confirmation and Stop remain authoritative. The goal is still only as accurate as the returned transcript.

## Architecture decision

The [SkydiveLight reference](https://github.com/skydivelight/SkydiveLight/tree/bbde0216af2f217e49856f5e058f793c2f0db7cb) is Apache-2.0. No source or assets were imported. Its Aim Trainer 278 ms result is a visual reaction benchmark. It does not measure a spoken request, endpoint delay, network, recognition, approval or successful task completion.

| Reference path | Design lesson and decision |
| --- | --- |
| server/speech/asr.py and client/session/audio.py | Separate speech boundaries, partial recognition and cancellation. Reuse native timing and keep tentative input out of action authorization. |
| server/runtime/live.py and server/runtime/session.py | Discard stale work. Retain the foreground window, generation and manual-input checks in Windows. |
| transport/link.py and client/media/av.py | Keep media off the UI path. Skip the continuous H.264/Opus server link for direct Google requests. |
| docs/deployment.md | Separate foreground and background inference and GPU ASR require infrastructure. A multi-GPU server violates the zero-budget local client requirement. |

SkyGlide uses C++ Win32 and a local WebView2 panel, plus a bundled Python worker. Removing the panel would remove the interface. The previous ChatGPT sign-in has already been removed. Preserve other independent providers. Android has a separate Kotlin/Compose entry point, microphone, Gemini client and accessibility service. Its microphone needs independent device tests. This patch changes Windows only.

Keep local English commands offline for low latency. For a user-started public-window task use [Gemini Live](https://ai.google.dev/gemini-api/docs/models/gemini-4-live) and a [Flash-Lite fallback](https://ai.google.dev/gemini-api/docs/models/gemini-3.5-flash-lite) directly. Check [project limits](https://ai.google.dev/gemini-api/docs/rate-limits) in AI Studio. Four-second request spacing and one approved window do not provide a 5 Hz autonomous desktop agent. [Skydive's public behavior](https://help.openai.com/en/articles/20001745-using-skydive-on-mac-and-windows) and [computer use guidance](https://developers.openai.com/api/docs/guides/tools-computer-use) inform steering and safety. They do not document a proprietary implementation.

## Reproduce without credentials

Run from the repository root on Linux with project dependencies, FFmpeg with libflite, NumPy, Playwright, Chromium and Zig 0.13.0. Set CHROME to the local browser executable.

~~~sh
export CHROME=/tmp/chromium
python windows/build.py --ui
g++ -std=c++17 -O2 tests/audio_frames.cpp -o /tmp/audio && /tmp/audio
python tests/voice_endpoints.py
node --test tests/*.test.js
python -m unittest discover -s tests -v
python tests/glide_panel.py
python tests/voice_dispatch.py
python tests/voice_responsiveness.py
python tests/browser_tasks.py
python tests/desktop_interactions.py
python tests/continuous_voice.py --seconds 60
python -m ziglang c++ -std=c++17 -target x86_64-windows-gnu -Os -s -Wl,--subsystem,windows -o /tmp/SkyGlide.exe windows/host.cpp -lgdiplus -lole32 -loleaut32 -luuid -lwinhttp -lcrypt32 -luser32 -lgdi32 -lshell32 -ldwmapi -lwinmm -lws2_32 -ladvapi32 -lwtsapi32
~~~

Observed locally on the development machine, across incremental runs

* 138 JS passes. Python ran 68 with one Windows-only skip. C++ audio tests passed. The shared 153 generated clips passed both detector checks, including 24 immediate onsets and 9 low-gain samples. This checks segmentation only.
* Panel and Chromium fixtures passed. A first soak exposed a local programmatic mic restart regression. Restricting the trusted-click check to the one-use consent options restored compatibility. Rerun output follows.

~~~text
PASS simulated continuous controller {'opens': 25, 'acts': 280, 'closed': 25, 'errors': 0, 'recovered': 7, 'seconds': 60.95189999999991}
Controller Stop to bridge ms (includes Playwright round trip), median / p95 / max 1.0 2.6 3.5
PASS 20 delayed launches interrupted by Stop without a later snap
PASS 24 single voice routes, changed partial, typed steering, target review and stop
/tmp/SkyGlide.exe: PE32+ executable for MS Windows 6.00 (GUI), x86-64, 6 sections
~~~

The cross-compiled EXE alone lacks the packaged worker. Use the matching Windows CI bundle. No live key, real microphone, physical desktop automation or trusted signing was used locally.

## Required Windows verification on this revision

1. With mic off and no key, test the selected device via Settings. Enable desktop microphone access in Windows if denied. If the device is missing, reconnect it or explicitly select Automatic. Test laptop and headset, speech at startup, background fan, quiet speech, clipping, removal mid-word and a fresh request after reconnection. No task should run from a partial utterance.
2. In local mode try “Open Calculator then snap left then open Notepad then snap right”. Check actual app identities and positions on 100% and 150% displays with a negative monitor origin. In standby, “Hey Glide” and “Hey Sky Glide” alone must never grant action permission. Interrupt a chain with “wait, do it on the left” and verify only remaining steps change. Repeat Stop while opening, reading aloud and awaiting a provider.
3. Only an authorized adult should save their own key in Settings. Use a blank browser test page. Choose the one-use voice task box, finish settings, tap the mic and inspect the window image. Decline once and verify no request. Retry, accept and say “zoom in then zoom out”. Verify actual zoom after each step. A sensitive test button named Send must require a separate confirmation. Cancel it. Repeat with the preview-only option and expect no action. Check per-model attempts, then forget the key. On provider access errors check region and model access. Never paste keys into logs.
4. Run at least 20 matched trials per device and mode. Record recognition, wrong targets, completed tasks, unwanted input, end-of-speech to first verified effect and Stop to last effect, including failures and p50/p95. Compare with the same tasks and machine. Separately test extended listening, native Calculator readback, unfamiliar sites, browser-to-editor transfers, disconnected displays and a pinned signed update as described in the RC reports. No parity or trusted-release claim is made.

To undo, revert this change series newest first on a clean branch and rerun the same checks. Do not reset unrelated work.

## Phone follow-up and floating bar

The Android floating mic uses the selected cloud model only when enabled for the bar. Open the bubble on a public screen, choose a saved Gemini model and enable it in the bar options. Android 11+ and active Accessibility are required for screen tasks. If Android blocks restricted settings, check the app's system App info and your device policy. Do not bypass an administrator restriction. With no grant, use the local controls instead. On Android 11–13 consent includes the full display, so hide notifications. On Android 14+ only the selected application window is requested.

The old microphone permission result had no pending route for Gemini. The new flow returns to review only. Deny once, then grant on a new attempt, verify review appears before capture and cancel it. Repeat with explicit consent. Wait for “Listening…” before speaking. Try a public test screen with a named button, then repeat in preview mode, where no tap should be sent. Check that Stop, locking, permission revocation, leaving the app or a private field interrupt the task. Verify the local route separately. Real microphones, manufacturer policies and Google access still need device checks.

The bar keeps the existing icon, uses the same colors for mic and Stop across both platforms, and keeps both Windows layout preferences. On Android the logo stays visible while typing. The Windows composer and Android floating row are the only redesigned surfaces.

The Android detector now reads 10 ms frames across arbitrary even-sized reads and rejects clipping and isolated bursts. Local JVM checks passed six synthetic cases, plus the same 153 generated speech samples used for Windows. These tests do not exercise Android AudioRecord, Accessibility, Gemini or the operating system permission dialog.

~~~sh
java -m jdk.compiler/com.sun.tools.javac.Main -d /tmp/ad android/src/main/java/dev/glidecue/SpeechBoundary.java android/src/test/java/dev/glidecue/BoundaryChecks.java
java -cp /tmp/ad dev.glidecue.BoundaryChecks
python tests/voice_endpoints.py --android
python tests/voice_endpoints.py
~~~

## After RC45

The floating bars expose routing before capture. Task requests actions, Guide marks a target, and Local keeps the usual shortcuts. Explicit preview words take priority over Task. A new Gemini turn still requires adult sharing consent. The Windows text-provider page cannot authorize capture. A key saved there does not become a screen-task key.

On Android, a bounded queue keeps PCM capture separate from screenshot latency. At 40 ms per packet the queue holds one second of audio. If it fills, or if a known route changes mid-command, the turn fails instead of dropping samples. A failed Live setup now checks key and quota errors before fallback. Windows reports a failed microphone handoff instead of silently closing the turn.

### Reproduce without a Google key

Run the local checks above. With the Android SDK installed and a disposable emulator booted, run `gradle -p android testDebugUnitTest testReleaseUnitTest assembleRelease connectedDebugAndroidTest`. The 20 named cases in OfflineScreenScenarios exercise routing, consent policy and response parsing. The 20 Windows panel scenarios use a fake native bridge. These checks do not count as live tasks. For live testing use the [device trial sheet](GEMINI-TASKS.md#twenty-trials-per-physical-platform). Measure from the last spoken word to a verified change. Count missed, wrong and unverified actions separately.

### Troubleshooting

* A text reply without a click usually means the wrong route. Try Gemini demo first. Choose Task and approve sharing only over a public target.
* If the microphone goes quiet, wait for Listening, test the selected input locally and retry a short command. If the headset changes, start a fresh turn.
* If Google rejects the key, replace it in screen-task settings. If access is denied, verify project access and region. Never post keys or private screenshots.
* To stop sharing, click Stop and forget the key in settings. To return to the released source without losing edits, use a separate worktree with git worktree add --detach ../skyglide-rc45 v0.12.0-rc.45.

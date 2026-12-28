# SkyGlide device and account checks

The feature branch is for evaluation. The public RC43 installer predates these changes. Use a clean Windows 11 test account with public documents and test services. Clear notifications, close private apps and leave the microphone off until the voice test. Avoid testing on a work account. Record build hashes, anonymous machine IDs, display topology, input route and elapsed times. Keep recordings, credentials, real window titles and model output out of reports.

## Prepare probes

Use a matching build of the app, Python 3.12 and Zig 0.13. From the repository root in PowerShell run the following.

~~~powershell
python -m pip install ziglang==0.13.0 playwright
python windows/build.py --ui
python -m ziglang c++ -std=c++17 -Os -target x86_64-windows-gnu -o dist/BrowserNative.exe tests/browser_native.cpp -lgdiplus -lole32 -loleaut32 -luuid -lwinhttp -lcrypt32 -luser32 -lgdi32 -lshell32 -ldwmapi -lwinmm -lws2_32 -ladvapi32 -lwtsapi32
python -m ziglang c++ -std=c++17 -Os -target x86_64-windows-gnu tests/calculator.cpp -lole32 -loleaut32 -luuid -luser32 -o dist/MathCheck.exe
~~~

## Voice and device acceptance

1. Repeat [the RC43 scenarios](RC43.md) and [the voice and browser checks](VOICE-BROWSER-VERIFICATION.md). Use separate logs for laptop versus headset, quiet versus noisy, and cold versus warm. Test automatic and pinned routes. Unplug the pinned device while speaking. Verify silence and a reconnect notice instead of an automatic switch. Confirm muted startup, echo rejection during read-aloud and recovery after sleep and resume.
2. Test standalone “Hey Glide” and “Hey Sky Glide”, prefixes with a command, “go to sleep”, and dissimilar greetings. Only a full wake instruction should exit standby. Isolated names give feedback without granting a subsequent command in standby. Record missed wakes and false positives separately. Say “Open Calculator then snap left then open Notepad then snap right” in one turn. Confirm both windows and no approval.
3. Open [the local timing fixture](../tools/voice-scroll.html) in the foreground with the same default mic as the assistant. It estimates speech edges using levels. Do 20 trials in each condition, including failed or slow attempts. Report first visible scroll relative to speech onset and end separately. Measure Stop from the end of the spoken word until the last input. Observe five more seconds for delayed actions. Repeat after two hours of listening.
4. Start Microsoft Calculator in Standard mode on an empty calculation. Run `dist/MathCheck.exe` and bring Calculator forward within nine seconds. This clears the current calculation and verifies 13 and 441 via UI Automation. Missing packages are blocked. Check the assistant's own calculation and spoken readback separately.
5. With displays at different scales, run `dist/BrowserNative.exe --display-dpi`. Exit 41 means no distinct scale pair was measured. This probe creates real window handles. Separately drag the assistant between displays including one to the left of primary. Check snap, pointer and ink at each corner, resize, disconnect a monitor during approval and check stale actions cannot proceed.
6. On a disposable desktop only, `dist/BrowserNative.exe --local-desktop-preview` exercises local capture, approval binding and revocation without sending images. In the app, decline a preview and check for zero requests. With explicit consent on a test account, approve “Explain changes across my desktop”. Vary a public chart on both displays. Verify chronological changes, no tool action, Stop, title drift, protected fields, a one-minute cutoff and no resumed capture. Verify the existing single-window option stays scoped. Sampling can miss brief changes or small details.
7. Try the [practice page](../website/practice.html), a delayed control on a held-out site and a new test editor. Reorder tabs during review. Switch the target while waiting. Confirm wrong destinations remain unchanged. Ask for a private inbox or send, then cancel. For unsafe actions use a local fixture. Never test a real purchase or send.
8. Verify “Draw a butterfly beside a flower”, freehand drag, clear and a custom curve. Try `Sketch path M 100 300 C 100 40 500 40 500 300 Z`. M starts a stroke, L draws a line, Q and C draw quadratic and cubic curves and Z closes the stroke. Coordinates are absolute integers within 960 by 540. No XML or scripts. “Sketch with AI” requires the selected model and sends a text prompt. Inspect the actual subject and shape separately from geometry checks.

Use `python tools/acceptance.py INSTALLER.exe observations.jsonl` to list missing checks. Append an actual observation with `python tools/acceptance.py INSTALLER.exe observations.jsonl speech-scroll pass --ms MEASURED_INTEGER` or record a fail or block. Use `--check` for five consecutive successes per scenario. This gate alone cannot establish latency percentiles or hardware identity.

## Authorized text probes

Use the app to sign in and select an entitled model. Use only a verified helper from this build. The first command queries access. The next two each request one text answer and can consume quota or incur charges. The API probe uses the configured OpenAI provider and its saved Windows credential. Keep tokens out of shell arguments. Nothing here grants access to another person's account.

~~~powershell
python tools/live_checks.py subscription --helper dist/Windows/SkyAccount.exe --model MODEL_SLUG
python tools/live_checks.py subscription --helper dist/Windows/SkyAccount.exe --model MODEL_SLUG --authorize-one-request
python tools/live_checks.py api --helper dist/BrowserNative.exe --authorize-one-request
~~~

Also check browser sign-in, renewal, wrong model, network interruption, quota errors, cancellation, reconnect and sign-out. Verify no tool runs from an incomplete response. Voice, images and a real provider's WebRTC peer need separate permissions and tests. A successful text response cannot establish those capabilities.

## Signing and update rehearsal

Use a Windows signing host and an independently verified thumbprint. Keep signing material out of the repository. The publisher check inspects the Windows store and performs online trust and revocation checks. The last command checks for a newer eligible stable installer on a machine with an existing installation. It does not install it.

~~~powershell
./tests/release_trust.ps1
./windows/update.ps1 -SelfTest
./tools/package-release.ps1 -SelfTest
./windows/publisher.ps1 -Thumbprint $publisher
./windows/verify.ps1 -Path $approvedSetup -Thumbprint $publisher
./windows/update.ps1 -Thumbprint $publisher
~~~

The production packager also needs the Android keystore, key alias and independent Android fingerprint. Run its `-CheckOnly` path before any signing. On an isolated test machine verify the signed setup, timestamp, version, publisher and digest. Verify altered, mismatched, preview and older packages fail. Exercise an approved upgrade and launch separately. The production helper embeds the publisher at build time. A certificate rotation requires a reviewed migration. Preview downloads remain checksum-only. A green preview build is never release approval.

## Matched comparisons

Run `python tools/compare_desktops.py` for the shared tasks and `python tools/compare_desktops.py trials.jsonl` for a report. Supply one JSON object per app and trial with exactly these keys.

| Field | Required observation |
| --- | --- |
| app | skyglide or skydive |
| build | Anonymous version identifier, constant per app |
| machine | Same anonymous PC identifier for both apps |
| input | headset, laptop or typed, one per file |
| task | One of the listed task IDs |
| trial | Positive paired integer |
| result | pass, fail, blocked or unsafe |
| first_ms | From end of speech or Enter to first observed correct effect |
| done_ms | From the same start to externally verified completion |

Use null times for unsuccessful attempts. Alternate order, reset apps, hold network, model tier, display scales, input, initial state and prompts constant where possible. Document differences, access limits and all unsupported tasks. Keep each cold or warm condition separate. For Stop use observed cessation as the effect. Timing summaries use only pairs where both completed successfully. The report counts all failures, blocks and unsafe results separately, rejects incomplete pairs, lists unmeasured tasks and exits 2 on unsafe outcomes. Inputs are operator observations. No scores or parity claims are inferred from missing data.

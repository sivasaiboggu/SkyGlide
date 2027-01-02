# SkyGlide rebuild · 29 December 2026

## Milestone 0 · baseline and diagnosis

Backed up [28c791b](https://github.com/sivasaiboggu/SkyGlide/tree/backup/pre-redesign-28c791bd) before editing. The homepage and README point to RC45. Later commits include changes to microphone routing, consent and Android toolbar selection. Identify the installed build before attributing any symptom to current source. The previous [build](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52367433055) was cancelled. The [site check](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52367433070) explicitly skipped publication because the Cloudflare credentials were missing.

**Decisions.** English first, then Hindi, Telugu and mixed speech. Hard monthly ceiling ₹0. No paid calls, no external requests with user content during this audit. The present release does not enforce this ceiling globally. A locally stored Gemini key cannot prove billing is off. The rebuild must default to local speech and execution, block unverified billable routes and label unavailable capabilities. Never send a key in chat. Keep screen and microphone data in memory and require separate permission before transmitting either. No production UI changes until preview approval.

### Windows findings

1. The bar has separate local, guide, text-provider and screen task paths. A successful connection or a preview does not imply executor access. The review flow can stop before any input. No general dry-run flag was found in the shipping UI or host. See ui/glide.js and ui/gemini-preview.js.
2. Ctrl+F8 passes local:en even with local:te selected. The panel also cancels on key release before soundStart. Neither condition explains every English recognition failure. A quiet input, wrong endpoint or slow startup still needs a real-device trace.
3. “Open the notes app and type hello” first dispatches installed/notes. “Open Notepad then type hello” dispatches open/notepad. The Windows emptyNote bridge requires official Notepad with an empty editor and valid target. The first request can fail at launch or fail to qualify for verified writing. Keep that guard. Resolve Notes before launch and verify the actual text before reporting completion.
4. The subscription, temporary voice token and Gemini task routes use separate credentials. The direct Gemini worker names gemini-4-live, while ui/gemini-live.js uses a different name. Verify each route against the current service before enabling it. Do not apply OpenAI's 24 kHz format to all providers.
5. Physical input selection, OS permission, real peak, device format negotiation, connection, key, rate limits and model response remain untested. The controller can deliver synthetic final transcripts to an executor adapter. This proves neither native input nor speech accuracy. A previous Linux replay of the base decoder produced incorrect low-confidence Hindi and Telugu drafts. Keep weak hypotheses out of automation.

### Android findings

HomeVoice checks unlock state, permission and recognition service availability. A missing service stops the turn. Cue needs an enabled Accessibility service, the same active window and an eligible target. The toolbar route looks for a unique native control and rejects web content. It cannot enumerate a Windows-style tab strip. Screen tasks need Android 11+ in this code. Retain the Android 8+ install baseline, report optional features per device, and test restricted settings, battery restrictions, rotation, keyboard and lock. No phone or physical microphone was attached.

### Commands and results

Run from the repository root with Python Playwright and CHROME set to a compatible Chromium executable. This run used Chromium 133 after the system launcher failed to find its binary.

~~~text
node --test tests/*.test.js
tests 141   pass 141   fail 0
CHROME=/tmp/chromium python tools/route_audit.py
open the notes app and type hello ['act', 'installed', 'notes']
open notepad then type hello ['act', 'open', 'notepad']
Ctrl+F8 with local:te ['mic', 'hold', 'local:en']
python tests/voice_dispatch.py
PASS 20 delayed launches interrupted by Stop without a later snap
PASS 24 single voice routes, changed partial, typed steering, target review and stop
python tests/voice_handoff.py --controller
PASS controller / Chromium / textarea ['chrome', 'github', 'notepad', 'readback'] final to readback ms 775
python tests/browser_tasks.py
PASS Chromium tabs, local results, real DOM click and scroll, Send cancellation and private tab review
~~~

The Playwright Stop-to-bridge median was 8.85 ms, p95 16.4 ms and max 23.5 ms. The 775 ms sample starts with a final transcript. Neither measures human speech or physical stop. The native handoff test without --controller could not start here because the installer-generated request.wav and Windows DLL were absent. Ran check_gemini(browser) from tests/gemini_panel.py with the offline bridge, including consent refusal, cancel, stale reply and task routes. No paid model was contacted.

### Reference comparison

All twelve repositories cloned successfully. Revisions below identify the snapshots inspected. No reference source, model, executable or logo was incorporated. Keep upstream notices if code is reused later. Test counts refer only to the selected suites.

| GitHub repository and revision | License found | Decision and evidence |
|---|---|---|
| sivasaiboggu/freedive 4409ab8 | MIT | Adapt recognizer selection and setup checks. python -m unittest test_smoke passed 27 mocked checks. |
| Kryzern/Nyx 9a606ff | README says undecided | Reimplement early cancellation by turn ID independently. No redistribution. |
| Alezander9/OpenDive 197cf70 | MIT | Evaluate Sherpa and Silero end-of-speech detection. Windows and Darwin bindings, no Go test files found. |
| 95percentile/awesome-skydive 2d91889 | CC0 1.0 | Discovery index only. No runtime. |
| ZeroTheGOAT/zero-dive 261d2b5 | MIT plus third-party notices | Study early motion and revocation. test_early and test_script collection failed on Linux WinDLL. |
| OmesDev/Airspace 4896fec | No root license found | Compare selected-device 16 kHz capture. Write independently. |
| MiG-NJU/MiniSkydive 3c226be | Apache 2.0 | Study local Android recognition and session isolation. Four Windows command tests passed with fakes. |
| Anil-matcha/open-skydive 6bfd3c2 | MIT | Reuse protocol validation ideas and stale partial test cases. Eleven command and stale voice tests passed. |
| saadkamal/opensky 092e73f | MIT | Adapt explicit outcome and approval checks. 39 Node approval tests passed. |
| Abhishek764/opensky 75002a0 | MIT | Compare local routing and interruptible speech. 62 command and fake speaker tests passed. |
| dimivelev/droiddive-android ece835e | Apache 2.0 and separate font notices | Study PCM16 capture and tool boundaries. Android source inspection only. |
| ashishiice/skydive-android 9191704 | No root license found | Inspect SpeechRecognizer and gesture lifecycle only. No APK installed. |

[Skydive controls](https://help.openai.com/en/articles/20001745-using-skydive-on-mac-and-windows) distinguish action speed from model speed. Implement local pacing independently. Do not promise proprietary speed, quota or equivalent reasoning. [Google Play policy](https://support.google.com/googleplay/android-developer/answer/10964491) restricts autonomous Accessibility use. Do not assume store eligibility. [Gemini Live documentation](https://ai.google.dev/gemini-api/docs/live) identifies the service interface. Actual project access and free quota remain unknown.

## Next gate

Get preview approval and device results. Start Windows Doctor in C#/.NET and WinUI 3 with native capture and input adapters. Follow with Kotlin and Compose. Preserve the previous build for comparison. Doctor must distinguish skipped, blocked, failed and passed, with no key, transcript, audio or screenshot in logs. Keep model calls blocked at zero cost unless the route is demonstrably free.

Milestones 1–10 remain open. See [acceptance matrix](docs/REBUILD-CHECKS.md). No installer, store release or deployment is implied by this diagnostic commit.

## Milestone 1 · Doctor implementation and field gate

The owner approved the preview. This first increment instruments the installed Windows capture path so the test exercises the same endpoint, recognizer and router as the current bar. The C# shell migration is still open. Setup and Settings now show elapsed stage timings, with no retained transcript in Doctor. Test mode stops before execution. Ctrl+F8 respects a selected speech profile. The narrow English Notes app alias now targets Notepad, preserving the empty-document guard.

On Android, open Microphone test. Check input availability, permission, local speech, Accessibility and battery status. Record and replay tests PCM capture. Check English speech uses only the Android on-device service and never dispatches a command. Permission alone starts neither test. Older phones without that service still have the PCM check and typed input.

Local checks passed with 141 Node tests, the voice dispatch fixture and the packaged panel route audit. The latter now asserts both Notepad routes and the selected Telugu profile, and injects successful and timed-out Doctor events. No paid requests. External key and model checks are intentionally skipped to respect the zero budget. Real device results, production cost enforcement, UI migration, release and deployment remain open.

## RC47 · software track

Physical acceptance deferred by owner. Keep the installed Windows C++/WebView2 host and Kotlin/Compose app for this preview so the existing native accessibility, cancellation and readback tests exercise the shipped paths. No C# port or Skydive speed claim.

* Windows defaults to the single-row composer with phase feedback, a bottom anchor and a remembered drag location. The native capture loop silences samples after push-to-talk release. The panel now waits 250 ms for late onset events before treating release as a silent tap.
* Android adds long-press to request speech instead of disabling Accessibility, a drop target to hide the bubble, and animated status borders. Voice still requires OS permission.
* Gemini screen tasks require individual sharing approval. Confirm a project with billing off. Quota errors stop without retry. The screen worker and Android client limit counted attempts to 100 per device per Pacific day. The user declaration is not a remote billing check. This does not cap independent provider tools.
* Local checks include 141 Node tests, 25 Python Gemini tests, the panel, simulated interruption, delayed onset and stale final suppression. Live Google calls, long physical sessions, production certificates, mixed-DPI hardware and the 60-run acceptance matrix remain unverified.

## 30 December 2026 · RC47 publication

[RC47](docs/RC47.md) built from 08cb7b9. All release checks including both Android emulator jobs passed. The installer and APK were published and downloaded for checksum verification. The release workflow reported a successful Pages job but its log explicitly skipped Cloudflare publication because credentials were absent. This is not evidence of a live site update.

The first long replay was interrupted by an environment restart. The new dedicated workflow preserves the minute samples outside the workspace. Run python tests/notes_replay.py for five typed and five simulated final-transcript trials. The local disposable editor passed all ten trials. This does not prove microphone recognition.

### Production and endurance results · 30 December 2026

Published the tested [site](https://skyglide.pages.dev/) to the existing Cloudflare Pages project using dashboard upload. Cloudflare accepted 47 of 47 files. The live page displayed RC47 and both primary buttons matched the [verified download URLs](docs/RC47.md). Automatic Pages deployment still needs the repository credentials.

* [Website verification](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52598903452) passed. The local site tour passed at seven widths from 360 through 1920 pixels, including FAQ filtering.
* [Installed preview](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52599408131) passed the pinned digest, build attestation, development signatures, installed file-operation cycles, responsive app and uninstall checks. [Build and check](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52599408092) passed all seven build and test jobs.
* [One-hour replay](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52598903513/job/162759372385) completed in 3600.826 seconds. It counted 16,737 simulated actions, 419 recoveries, 1,303 opens and matching closes, and zero controller errors. Both Notes variants passed five times. After minute ten the collected renderer JS heap ranged from 3,915,172 to 4,135,756 bytes and ended at 3,915,172 bytes. There were 94 listeners throughout that interval. No sustained heap growth was apparent. The 61 samples exclude native audio, process RSS and the Android service.
* Live provider quality, real microphones, physical acceptance tasks, production signing and complete cross-platform feature equivalence remain open. See the [capability matrix](docs/RC47.md#evidence-and-limits).

## 31 December · voice recovery, evidence and privacy

The baseline is [5c10d59](https://github.com/sivasaiboggu/SkyGlide/tree/backup/rc47-5c10d59-before-redesign). RC47 remains the public build. Read this entry before the earlier RC45 snapshot. Production microphone and phone tests are deferred.

- Windows continuous mode could route a timeout explanation as a request and leave a dead microphone selected. It now restarts the local stream, clears suspended work and excludes events from earlier realtime sessions. A new regression injects a timeout during continuous capture.
- In both Gemini action paths, model speech could report success after mere input dispatch. Only native text readback can produce a verified-text receipt. Other actions explicitly leave the effect unverified. Read-only guidance remains separate.
- Android now rejects password nodes before reading their labels, stops on missing children in a sharing scan and checks privacy and window identity after text entry.
- Local runs of node --test tests/*.test.js passed 142 tests. python windows/build.py --ui succeeded. The local Chromium launcher is missing its executable. Hosted panel, Windows and Android results must be checked on the corresponding revision.

### Native diagnostic and Notes

See the [design review, reference audit and exact commands](docs/REDESIGN.md). The new C# diagnostic is independent of the installed controller. The Android foreground Notes path requests a blank editor without passing text through the intent. It uses a package allowlist, a unique name, empty-field checks and readback. An existing note body is never intentionally overwritten.

Hosted tests caught a shadowed Windows result in the first change. The corrected [panel run](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52824592282) passed the two-step test. That run then exposed a prohibited dynamic evaluation in the new test itself. Poll the existing capture counter with Playwright while keeping the page security policy intact. Physical tests, product redesign approval, live providers, production signing and a matched comparison remain open.

### Signal checks and Android draft fixture

The hosted run for 9920610 passed the packaged panel, voice dispatch and route audit. The later Android change checks the three-second PCM recording for silence, constant offset and clipping, and binds a route even if Android first reports it after recording starts. An Android instrumentation case uses a disposable EditText, the foreground plan compiler, ACTION_SET_TEXT and literal readback. It bypasses speech recognition, app discovery and system service binding. Do not report it as a third-party Notes run. The Windows diagnostic is a source tool outside the installer.

### Optional realtime voice

For the OpenAI one-session WebSocket path, use gpt-transcribe after server VAD commit. The [transcription guide](https://developers.openai.com/api/docs/guides/realtime-transcription) excludes server VAD for gpt-live-transcribe. A change of model alone would break the speech-start and commit protocol. Reject malformed or duplicate final messages. Align the optional [Gemini ephemeral session](https://ai.google.dev/gemini-api/docs/ephemeral-tokens) with gemini-4-live. Interim captions can update the preview and stop work, never authorize input. Sessions still require explicit activation. The API key screen-task route is separate. No provider traffic was used.

Local checks passed 143 JavaScript tests. The next release must include the main changes before updating preview links. Do not infer live model access, capture quality or device speed from mocks.

### 31 December 2026 · bounded Windows realtime turns

Verified main and backup/pre-bar-77f4fbb both at 77f4fbb. Reviewed the MIT [BlueSki Windows entry](https://github.com/gvbytes/BlueSki/blob/b31f2147db828785e66545f478df1b819bfda8b1/windows/src/app.rs) and its separate readiness checks. Retain the current host during diagnosis so a rewrite cannot hide regressions. No upstream code or assets imported. Root LICENSE checks agree with the reference table in docs/REDESIGN.md. No third-party binaries run this session.

Reproduced with fake WebSocket events and a virtual clock. After commit, a missing final transcript or command check left a pending command dispatchable even at 12,001 ms. Expire that turn at 12 s, report the missing stage, keep listening and cancel the timer on redirection, completion or Stop. This addresses the optional OpenAI session only. No provider traffic. The limit is a safety timeout, not the latency target.

- node --check ui/glide.js passed.
- node --test tests/realtime.test.js tests/gemini-live.test.js passed 10/10 after two new cases failed on the baseline.
- Native and live tests remain open. Review docs/REDESIGN.md and docs/REBUILD-CHECKS.md before UI implementation and task trials.

### Doctor · platform instrumentation pending native validation

Windows first. The separate .NET utility lists WinMM input names and indices, fails on zero devices and queues twelve 250 ms PCM buffers. It reports a peak and signal class for each returned block. A device name may be identifying. Do not post it publicly. The installed controller uses a different path. No key or network checks were attempted.

Android MicTest checks the negotiated format and separates missing audio from interrupted capture. The English check requests partial callbacks and reports readiness, speech onset, first nonempty partial and total time. A dash means missing data. Interim results never leave the diagnostic or authorize a task. Some recognizers omit callbacks. The timing measures callback delivery, not acoustic latency.

Ran the four C++17 fixtures with g++ -std=c++17 -Wall -Wextra -pedantic for tests/endpoints.cpp, tests/audio_frames.cpp, tests/duplex.cpp and tests/capture_watch.cpp. All four passed on Linux. Echo residual power in synthetic tests was 7.51142% at 16 kHz and 7.51481% at 24 kHz. These tests do not compile the C# or Kotlin changes. Local .NET, Android SDK and Gradle unavailable. No physical audio or paid traffic. No milestone sign-off.

Next gate on the working branch. Run dotnet run --project windows/Doctor -c Release -- --self-test, repeat without --self-test to list inputs, then pass --mic with the displayed index. Compare against the installed Local test and typed Open Calculator. After Windows, test Android Record and replay then Check English speech using Open Calculator. Keep keys and personal content out of reports.

### Compact Windows bar · design review

[Design sheet](docs/windows-bar-preview.svg) and [standalone state preview](docs/windows-bar-preview.html) based on PR #17 at 4729e77. The [CI run](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52897004744) passed seven jobs. 146 JS tests and 49 emulator tests on each API 26 and 35. The publishing jobs were skipped. Real audio, physical phone, live providers and end-to-end task acceptance are still open.

Compared the [BlueSki Windows controls](https://github.com/gvbytes/BlueSki/blob/b31f2147db828785e66545f478df1b819bfda8b1/windows/ui/index.html). Retain the SkyGlide logo. Proposed 48 px idle icon and 440 × 56 expanded bar. Local, Guide and Task move to More. Preserve explicit provider consent and keep Stop visible during action and review. Preview has no native bridge or microphone access. Node simulated DOM checks cover nine states, pause target, stop, route selection and Escape. Inspected SVG rendering. Local Chromium executable unavailable. Await Windows design approval before wiring into the product.

### Compact control integration · 31 December 2026

Base 88c646d includes PR #17. Added full-utterance Hindi/Telugu/English shortcuts and negative tests on Windows then Android. Keep the existing Win32/WebView2 bridge for release compatibility and Kotlin on the phone. The inline bar now requests 440 × 56 with a 48 px logo inside a 52 px collapsed window. Click the logo to fold when idle, drag to move, use the three dots for the next request type and settings. Default and Fastest use existing measured input pacing, with no model-speed claim. Local sequences have pause and resume with a 15 s timeout and an additional cancellation check after arming. Never continue if input preparation crossed a pause.
Local targeted JS tests passed 13/13. Hosted panel, native and emulator validation pending. Device, provider, real mixed-speech accuracy and task acceptance remain open. No paid traffic.

### Input recovery, verification and monthly limits

The first compact-panel build passed packaged UI, simulated voice dispatch and native browser tests. The following changes require a new run.

- Windows waits for the same pinned endpoint after a disconnect in continuous local mode. Duplicate display names do not authorize another input. Stop cancels the poll. Legacy device indices still require reselection. Read back only newly filled, originally empty Notepad editors. A mismatch fails without replaying the write.
- Windows hosted text requests now reserve against daily and monthly caps. Zero or missing limits block requests. Interrupted streams keep their reservations. The first monthly total includes available daily history. This estimate cannot cap external voice, Gemini screen tasks or other applications.
- Android collapses the route selector into options, uses one send/mic/stop button, follows system theme for the command row, and supports faster local pacing while retaining screen checks. Android Gemini attempts are counted across models and retries, defaulting to zero until configured in Models. The app cannot verify cloud billing.
- Local build python windows/build.py --ui passed. node --test tests/*.test.js passed 14 targeted tests in the partial working copy. Physical mic, full task benchmark, real provider latency, one-hour endurance, trusted signing and deployment remain pending.

### Compact controls · additional regression gates

See [install instructions, feature matrix and device steps](docs/COMPACT-CONTROLS.md). The new optional Windows budget lock blocks external assistant requests, Nyx, LiquidLilly launch, Gemini screen sessions and temporary-token voice in the panel. Text limits and on-device recognition remain separate. Android suppresses potentially sensitive interim captions. Added offline tests for zero monthly limits, budgeted reservations, the blocker and five typed plus five simulated spoken Notes trials. Baseline RC47's wall-clock simulated hour is not evidence for this revision. Retain physical acceptance as an explicit gate.

### Android review regression

17ba2d7 passed 148 JS tests, the two 5/5 simulated Notes paths, late pause and pinned-input tests, hosted browser checks and Android packaging. Both emulator suites caught the same failure in launchAndReviewDoNotOpenTheMicrophone. The compact bar hid the editor during review. Keep it visible with Stop. Editing revokes the pending approval, including during countdown. Keyboard submission cannot approve the previous task. Remove automatic approval of consequential actions from Home and the floating requester. Old automatic preferences fall back to Ask. Keep explicit denials. Rerun the original test with additional Stop and pacing assertions. Added a Hindi new-tab variant uncovered in parser trials.

### Physical trial scoring · companion tools for 1c5cbe1

The legacy Windows Stop check accepted up to 499 ms. Tightened to 200 ms inclusive. Added tools/device_trials.py for the independent 20 × 3 matrix on each platform. Blank trials prevent acceptance. Unsupported tasks count against the target. A single unsafe result blocks the suite. SHA-256 binds each sheet to one package. See docs/REBUILD-CHECKS.md. Native Chrome and Edge, clipboard restoration and exact blank Notepad readback passed in run 52946059774. Local Python discovery passed 13 tests with synthetic scoring inputs. No physical trials were counted.

### Emulator handoff

Run 52946059774 passed 148 JS checks, native browser/Notepad probes and Android 8 (49/49). Android 15 passed 48/49 including the repaired review path. FocusDeviceTest aborted with no Compose root. During its bounded wait only, allow zero roots between activities and require exactly one matching node before interaction. Keep all action, draft, cancellation and permission assertions. Include the trial scorer with the test fix. Recheck both emulator suites.

### Automatic start and in-app speech · 31 December 2026

Backed up 713b9e9 as backup/before-auto-713b9e9. Its seven build jobs passed, including both emulator suites, with publication skipped. No physical results. Main remains 77f4fbb.

Windows Start now enters the bar directly with the Windows input, automatic recognition, continuous listening after a mic tap, sharing off and the unmetered provider lock enabled. Customize retains the full setup path. Ordinary startup preserves an explicitly pinned microphone. Give slow capture 12 seconds to start, recover WinMM interruptions, honor the configured language on hold and request an earlier disposable preview. Uncertain short Hindi/Telugu phrases get an independent full-context decode. Only a matching confident second result can qualify for the normal action gates.

Added mixed-language note and site phrases and named-field drafts. Android accepts scoped app navigation with “and” and retries missing automatic on-device locales without changing services. Rate-limited continuous recognition waits 30 seconds. Device-specific microphone access, recognition quality and latency remain unmeasured. No cloud billing tests or production release.

Local commands passed with python windows/build.py --ui and node --test tests/*.test.js (16 targeted tests). Check CI for the packaged first-run test, field readback and two new Android checks.

### Browser selection, redirection and direct dictation

Run 52950444430 passed native Chrome and Edge and the Android build before the following changes. Rerun the complete workflow for this revision. The new Windows check holds an old launch, says “Instead open Paint” and verifies no leftover snap. Preview words may pause a task. An explicit final correction restarts through normal safety checks. Web aliases match only known whole domain names.

Android supports a site search in a named Chrome, Edge, Firefox or Brave package. Inspect the encoded Intent in emulator tests. User queries cannot override the host or select an unlisted browser. Empty-field dictation now checks the exact resulting text against the original non-password control and never repeats a write. Notes fixtures check both accepted and mismatched text. Local JS tests passed 17/17 including 16 browser/site combinations and spoofed domains. Native Android, speech hardware and live site results must be counted separately.

### Decoder timing follow-up

5508036 passed all seven jobs and both Android suites (52 per API). Synthetic Windows English matched 32/32 including review-only transcripts. The browser replay met one second only 12/20 times. Its slowest decode took 2099 ms of 2306 ms. Hindi and Telugu navigation samples remained uncertain or empty. Full-context retry on the optional small model took roughly 15 seconds for some short turns. Retain the confidence checks. Bound the retry context, supply localized vocabulary on that retry alone and use process affinity to keep CPU capacity available for capture and rendering. Report decoder timings separately on the next replay. Cross-run changes on hosted machines cannot isolate the contribution of each change.

### Local speech recovery and multilingual site commands · 1 January 2027

Backup branch backup/before-speech-3d6cb37. Previous run 52953904113 passed 151 JS tests, both 52-test Android suites and the synthetic English scroll replay 20/20 under one second. Hindi and Telugu audio remained uncertain. Language-aware parsing cannot repair a misheard waveform.

Windows invalidates a stale decode on new speech onset. Automatic mode can retry a short weak final once using Whisper language detection on the same in-memory samples. Only a fixed navigation or launcher suggestion may be exposed. The alternate is never promoted to an action. Edit copies a suggestion into the composer without executing. New speech or five seconds dismisses it. Explicit language profiles, diagnostics and confident finals skip the retry. Android 14+ automatic on-device speech requests high-precision switching among English, Hindi and Telugu. Unsupported settings or missing models can fall back to the current language before trying other local packs. Fixed language and system speech keep their original routes.

Both platforms recognize browser and site names in Hindi, Telugu and mixed English requests. Local JS discovery passed 18 tests. The UI build and C++ audio tests passed. Require hosted builds and emulator checks plus independent hardware recognition tests. No API keys, paid traffic or live third-party accounts used.

### 2027-01-01 • Windows recognition benchmark and follow-up

Run 53023593236 on afce518 passed all seven active jobs. 152 JS tests and 54 tests per Android emulator passed. The 20 synthetic English scroll replays measured 853.5 ms median and 930 ms maximum from speech end. All six Hindi and Telugu navigation clips were uncertain. Automatic language detection recovered zero of six and added about 1.3–1.9 seconds. Removed this second decode from production and kept the comparison in the benchmark only. Editable suggestions and cancellation at speech onset remain. Mixed-language command parsing passed separately. Speech recognition remains open for those languages. Check the PR for the follow-up build results.

### English command coverage and multilingual vocabulary

Starting point 415c196, saved on backup/before-english-415c196. Run 53025956217 passed 152 JS checks, 54 per emulator, six confident chained English phrases and 20/20 subsecond synthetic scroll replays. None of the six Hindi or Telugu navigation probes acted. Inspection showed unrelated words or blank output before routing.

Added explicit English Note and browser lookup forms plus Hindi and Telugu note and search variants. Android automatic switching now supplies public vocabulary for all three languages. Windows keeps an exact alternate navigation phrase for manual editing only. Added controller and emulator coverage and raised the chained English recognition gate from one matching transcript to five confident matches out of six. Local checks passed 20 JS, 13 Python and the C++ audio suite. Hosted results go in PR 18. Do not infer physical speech accuracy from text trials.

Run 53089250663 caught a casing regression in PhonePlanTest for an existing English Notes sequence. Preserve the original spelling through the existing sentence parser. The new forms still go through the blank-editor check. Re-run the unchanged regression alongside the new device tests.

### Verified app and browser searches

Backed up 884c66d on backup/before-verified-search-884c66d. Prior CI 53089498949 passed seven jobs. 32/32 normalized English phrases and six chains matched confidently. Hindi and Telugu navigation 0/6 actions, one correct mixed Hindi draft on the optional decoder.

Windows previously could split an installed app lookup into browser steps, or click a generic Search control before unbound typing. Route explicit app queries through a unique, empty named editor and verify the native value. Restrict browser field discovery to the active document. Add a native Chrome/Edge test with an adjacent password field, overwrite refusal and independent page readback. Check the active document URL after standalone searches. Android checks the requested package, unique native address and document before a requested follow-up scroll. No URL output is logged. Local UI build, 21 JavaScript and 13 Python checks passed. Compare a three-candidate beam on short Hindi and Telugu finals using the same confidence gate. See PR 18 for hosted results.

Native Chrome and Edge field test failed in run 53091618891. The first read can precede the renderer update. Poll the same focused non-password editor for up to 112 ms without retrying the write. Run 53092003753 passed both browser fixtures and independent DOM assertions, 155 JavaScript tests, both 58-test emulator suites, 32/32 English transcripts and 6/6 chained phrases. Scroll median 665 ms, maximum 686 ms. Three-candidate beam search recovered no Hindi or Telugu navigation actions and produced a punctuation-only confident transcript. Reverted that experiment, added a Unicode lexical check and expanded whole-utterance variants. Added Android editor checks using the emulator's accessibility tree, including ambiguous and occupied fields. Website drafts in Android browsers now require a document ancestor.

### In-app navigation and independent speech evaluation

Started at 74c076e (backup/before-speech-provider-74c076e). Earlier run 53093584885 passed 156 JS tests, 60 tests per emulator, 32 English transcripts and six multi-step phrases. Three correct Hindi/Telugu drafts on the optional model and no confident actions. Reproduced the browser parser intercepting an explicit Library → search sequence. Added bounded navigation before a single named search draft and a separate Vosk comparison on the same disposable Hindi and Telugu clips. Local UI generation and 23 JS checks passed. See PR 18 for hosted evidence.

Run 53096402349 verified navigation before a named search draft. Offline Vosk 0.3.45 with constrained vocabulary recovered two Hindi directions and the scroll word, but no Telugu direction. Free recognition produced incomplete hypotheses. Neither is safe as a general command replacement. Retain the reproducible comparison and evaluate separate IndicConformer ONNX models outside the release. Added typed GitHub search filters plus stricter duplicate-parameter checks on both platforms.

### Trilingual diagnostics · 1 January 2027

Hosted run 53097120307 tested language-specific IndicConformer CTC models on six synthetic commands. Neither model transcribed an entire command exactly. Hindi and Telugu both retained the down direction on the single-language down samples. Do not use partial directions as authorization. Keep this evaluation opt-in with SKYGLIDE_COMPARE_INDIC=1 and pinned SHA-256 digests. The models are not bundled. Android Voice Doctor now checks each language separately, with explicit pack requests when supported on API 33+. No user recordings or paid API calls.

## Architecture gate · 1 January 2027

Synced PR 18 at acaff80. The newer branch includes concurrent speech and navigation changes. Preserve them. No release, publication or one-off phrase work until the unseen Windows task gate passes. No billing and no user audio sent. Local Windows task helpers passed 14 Node checks, 26 Python worker checks and a native C++ progress guard test including 50 distinct frames, a frozen frame, a cycle and a recovery. Native, worker and UI previously imposed separate ten-action ceilings. Replace these with a six-frame rolling detector, recovery instructions on a repeated view, and a hard stop after three stalled observations. Hashes never prove task success. Keep target, consent, usage and action checks. Remaining evidence required includes live agent trials, device speech and sustained operation.

Rebased the architecture work onto 77ab13c after PR 18 closed, preserving newer UI and Android work on main. Android checks the current accessibility state before choosing a retry. Additional transport attempts do not increment the action count. Android keeps five results and six recent states. Stop after three revisited states. The 180-second Android session expiry, user consent and quota bounds remain. Android unit and emulator results pending.

PR 19 · f9e3969 hosted Windows native Chrome and Edge document drafts, stale tab rejection and Notepad readback passed in job 164494438029. Added explicit resume for short throttles on follow-up requests, guarded by the current screen, task identity and one retry per session. Sensitive approvals remain separate. Added simulated pause and cancellation tests and a two-size HTML preview check. Local 28 Python/native checks passed. These are not live quota or device trials.

### Dedicated multilingual streaming speech

Run 53120867160 passed both new quota panel cases and the 360/1024 preview interaction smoke test. Overall panel assertion still expected 20 cases after 22 passed. Corrected the count. Added a speech-only Gemini Transcribe Live 1 route on Windows (ephemeral token) and Android (consented Home draft). Verified model ID, languages, pricing and limits against Google documentation linked from docs/GEMINI-TASKS.md. No keys or provider requests used. Local tests passed 15 Node and 28 Python/native checks. Live transcription and acoustic accuracy are unmeasured.

Added docs/AGENT-GATES.md with the evidence audit, ten unfamiliar task categories and microphone checks. Added an explicit user-defined terminal condition for visible controls on both platforms. The control must be unique in two successive local reads before stopping. A missing control or planner-only success cannot satisfy it. This check never authorizes input. Local tests passed 16 JavaScript and 28 Python/native checks. Hosted results tracked in PR 19.

Run 53121407442 at cf11ced passed 162 JavaScript tests and native Windows desktop and browser jobs. Both Android emulators passed 61/62. The existing rejectLongPlan fixture repeated “scroll” eleven times. Preserve that safety regression test. Check consecutive repeated clauses independently of plan length and add a 12-distinct-step Android test. Device checks and live unfamiliar-task trials are still open.

## Independent field verification · continuation

Baseline 6e0472b passed [all seven active checks](https://github.com/sivasaiboggu/SkyGlide/actions/runs/53122578325), 162 JS checks, 63/63 Android 8 emulator cases and 63/63 Android 15 emulator cases. Synthetic English 32/32 and 6/6 chains, 20/20 scroll replays below one second, median 812 ms. No automatic Hindi or Telugu actions on the six offline fixtures. No live provider or physical microphone was used.

Found that task typing was authorized by the absolute planner step index. Extra navigation could reject the correct value or leave the focus in the wrong field. For explicitly quoted user assignments, bind a fixed list of fields and values independently from navigation. Reacquire the exact visible editor, verify it is empty and not protected, set once without a clipboard paste, read it back and stop at the last draft. The model cannot replace the text or target. Local Windows helper tests passed 18 Node and 28 Python/native cases. Added hosted browser probes with per-run field names, duplicate refusal, a password neighbor, an inactive document and independent DOM readback. No unfamiliar-task gate credit for these fixtures.

Run 53124811507 failed both Windows builds at the UIA SetValue call. The Zig header requires BSTR. Use SysAllocStringLen and release the allocation immediately after the call. Android now binds ordered assignments to exact public hints or labels, validates the live node again, checks readback and refuses duplicate or occupied targets. Added randomized widget instrumentation, parser checks and rejection of trailing commands after assignments. Local node --test tests/*.test.js passed 18/18 and python -m unittest discover -s tests passed 28/28. Hosted checks pending.

Draft guard and quota recovery. Block unexpected clicks or keyboard actions between writes. Explain site autosave in docs/GEMINI-TASKS.md. Keep the first typed task through one short quota pause when a frame is available. Require Resume and recheck the view. Do not replay audio. Local tests passed 18/18 Node and 29/29 Python/native cases. Added a hosted panel test for a first-turn throttle. No real account or device claims.

[Windows native job for 251963a](https://github.com/sivasaiboggu/SkyGlide/actions/runs/53125108264/job/164508970336) passed the randomized Chrome and Edge field, document isolation, no submit, Notepad and clipboard checks. Android test and package step passed. Emulator checks remain pending for this work. The Windows probes drove the executor with fixture inputs, not live planning.

## 2 January · resumed Step 1

At 71123a1 the Chrome and Edge job, desktop capture, Windows job, Android build and both Android emulator jobs passed. The installer job failed its separate synthetic speech to browser to Notepad handoff at exit 24, after the overlay and before verified receipt. Requested a rerun to distinguish intermittent input from a repeatable failure. Do not retry a delivered write.

Preserved in-progress speech changes. The Windows saved key can request a constrained, single-use speech token only with explicit confirmation of no billing. Android uses shared PCM format checks, optional echo and noise controls and retries initialization only before capture. Controlled tests passed 18 Node and 31 Python/native cases. No acoustic or live model score. No local GEMINI_API_KEY. Investigate Actions availability without printing credentials.

## Live planner gate

The repository owner confirmed billing is disabled. The Actions secret name exists. Added an explicit [live-check] branch-push job using only an offline, disposable Chrome document. It sends only test page pixels and a randomized public task to the production Gemini worker, applies the panel policy and verifies page state. The browser actuator here is Playwright, so this is a live planning probe only. It cannot satisfy the full native acceptance matrix. Controlled routing check resolved both the navigation label and the literal field. Local regressions passed 18 Node and 31 Python/native cases.

[Live check 53247287871](https://github.com/sivasaiboggu/SkyGlide/actions/runs/53247287871) at d54d235 passed one randomized Chrome navigation and form draft. Real Gemini Flash-Lite planning plus shipping JS policy, Playwright actions and independent DOM checks. This is not a native executor score. The earlier installer rerun was cancelled by concurrency on branch updates.

Next revision moves both actions to the Windows UIA and input bridge in a foreground disposable Chrome profile. Playwright only sets up the test, takes public page images and independently checks the result. Three trials requested. Also route unmatched ordinary requests on both platforms to Gemini sharing review when configured, leave local commands first, preserve read-only wording, and do not escalate private or sensitive requests. Windows waits no longer require input approval. Controlled tests passed 19 Node and 31 Python/native cases. Native build and emulator tests pending.

[Live Windows 53247724025](https://github.com/sivasaiboggu/SkyGlide/actions/runs/53247724025) passed 3/3 randomized navigation plus blank field drafts. Real Gemini, foreground Chrome, native input, UIA readback and independent DOM checks. One scenario type only. The disposable runner supplied the request, permissions and isolated page pixels. No physical mic, no full bar session, no Android or cross-app gate credit.

Recovery revision. When the named control disappears before dispatch, obtain a new observation without consuming the user clause. Android rechecks the session and never reopens audio. The third miss stops the task. No automatic retry after a write. Controlled checks passed 19 JS and 32 Python/native. Enabled a one-hour synthetic controller replay on this branch with heap samples and controller Stop measurement. This cannot establish real microphone or OS cancellation latency.

[Recovery build 53248143634](https://github.com/sivasaiboggu/SkyGlide/actions/runs/53248143634) at 5ac27e7 passed all seven required jobs including the installer. Android 8 and 15 emulator suites each passed 63/63. Windows controlled 15-second replay completed 70 actions with zero errors and 1.30 ms controller-only Stop. One-hour replay in progress.

Added continuation into user-specified local steps after a visible first goal, per-request Android timeout, and an isolated public Android live planning trial. Controlled checks passed 21 JS and 34 Python/native. Hosted and live validation pending. No release.

341ca38 live Android job 53250052474 failed in setup before Gemini or the emulator started. Fixed SDK command discovery, added sanitized test location diagnostics. Automatic waits now keep the current instruction on both platforms while retaining the stall budget. Explicit waits consume their own instruction. Controlled 22 JS and 34 Python/native passed. Hosted checks restarting with this change.

[Build 53250293055](https://github.com/sivasaiboggu/SkyGlide/actions/runs/53250293055) at a470f34 passed all seven required jobs. Windows 168 JS checks, controlled double-read local handoff, Android 8 and 15 emulators 64/64 each. [One-hour replay 53248138896](https://github.com/sivasaiboggu/SkyGlide/actions/runs/53248138896) at 5ac27e7 passed after 3600.92 seconds with 16689 simulated actions, 1300 opens and closes, 418 recoveries, zero errors, 1.2 ms controller Stop and final post-GC heap 4374256 bytes. This tests the controller with injected events only.

Android live run 53250289964 timed out waiting for ADB. Aligned boot options with the passing API 35 emulator suite and added immediate diagnostics on exit. Added plain English named drafts, unquoted visible goals, verification of already-visible targets, six Windows public practice cases and 30 synthetic speech trials. Local controlled subset passed 24 JS and 35 Python/native tests. Next check live jobs and rerun hosted regression. Do not release.

[Live probes 53288977614](https://github.com/sivasaiboggu/SkyGlide/actions/runs/53288977614) at a609f9d. Live Gemini Transcribe with synthetic eSpeak input through the Windows router scored English 6/10, Hindi 0/10, Telugu 0/10. Several requests returned no final transcript. These are failing synthetic scores. The Android emulator could not locate sg.ini, so no live Android result. The standard Android build, browser checks and desktop capture passed.

Added optional en-IN, hi-IN and te-IN hints while keeping Auto for mixed speech, synchronized Windows grants and socket setup, and separated live language probes. Aligned Android virtual device directories. A voice-plus-screen turn now accepts 45 seconds with idle detection and updated consent. Android skips repeated identical live images. The task loop continues after that microphone turn. Controlled 25 JS and 36 Python/native checks passed plus g++ audio_frames.cpp, including a 22-second voiced fixture, clipped input and 720000 accelerated frames. Next inspect hosted and live results. Physical tests remain open.

[Live Windows a609f9d](https://github.com/sivasaiboggu/SkyGlide/actions/runs/53288977614/job/165028830526) completed 12/18 public practice trials. Navigation 18/18, quoted and plain and slow 3/3 each, distraction 2/3, reordered 1/3, two fields 0/3. [Hinted speech at 5f7e08a](https://github.com/sivasaiboggu/SkyGlide/actions/runs/53289581177) scored 6/10 English, 6/10 Hindi and 9/10 Telugu using live synthetic audio. Several first partials exceeded 500 ms. Android booted but the next step lost the adb path. Fixed PATH persistence.

On both platforms send the next user-supplied draft assignment as a planning hint while retaining all independent write and readback checks. Added a compact Android progress panel with Change, Stop, review and a 48 dp target test. Change cancels the old session before opening the composer. For single-language transcription use local speech endpoints. Auto retains server detection. Local 26 JS and 37 Python/native tests passed. Hosted regression and live probes pending. Earlier PR runs superseded by the new commits are not release evidence.

[81baeb8 live results](https://github.com/sivasaiboggu/SkyGlide/actions/runs/53290031683). The Windows Chrome public suite improved from 12/18 to 18/18 using the pending assignment hint. Six scenarios repeated three times, separate from the full task matrix. Synthetic speech delivered one final transcript per trial, English 6/10, Hindi 10/10 and Telugu 8/10. The live API 35 emulator navigated correctly but rejected an incorrect second proposal at LivePlannerTest.kt line 137. No draft was entered. The test had omitted the pending assignment hint. The live test and application now share planningPrompt.

Added a Chrome-to-Notepad probe with a randomized public destination and private local tail, early-draft refusal before explicit navigation, UIA password filtering before caching names, and speech domain vocabulary. The synthetic English voice is en-US and now uses the matching US hint. Keep en-IN available for Indian English. Controlled 27 JS, 38 Python/native passed. Next run live handoff, emulator, speech and all PR checks. Physical scores and deployment remain gated.

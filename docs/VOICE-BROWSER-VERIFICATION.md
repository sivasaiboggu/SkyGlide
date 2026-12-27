# Checking voice and browser control on main

This audit started at [59120be](https://github.com/sivasaiboggu/SkyGlide/commit/59120be0c65162ed10b4b86e11770d5b9dd4cc9e). The [RC42 release job](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51976338464) published from `065931e`, already 18 commits behind that baseline. At the start of this audit the website and README linked to RC42. See the [RC43 report](RC43.md) for newer results. A push to main runs checks. Publishing and the subsequent Pages deploy require separate release steps. The Windows development signature, unsigned compatibility installer and temporary Android signing key do not provide a production update chain.

## Verification boundary

| Area | Reproduced | Still open |
| --- | --- | --- |
| Browser | [Native Windows test](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52110875176) exercised Chrome and Edge with renderer accessibility forced on. The named button was invoked, a page tab imitation was ignored and a heading became visible after 2,048 and 2,036 pixels of scrolling respectively. The shortcut moved a live Outlook fixture tab from third to second. The old selection failed and a fresh selection succeeded. | Other browser builds, default accessibility settings, extensions, real mailbox and private profiles |
| Multi-step actions | [Controller and desktop runs](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52110875268) used intercepted navigation, delayed controls, wrong-role targets, simulated launches, cancellation of Outlook, Allow and Pay, and a native desktop walkthrough. One simulated session completed 70 actions with two retries in 15.97 s. | Unseen sites and applications, signed-in planners, real permission dialogs and provider interruptions |
| Drawing and vision | Freehand strokes, undo, flowcharts and both exports were exercised in the sketchpad. Windows ink uses separate overlay rendering. Local observation is bounded to one minute. Reviewed remote observation can send up to six sampled stills in that period. | Arbitrary desktop drawing, continuous video understanding, moving windows between physical displays |
| Android | Device tests use Android accessibility nodes from an isolated application, including a WebView imitation. Package checks use separate browser fixtures. Tab commands use visible native controls. | Chrome and Edge installations on phones, OEM recognition, Bluetooth routing and real service permission behavior |

## Changes after the baseline

- “Wait for the link Continue or Next then click it” checks for one exact matching link. A fresh document observation must confirm the same window, title, role and label. The model-assisted path carries the observed role into native invocation. Neither a waiting step nor an unchanged screen proves the user's goal was reached.
- “Go to sleep” in an active continuous session requires “Hey SkyGlide” with each subsequent command. “Hey SkyGlide, wake up” restores normal routing. The mic remains active. Stop takes precedence even if a draft is uncertain. Streaming provider tests use simulated sockets.
- Android supports a clickable menu row with a non-clickable text child. The runner looks up the unique row again before acting. Missing IDs, conflicting labels, private targets and hidden or ambiguous controls can prevent navigation. Android uses its tab picker, with no dependency on a Windows-style tab strip.
- The existing Windows speech chooser can use separately installed Small weights in English, Hindi or Telugu. The optional file is `%LOCALAPPDATA%\SkyGlide\models\ggml-small-q5_1.bin`. Discovery checks size. The engine checks the pinned SHA-256 before loading. No new weights are downloaded by the application. Choosing Small can increase decoding time.

## Timing and recognition protocol

The Windows job synthesizes English commands, and the Linux job generates Hindi, Telugu, mixed-language and unrelated speech with eSpeak NG. The installer test runs the packaged decoder. A draft never counts as a confident command. Inspect both the language probe output and the controller action for each clip. No action is the correct outcome for silence or unrelated speech. A missed command is a recognition failure even when the safety check passes.

`tests/voice_latency.py` replays the conditioned 16 kHz “scroll down” sample with 180 ms of lookahead, waits for at least the normal 650 ms endpoint, passes the real decoder output through the packaged panel, and checks for positive scroll position in Chromium. Segmentation is precomputed. The second timer includes the file region after artificial pre-roll. This excludes device startup, mic capture, the native input bridge, competing preview decodes and display scanout. The [physical timing page](../tools/voice-scroll.html) and [device protocol](WINDOWS-VOICE-CHECK.md) cover different measurements. There is no paired Skydive benchmark.

### Reproduced checkpoints before adaptive decoding

The [afa4d68 run](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52112077485) passed 25 device tests each on Android 8 and 15. It exercised five simulated scales including 175%. Chrome and Edge also passed the [native tab and scroll test](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52112077517). The modern Windows Calculator was unavailable, so native arithmetic was skipped. The listening simulation completed 71 actions and two recoveries with no dispatch errors in 15.99 seconds.

The English decoder at that checkpoint got 32/32 normalized transcripts including drafts, 28/32 exact confident matches and 6/6 low-gain commands. The synthetic end-to-scroll median was 1,145 ms and p95 was 1,214 ms over 20 trials. A previous shorter context got a median of 864 ms over seven trials but missed two isolated wake phrases. Different hosted runners prevent a controlled speed comparison.

None of six Hindi, Telugu and mixed-language commands worked with the bundled Base model on this synthetic set. Three unrelated clips produced no actions. Repeating weak speech with a vocabulary prompt added delay without recovering a command. That retry was removed. The follow-up uses a short English first pass and restores the larger context for uncertain audio, with conflicting decodes confined to drafts. When available the CI runner checks separately pinned Small weights in its disposable build folder. They stay outside both the desktop archive and the installer.

## What changed

| Failure | Cause and change | Files |
| --- | --- | --- |
| First syllable missing on cold start | The decoder opened and verified its weights before recording. After a mic request, capture and model loading now overlap. Decoding waits for a verified model. | windows/local_voice.h, windows/speech.h |
| Quiet lead-in lost | A 400 ms buffer lost 70 ms in the soft-onset regression. The detector now retains 500 ms and extends a pause after unfinished navigation phrases. It cannot recover sound before the device opens. | windows/voice/audio_frames.h, tests/audio_frames.cpp |
| Uncertain speech triggered commands | A Windows shortcut match and a repeated Android hypothesis could override low confidence. Both now require a fresh, sufficiently confident final when the recognizer reports confidence. Android focus mode uses the configured locale and shared recognition request. | ui/glide.js, HomeVoice.kt, Requests.kt, FocusActivity.kt, LocalSpeechCheck.kt |
| Preparation wasted | Resetting a turn erased its speculative parse. Save only an exact, unexpired match. Resolve the real window and controls after the final result. Startup and dispatch samples are bounded in memory. | ui/glide.js, core/metrics.js |
| Search swallowed a second command | A site search consumed the tail, and named tabs went through the window switcher. Parse explicit browser clauses first. Literal dictation keeps its text. Verify tab identity and search destination before continuing. | core/browser.js, ui/engine.js, ui/tasks.js, ui/glide.js, windows/build.py, windows/browser.h, windows/site_target.h, windows/desktop.h, windows/host.cpp |
| Private destinations opened without review | A routine launch or alias could bypass the resolved destination check. Review recognized private titles and unrecognized Android packages. Reject stale tabs and changed controls. | core/routing.js, ui/glide.js, PhonePlan.kt |
| Longer requests stopped at eight | Windows shortcut parsing and Android’s runner used different limits from the planner. Explicit chains now have a 64-step guard. Android still limits input to 200 characters, three approved apps and four different taps per window. Saved routines have separate limits. | windows/voice/shortcuts.h, PhonePlan.kt, Cue.kt |

## Repeatable checks

Run from the repository root. Set CHROME to a Chromium executable for Playwright. Audio replay requires NumPy and FFmpeg with libflite.

~~~sh
node --test tests/*.test.js
g++ -std=c++17 -O2 tests/audio_frames.cpp -o /tmp/sky-audio && /tmp/sky-audio
python tests/voice_endpoints.py
python tests/voice_dispatch.py
python tests/browser_tasks.py
python tests/desktop_interactions.py
python tests/glide_panel.py
python tests/interaction_bench.py
~~~

The detector test uses three synthetic voices, eight commands, five noise conditions, first-sample speech and nine low-gain cases. All 153 reached a bounded endpoint. This measures segmentation. The Windows installer job runs the actual Whisper DLL separately. On [d4e368d](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52096109376), 32 of 32 synthetic transcripts matched after normalization, 28 were exact and confident and six of six low-gain samples matched confidently. The first job exercised the audio patch before the browser and private-target changes.

The Chromium adapter in tests/browser_tasks.py opens disposable tabs. It intercepts the GitHub search locally, clicks a real DOM button, scrolls to a heading, cancels Send and exercises a private-tab approval. The adapter replaces Windows UI Automation. tests/voice_dispatch.py injects recognition events and covers a different final transcript, a changed title, ambiguous tabs, an unexpected browser, steering, Stop and the Calculator / Notepad chain.

On the same Linux host with Chromium 133 and a simulated bridge, one Edge launch plus next and previous tab took 162.9 ms before and 1.9 ms after removing redundant Balanced pauses from verified navigation. Single-scroll dispatch medians were 0.6 and 0.7 ms. These numbers exclude the microphone, recognition, browser rendering and native target checks. They cannot establish the subsecond voice goal.

## Device checks still required

1. Start muted. Test a pinned headset and Automatic in a quiet and noisy room. Compare cold and warm first words. Disconnect the headset during speech and check that the pinned route stops. Test speaker echo and repeated interruption. Use the same sentences across runs.
2. In a disposable Windows profile try “Open Chrome and go to GitHub in a new tab then click Issues”. Try “In Edge search GitHub for SkyGlide then scroll down”. Confirm which window, tab and document actually changed. Browser UI Automation support differs by build. Missing patterns, rewritten URLs and duplicate controls may stop the sequence.
3. Try “List browser tabs”, “Switch to the second tab” and “Find Releases on this page”. Change the tab order while a private switch awaits review. The previous approval must not activate another tab.
4. Exercise “Open Outlook” and “Send this email” using a test mailbox. Cancel both. For system actions and payments use isolated fixtures only. Never supply credentials to the assistant.
5. On Android verify the selected language, a low-confidence repeat, Stop, and “Open Chrome then open a new tab” when a uniquely named New tab control is visible. Android uses accessible controls and does not have the Windows tab strip reader.

## Reference scope

The design comparison uses public behavior and documentation. [FreeDive](https://github.com/sivasaiboggu/freedive) informed the Android accessibility checks. [Nyx](https://github.com/Kryzern/Nyx), [OpenDive](https://github.com/Alezander9/OpenDive), [Zero Dive](https://github.com/ZeroTheGOAT/zero-dive) and [Airspace](https://github.com/OmesDev/Airspace) provided examples of live voice, observation and computer control. [MiniSkydive](https://github.com/MiG-NJU/MiniSkydive) and [BUA Dive](https://github.com/AliSharjeell/BUADive) illustrate early preparation and steering. [Awesome Skydive](https://github.com/95percentile/awesome-skydive) is a comparison index. SkyGlide keeps partial plans local and waits for a final transcript before acting.

Open-ended tasks still depend on the configured planner, the controls an app exposes and user consent. This work does not establish arbitrary website automation, unattended purchases, unrestricted cross-app execution or reliable operation on every microphone.

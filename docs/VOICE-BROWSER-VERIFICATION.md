# Checking voice and browser control on main

These changes follow [68c7d9c](https://github.com/sivasaiboggu/SkyGlide/commit/68c7d9cb58d4251ed140787b5f4a696e941abb5b). The RC42 downloads predate this work. No claim of full Skydive compatibility or speed equivalence has been measured.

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

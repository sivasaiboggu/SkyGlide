# SkyGlide desktop comparison

## Compare under the same conditions

Use the [target page](https://skyglide.pages.dev/targets) for a visual test. Use the same device, pointer settings, viewport, browser zoom, display refresh rate and input method. Select Start run, activate each target once, and record the median, 95th percentile, misses, area dimensions and whether a human helped. Keep the tab visible. Resizing the test area or hiding the page discards the run. Each run uses the same order, so rotate which assistant goes first. A blocked or unfinished run cannot count as a pass.

Timing begins in the animation frame that positions a target and ends at the click handler. It includes browser scheduling and can include display delay. The page cannot identify the operator. Its results are separate from audio latency and from [SkydiveLight’s Aim Trainer demonstration](https://github.com/skydivelight/SkydiveLight/tree/bbde0216af2f217e49856f5e058f793c2f0db7cb). Do not compare numbers across different tasks or report browser test clicks as agent performance.

For the 20 matched desktop tasks, run `python tools/compare_desktops.py` and follow the [trial procedure](docs/DEVICE-VERIFICATION.md). Use [inert review controls](https://skyglide.pages.dev/safety) to check refusal and changed targets. This does not exercise a real mailbox, payment processor or OS permission dialog.

## Earlier desktop baseline

The baseline is [SkyGlide 2ab120a](https://github.com/sivasaiboggu/SkyGlide/tree/2ab120ad9184c1ff2da7c8759ee816a9f12ad281). The reference is the public [product demonstration](https://openai.com/index/meet-skydive/) and [controls guide](https://help.openai.com/en/articles/20001745-using-skydive-on-mac-and-windows) reviewed on 27 December 2026. The calendar and image-editing clips show a recorded session. This review had no interactive instance of the proprietary app. The clips do not establish event timings, failure rates or internal algorithms.

| Experience | Reference evidence | SkyGlide at baseline | Engineering decision |
| --- | --- | --- | --- |
| Start and place | Demo shows a top-centred pale bar with Control computer and microphone. Help covers keyboard and drag. | WebView2 pill with a separate logo orb, per-monitor region and drag | Offer a single-row layout with the SkyGlide logo. Keep orb mode. |
| Listen and speak | Help covers voice and typing during a session, mic mute and stopping separately | Continuous listening, synthetic and local speech paths, partial transcripts, optional duplex, wake-word routing | Improve follow-up turns, keep final-only execution and separate mute. |
| Understand the screen | Reference works across changing windows with video | UI Automation, local OCR, optional reviewed stills and time-limited monitoring | Reacquire controls on each follow-up. Retain explicit sharing. |
| Point and act | Calendar clip shows dark arrow with white rim and trailing dot | Icon follows an arc. UIA input and selected keyboard actions have separate guards. | Give the pointer a precise tip, leave the system pointer alone on guide requests. |
| Draw and write | Image-editing clip shows a pointer, text callout and revised colour. Help describes hover X. | Caption pills and short marks. Native ink exists but the shipping bridge denies ink, and caption parsing consumes arrow commands. | Connect the native scene, add anchored callouts, colour changes and dismissal. |
| Tasks and corrections | Help covers mid-task revisions, stop and takeover | Local queue, constrained plans, editing, manual takeover and stop | Add safe follow-up targeting without reusing screen coordinates or approvals. |
| Confirmations | Help separates guidance from action and sensitive operations | Review, deny policies, timeouts, password and challenge restrictions | Keep boundaries for every input route. |
| Settings and limits | Action speed, custom instructions, model speed and usage pauses | Pace, style instructions, speech and provider controls, plan and budget notices | Keep provider-specific limits. No way to reproduce another service’s quotas. |
| Displays | No verified multi-display baseline from the clips | Virtual desktop coordinates, per-monitor DPI, bar work area | Handle changes in topology and support moving between displays. |
| Latency | Edited video lacks paired microphone, dispatch and display clocks | Local dispatch tests use simulated native responses | Compare the same panel workload before and after. Separate dispatch from real speech and OS timing. |

## Source review

[FEATURES.md](FEATURES.md) maps the original pinned revisions and files. ZeroDive separates input dispatch and proof. OpenDive decouples observation from execution. MiniSkydive separates voice activity and reflection. Nyx checks settling and completion. Airspace separates queued events from visual state. Freedive keeps approval separate from commands and distinguishes dispatched gestures from results. The awesome list is discovery material. LiquidLilly supplies a separate optional local voice path in the existing project.

[BUA Dive](https://github.com/AliSharjeell/BUADive/tree/5749133826df4ae161b7244ec88c48950571e12a) adds useful comparisons in crates/buadive-app/src/notch.rs (bar), buadive-core/src/steer.rs and buadive-agent/src/agenda.rs (turns), buadive-voice/src/vad.rs (speech) and buadive-cursor/src/{overlay,annotate}.rs (motion and ink). Source review only. No external UI, cursor art or code was imported in this change.

## Implemented in the Windows source

The packaged panel was inspected in Chromium with simulated host events. Set the CAPTURE environment variable to an output directory when running tests/desktop_interactions.py to save the ready, listening and review states. Win32 renders the cursor and annotations separately.

| Interaction | Try it | Boundary |
| --- | --- | --- |
| Bar and voice | Settings → Appearance and shortcuts → Floating bar → Single row. Tap the mic. Say “Circle number 23”. | The floating logo remains the default. The single row displays recent audio levels. Partial grid requests can preview a mark, never issue input. |
| Keyboard and mute | Choose a second hotkey under Appearance and shortcuts. Mute, type a follow-up and press Enter. | Conflicts leave the current binding in place. The default Ctrl + Shift + Space registration remains separate. Submitting a typed request leaves the mic off. |
| Side notes | “Side note Check the chart next note Explain the legend”, “Pin that answer”, “Clear side notes” | Up to three literal 180-character cards. The answer preview uses at most the first 420 characters. Cards expire in 45 seconds. |
| Write and draw | “Draw an arrow to Search”, “Write Start here”, “Write Check this near Search”, “Circle Search and underline View” | Up to five marks on one unlocked window. Exact accessible names, a grid cell or a pointer inside the app. Notes accept one line of up to 48 characters. The existing longer screen captions remain available. |
| Edit and dismiss | “Change the background to green”, “Make the arrow blue”, “Clear drawings” or hover and select × | Palette changes apply to the current scene. Individual close controls are separate from the click-through layer. Ink expires after 20 seconds. |
| Act after guidance | “Circle Search” then “Click it” | Reacquires the exact non-private label, window, process and title within 20 seconds. Requires a separate click on Approve. Duplicate, changed and missing targets fail closed. |
| Interrupt | During a navigation plan, say “Skip the last step”. F12 stops the whole task. | Removes a pending final step. Cannot reverse a dispatched action. |
| Conversation | Enable Read replies aloud. Say “Ask why the sky is blue”, then “Follow up explain that in Hindi”. | Requires a connected model or local server. Only these explicit follow-ups reuse up to three recent turns. Answers have no input path. |
| Displays | Focus the idle bar and press Alt + M or Alt + Shift + M. Say “Move the bar to the next monitor”. | Moves the bar in work-area order. Topology changes cancel work and invalidate marks. The target window stays on its display. |

### Timing evidence

On Linux with Chromium 158.0.8127.0, the baseline and updated documents ran in alternation against the same in-process bridge. Each row has five warmups and 51 observations per version. Times in milliseconds. These measure JavaScript event handling up to the first simulated action call or transcript DOM update. They exclude paints, WebView IPC, speech recognition, network and OS response.

| Event | 2ab120a median / p95 | Updated median / p95 |
| --- | --- | --- |
| Form submit → scroll request | 1.80 / 6.30 | 0.50 / 1.90 |
| Partial transcript → DOM | 0.10 / 0.60 | 0.10 / 0.80 |
| Final voice transcript → scroll request | 1.90 / 5.00 | 0.50 / 0.80 |

The new panel defers intermediate size measurements to the animation frame while keeping guard changes synchronous. This removes repeated forced layout during short commands. Sub-millisecond changes, including the higher partial p95, are sensitive to timer resolution and load. Reproduce with `python windows/build.py --ui`, save each version’s dist/Windows/panel.html separately and run `python tests/interaction_bench.py before.html after.html`.

The [baseline Windows installer job](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51977997073/job/160709036473) logged a median of 750 ms and p95 of 1,422 ms across 32 synthesized English clips using bundled Whisper, with 28 exact confident matches. This measures decoding from prepared PCM only. The new tests preserve that workload. Use the installer log on the [new commit’s checks](https://github.com/sivasaiboggu/SkyGlide/actions/workflows/build.yml) to compare. Neither test measures a live conversation or establishes a speed ratio to Skydive.

### Verification scope

In the [first Windows run](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52089896987/job/161065978902) the native arrow hotspot and 20 rendered ink surfaces passed at 100%, 125%, 150% and 200% simulated scale, including a negative display origin, hover and clear. The follow-on check adds side notes. On Linux, 109 JavaScript tests passed. The expanded packaged-panel test passed five consecutive runs after fixing off-screen account controls that could scroll the muted input out of view. These five runs cover simulated interactions only.

Run `node --test tests/*.test.js`, then build the panel and run `python tests/desktop_interactions.py`, `python tests/glide_panel.py` and `python tests/voice_dispatch.py` with Playwright and Chrome. The bridge tests simulate host events. The separate Windows job compiles the production renderer and exercises its layered windows, hit affordance, clearing and cursor pixels at four scale factors. A physical microphone, mixed-DPI monitors, actual third-party app focus, live provider response, and a five-run user-PC acceptance test still require interactive validation. General autonomous control, arbitrary app editing, continuous screen video and unrestricted free-form sketching remain outside these commands. No parity claim.

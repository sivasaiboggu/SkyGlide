# SkyGlide development status

[RC33 implementation and limits](docs/RC33.md) · [Device acceptance checks](DEVICE-CHECKS.md)

> Historical reference through RC11. See the [current setup and supported commands](README.md) for the ChatGPT plan flow and smaller builds.

The current source is a development preview. The version numbers below describe goals. A Windows build, debug APK or successful automated test does not establish production readiness.

| Milestone | Available for testing | Next acceptance check |
| --- | --- | --- |
| 0.12 · Release candidate | Windows microphone check, separate Android speech providers, non-debuggable APK and emulator startup tests on Android 8 and 15 | Physical audio, Bluetooth and production signer verification. |
| 0.11 · Conversation | Short voice references, native audio meter, Optional Guide microphone at launch, spoken session review, communications capture for Whisper, Five-minute local Talk mode with simultaneous Windows recognition and streamed sentence playback, Windows command grammar, uncertain transcript review, partial grid previews, adaptive microphone threshold for whisper.cpp, silence endpointing, interruption and replacement, local navigation aliases, streamed text replies and reviewed follow-ups, whisper.cpp drafts and wake-prefixed navigation, Piper and optional OpenAI speech | Test with real microphones, speakers and code-switching. Add a low-latency duplex provider with echo cancellation. |
| 0.10 · Vision | Voice-approved local visual summaries, Local scrolling excerpts, Read-only Live Guide with OpenAI, Gemini, Claude, LM Studio or Ollama, optional change-triggered explanations limited to three extra images, time-limited window observation via UI Automation, control and coarse brightness changes in nine areas, error hints, pointer labels, redacted image review with hand-drawn masks | Add opt-in window-only pixel capture with reliable occlusion handling and verified postconditions for more actions. |
| 0.8 · Guidance | Six Windows companions, local whiteboard with equation reveal, tracking of named marks,  click ripples, reviewed button activation with a stationary mouse, three animated side notes or up to five temporary marks, underlines, arrows, circles, rectangular highlights, tour, edge docking, speed and panel theme | Test mixed-DPI displays, annotation placement on dense layouts, pen input, optional sounds and low-power rendering. |
| 0.10 · Memory and routines | One-page background scroll with UI Automation, Reviewed background placement with a single conditional retry and verified undo, Teachable navigation, reviewed routine imports, the optional source change review tool, up to eight encrypted custom routines, a project folder, built-in layouts, Downloads preview, verified window switches and final layout checks and layout undo | Add meeting preparation with reviewed calendar access. Build reversible file operations, cited research, PDF-to-slide export and a native diff review integrated with the editor. |
| 1.0 · Release | Build provenance verification, Store packaging smoke test, direct preview downloads, per-user installer, checksum and install checks, certificate-based signing and pinned stable update scripts, release gated by desktop tests | Independent security review, trusted production signing, verified update delivery, rollback and device coverage. |
| 1.1 · Android | One-minute on-device voice guide, software timing samples, on-device Gemini Nano conversation on supported devices, Compose app, eight draggable avatars, speech alternatives, local accessibility commands, temporary notes, scroll-triggered heading updates, circles, underlines, highlighting and Bluetooth drafts, single reply handoff and expiring phone approvals for four window placements | Test actual phones and Windows Bluetooth adapters. Measure handoff reliability, test revoked device permissions and assess opt-in streaming audio. |
| 1.2 · Community | Data-only routine import and export with a closed list of commands | Decide on capability grants, isolation and revocation before considering executable plugins. |

## Measuring a build

Use a clean non-sensitive Windows session. Note the CPU, OS build, display scale, speech pack, microphone, model and number of samples. Keep the hosted walkthrough's command-only results separate from live tests. For a physical voice test, use an external recording of the audible command and visible app result. Report median and 95th percentile across repeated trials and include failed or cancelled trials separately.

| Proposed target | Measurement boundary |
| --- | --- |
| Mic feedback under 20 ms | Physical audio onset to the first painted change in the meter |
| First partial under 200 ms | Speech onset to the first readable hypothesis |
| Capture under 12 ms | Frame acquisition alone, with redaction and encoding timed separately |
| Command under 15 ms | Working to Listening or Next step in the nine-command Windows fixture |
| Takeover under 30 ms | Physical input to cancellation of pending work |
| Simple voice action under 400 ms | End of speech to visible app response |
| 60 FPS | Delivered frames while the overlay animates |
| Idle CPU below 0.5% | Muted, watch off, no active task for five minutes, including WebView processes |

## Demo checklist

1. Use a disposable project with no private files. Save its folder in Tools.
2. Say “Open my project in VS Code”. Check the path and allow once.
3. Snap left, open Chrome and snap right. Open the documentation yourself.
4. With a test error in view, request an explanation and inspect the image before sharing it.
5. Interrupt with “Wait”. Confirm the previous task has stopped. Request a circle or arrow and check that the physical pointer stays put.
6. Test the emergency shortcut while a step is pending. Confirm that the microphone turns off and no later step runs.

Code review is currently a separate developer tool. A live microphone recording is still outstanding. Label scripted transcripts clearly in public demos.

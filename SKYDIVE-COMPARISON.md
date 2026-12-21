# SkyGlide and Skydive

> [Current Windows and Android capabilities](docs/RC31.md) · [Earlier capability matrix](docs/RC28.md). The comparison below is historical through RC11. See the [current setup and supported commands](README.md) for the ChatGPT plan flow and smaller builds.

SkyGlide is an independent MIT-licensed Windows assistant and Android companion, not a port of Skydive. The goal is to keep the parts that make the interaction useful: talk or type, see what will happen, correct it while it is pending, and stop. It does not promise the same model, speed, or app coverage.

OpenAI [added Skydive to ChatGPT for Windows on December 18, 2026](https://openai.com/index/meet-skydive/). It is distinct from SkyGlide's [independent Windows preview](README.md#download-skyglide).

## What each platform does

| Capability | [OpenAI Skydive](https://openai.com/index/meet-skydive/) | SkyGlide Windows | SkyGlide Android |
| --- | --- | --- | --- |
| Voice and text | OpenAI documents switching between speech and typing during a session, with live audio and desktop video. | Bundled Whisper and a small Qwen navigation planner on supported x64 PCs, with Windows Speech available. Known commands have a fast local path; the planner drafts only supported steps for review. Optional conversation is separate from app control. | On-device or phone-provided speech is selected explicitly; the new Focus flow has its own on-device-only English speech option. |
| Seeing and explaining | Live desktop video plus an overlay for instructions and drawings. | Local UI Automation, a visible overlay and a scoped Live Guide. The optional image path shares approved, masked snapshots with the selected provider. It is not a continuous desktop video feed. | The separate Voice guide can highlight accessible controls with permission. Focus needs neither Accessibility nor a screen capture. |
| Acting and steering | OpenAI describes navigating apps, visibly carrying out requests, taking guidance mid-task and stopping on demand. | The source adds two to four reviewed navigation steps, with the remaining plan visible. Revising a pending step replaces its approval. Stop cancels pending work, not an action already sent. | The source adds an editable in-memory Focus card and a separate handoff to Android's Calendar editor. The user saves or discards in Calendar; SkyGlide cannot confirm the outcome. |

RC9 includes reviewed plans on Windows. Optional ChatGPT on both platforms accepts typed questions and returns text. It cannot execute a plan. Windows does not offer unrestricted model-driven clicks, shell execution, or a guarantee that every app exposes usable controls. Android's calendar handoff does not create an event in the background or operate another app's private fields.

## Architecture

- **Windows:** Switchable speech recognition or typed text feeds the plan parser in `ui/engine.js`. The controller in `ui/app.js` shows each step, clears stale approvals on revision, and sends only reviewed navigation through the Windows host. The launch and placement paths check the resulting window or layout; scroll and zoom can report dispatch, not what the app did with it. [Microsoft UI Automation control patterns](https://learn.microsoft.com/en-us/dotnet/framework/ui-automation/ui-automation-control-patterns-overview) explain why supported actions depend on what each control exposes.
- **Android:** `FocusPlan.java` handles the bounded plan and revision; `FocusActivity.kt` handles review, optional speech and the editable calendar handoff. No model or permission is needed for the typed plan. Voice uses [Android on-device recognition](https://developer.android.com/reference/android/speech/SpeechRecognizer#createOnDeviceSpeechRecognizer(android.content.Context)) when supported, without falling back to network dictation. The handoff uses the [calendar insert intent](https://developer.android.com/guide/components/intents-common#AddEvent), not direct calendar writes.

### What is public about Skydive's implementation?

[OpenAI's launch article](https://openai.com/index/meet-skydive/) describes continuous desktop video and streamed audio tokens instead of waiting for a screenshot after every action. The user can interrupt an action; an overlay can point, draw or explain. The [Skydive system-card appendix, §§10.1 and 10.4.2](https://deploymentsafety.openai.com/gpt-6-1-terra/skydive) names the launch model and describes a synchronous two-stage safeguard: a fast check can refer a proposed action to a second check before execution. The [Mac and Windows setup guide](https://help.openai.com/en/articles/20001745-using-skydive-on-mac-and-windows) distinguishes screen access, input control and optional microphone access; muting the mic, stopping a task and quitting the app are different operations.

These sources do **not** specify an implementable transport protocol, action schema, frame cadence or model weights. SkyGlide does not recreate those internals. Its meaningful comparison is whether someone can point things out, get work done and take back control, not whether two systems share a model or an advertised speed.

The public [GPT-Live WebRTC API](https://developers.openai.com/api/docs/guides/voice-webrtc?api=live) supplies low-latency conversation and optional video. It does not supply a Windows controller, verify a target, or approve actions. SkyGlide keeps those local responsibilities separate from voice conversation.

### The Windows interaction to preserve

Keep three requests with similar wording separate:

| User's intention | Local route | What counts as success |
| --- | --- | --- |
| “Write Check units here” | The compact controller resolves the pointer or grid target and sends the drawing to [native ink](windows/ink.h). | The mark appears over the intended window without altering its contents or moving the pointer. Clearing ink removes the mark. |
| “Note Check the dates” | [Native note cards](windows/notes.h) display the supplied text; no screenshot or provider is needed. | A click-through card appears. Changing the target clears it rather than carrying the note into the next app. |
| Insert text or act in an app | Unlike either overlay, this goes through the review and target checks in the [controller](ui/app.js) and [Windows host](windows/host.cpp). | A changed target cancels the action. Report execution as verified only when the app provides a readback; otherwise report that input was dispatched. |

Shortcut-free does **not** mean permission-free. The user enables voice standby once. After that, “Hey SkyGlide, snap left” is an example of eligible hands-free navigation. Muting or locking must not silently reactivate capture. A command that needs manual review does not become voice-approved just because it was spoken. See [Windows voice setup and examples](README.md#windows-sessions).

### Bounded next increments and their release gates

1. **A complete no-keyboard walkthrough.** From opted-in standby on a real Windows PC, place two windows, point out an item, revise a pending step and stop. Test duplicate titles, another speaker, mic loss and a target disappearing. Fail the run if input reaches the wrong app or an unapproved step fires. Keep typed input usable when a mic is unavailable.
2. **Better writing over a window.** Keep overlay text distinct from app dictation in the transcript and on screen. Verify marks and their removal on two monitors with different scaling, a moved target, reduced motion and large system text. Never turn a missing label into a guessed click.
3. **Instrument the whole interaction before tuning it.** Use monotonic times for recognition end, final transcript, review shown, input dispatched and observed result. Keep human approval dwell separate from processing time. For audible speech to visible pixels, use synchronized physical audio/display capture; a dispatch timestamp is not a completed UI response. Record device, backend, sample count, failures and cold/warm p50 and p95, without storing utterances or screenshots by default. Follow the [device protocol](DEVICE-CHECKS.md).

These are acceptance criteria, not claims about released features, acoustic accuracy or new measurements.

## Sources and reuse

- [Mobilerun Portal](https://github.com/droidrun/mobilerun-portal) is an Android Accessibility service with visible highlights. The upstream [license](https://github.com/droidrun/mobilerun-portal/blob/main/LICENSE) is AGPL-3.0-or-later. The feedback pattern is a reference; this change does not bundle its code, remote-control servers or permissions.
- [Freefall (walidboulanouar)](https://github.com/walidboulanouar/freefall) lists an unsigned Windows preview; [Glide (kendrekaran/freefall)](https://github.com/kendrekaran/freefall) and [OpenDive](https://github.com/zicojiao/opendive) document macOS interaction. Their respective MIT licenses allow source reuse with notices; the comparison does not imply a dependency. OpenDive's visible pointer, captions and takeover controls are useful design references, not a Windows implementation.
- [DeskDive](https://github.com/lymvista/DeskDive) offers a Windows build under MIT or Apache-2.0. Its linked demo timings describe its own Linux X11 setup, not Windows or end-to-end voice latency. Audit third-party notices separately before incorporating any source or assets.

## Device acceptance

- **Windows:** With the mic muted, type “Walk me through opening Notepad then snapping it right.” Verify both steps appear before anything runs. Approve Notepad, change the pending step to “Snap left,” approve it, and verify placement. Repeat with speech and try the old approval phrase. Try switching apps, a failed launch, and Stop before the second step; none should advance the plan.
- **Android:** Type “Focus on database revision for 25 minutes,” revise the duration, then keep the card. Check Calendar's prefilled title and times and verify that discarding produces no event. Test missing calendar and speech services, microphone denial, and leaving the screen during recognition on real hardware.
- **Measurements:** SkyGlide's earlier [hosted Windows recording](https://github.com/sivasaiboggu/SkyGlide/actions/runs/49960515712) reported a 15 ms median across nine scripted navigation commands, from the working state to the next state. That excludes voice recognition and screen presentation and is not a measurement of these new flows. An automated source, emulator or hosted desktop test cannot establish physical mic latency, acoustics, Bluetooth reliability or usability across Windows apps. Record those separately following [Device checks](DEVICE-CHECKS.md); don't infer them from Skydive or the alternatives.

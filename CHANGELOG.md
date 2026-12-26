# Changes

## 0.12.0-rc.42

- Queue up to 12 supported navigation steps on Windows. Review, remove or cancel steps before dispatch.
- Save a reviewed UTF-8 note and open it in Notepad. Check the editor and title separately from the saved bytes.
- Reserve estimated daily spending before a hosted text call and show usage when the provider returns it. Keep local commands free.
- Calculate percentages locally on Android. Prefer a trusted Windows update when available and distinguish test signatures from publisher trust.
- [Test report and device checks](docs/RC42.md) · [Provider guide](docs/PROVIDERS.md)

## 0.12.0-rc.41

- Added one-use approvals, stale-target checks, challenge handling, localized shortcuts and searchable activity.
- Added reviewed Windows text files, archive and restore, Credential Manager storage and optional text providers.
- Added the development-signed Windows preview alongside the unsigned compatibility build. [Verification report](docs/RC41.md)

## 0.12.0-rc.40

- Use actual cursor displacement to filter repeated absolute device reports and small jitter. Keep keyboard, button, wheel and foreground checks. Discard delayed takeover messages from prior commands.
- Remove Edit and Use this from the Windows speech flow. Handle exact low-risk final shortcuts directly. Ask for a repeat when recognition fails or the target changes. Preserve sensitive action approval.
- Enabling Windows duplex also enables continuous speech and spoken replies. Allow an addressed, low-risk interruption during a reply and speak a short app confirmation after checking the foreground.
- Add motion and voice regression tests. Update the microphone and device guide.

## 0.12.0-rc.39

- Limit the effect of isolated spikes when scaling quiet speech for Whisper. Score normalized transcript accuracy separately from confidence and command execution.
- Add optional Windows playback-reference echo reduction during replies and let live microphone packets continue. Interrupt speech on voice onset and review overlapping words, including the short echo tail. Add headphone interruption to Android Home with local recognition.
- Add temporary two-way app requests over a pinned private-network connection. Compare six digits, approve each launch and check the foreground result. Retain the existing one-use handoff.
- Add delayed-echo, simultaneous voice, low-gain, replay, cancellation and receipt checks. Fix ambiguous native launch dispatch and a test wait incompatible with the panel security policy.

## 0.12.0-rc.38

- Show the selected voice provider on the Windows bar before the user starts streaming. RC37 incorrectly displayed OpenAI before a Gemini Live connection.
- Replace a test that targeted the retired cloud dialog. Exercise both providers in the packaged panel, reject persistent keys, and check that closing a session releases capture. Run the WebRTC consent test in the release workflow.
- Test microphone permission callbacks and the screen sharing cancel path in Android activities. Add independent Outlook and Feeder checks to the benchmark driver.

## 0.12.0-rc.37

- Use the same WASAPI endpoint identity in the Windows picker, level check and local capture. Distinguish missing, silent, busy and privacy-blocked input. Route replies and sample playback to a chosen output.
- Add local hold-to-talk, optional headset interruption with overlap review, a mute control, dark styling, edge snapping, a one-window screenshot preview and visual settling checks. Add a DXGI target crop with the existing masked GDI fallback and UI Automation dropdown expansion.
- Add an Android microphone meter and private replay, focus handling, guide mute, bubble snapping, reviewed directional swipe, recipient-free SMS drafts and a consent-bound one-frame local reader.
- Add a one-time PC-to-phone launch request, QR certificate pinning, phone-side review, and a foreground package receipt. Include the MIT QR generator attribution in NOTICE.txt.
- Add Gemini Live temporary-token routing, action approval options, veto and challenge handling, session history expiry and device benchmark scenarios.
- Remove the redundant Windows voice-typing hint from Settings. Collapse navigation examples. Replace WinMM-only input selection for modern devices. Share the reduced frame sampler between the existing monitor and the new settling check. Retain compatibility fallback, existing gallery assets and historical release guides still linked by users.
- Keep Windows installation per user and Android preview signing separate from a stable publisher identity. See [the device checklist](docs/RC37.md) for verification scope.

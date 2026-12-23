# Changes

## 0.12.0-rc.37

- Use the same WASAPI endpoint identity in the Windows picker, level check and local capture. Distinguish missing, silent, busy and privacy-blocked input. Route replies and sample playback to a chosen output.
- Add local hold-to-talk, optional headset interruption with overlap review, a mute control, dark styling, edge snapping, a one-window screenshot preview and visual settling checks. Add a DXGI target crop with the existing masked GDI fallback and UI Automation dropdown expansion.
- Add an Android microphone meter and private replay, focus handling, guide mute, bubble snapping, reviewed directional swipe, recipient-free SMS drafts and a consent-bound one-frame local reader.
- Add a one-time PC-to-phone launch request, QR certificate pinning, phone-side review, and a foreground package receipt. Include the MIT QR generator attribution in NOTICE.txt.
- Add Gemini Live temporary-token routing, action approval options, veto and challenge handling, session history expiry and device benchmark scenarios.
- Remove the redundant Windows voice-typing hint from Settings. Collapse navigation examples. Replace WinMM-only input selection for modern devices. Share the reduced frame sampler between the existing monitor and the new settling check. Retain compatibility fallback, existing gallery assets and historical release guides still linked by users.
- Keep Windows installation per user and Android preview signing separate from a stable publisher identity. See [the device checklist](docs/RC37.md) for verification scope.

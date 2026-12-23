# RC37 acceptance plan

Checked items require passing evidence. An existing route or a source inspection alone does not establish device performance.

## 0 · Research
- [x] Compare Windows and Android entries, both Freefall projects, Nyx and LiquidLilly, platform documentation, issues and license boundaries. See [research](RESEARCH.md).

## 1 · Microphone
- [ ] WASAPI device IDs, automatic default recovery, explicit pins, busy, silent, denied and missing device diagnostics and privacy shortcut
- [ ] Output selection for replay, speech and system-audio testing
- [ ] PCM16 mono, VAD, resampling and bounded audio packets
- [ ] Acoustic echo and noise processing, real Bluetooth, exclusive use, sleep and network recovery
- [ ] Android permission rationale, settings link, foreground service, audio focus, competing capture and battery guidance
- [ ] Level meter and private record/replay on both platforms, synthetic tests and device checklist

## 2 · Conversation
- [ ] Continuous turns, interruption, mid-task additions, spoken replies verified against actual state
- [ ] Window-grounded references while listening and reliable context expiry
- [ ] Gemini Live, OpenAI Realtime, compatible endpoints and local speech/Ollama with credential vaults and reconnect

## 3 · Windows
- [ ] UIA buttons, fields, menus, tabs, dropdowns and OCR/keyboard before pixel fallback
- [ ] Window graphics capture, pixel settling, private-field masks, no fixed action sleeps
- [ ] Show/hide, hold to speak, F12, double Esc and immediate physical takeover
- [ ] Local new tab, back, refresh, zoom, scroll extremes, copy, paste, undo, volume, screenshot, lock and launch

## 4 · Bar and settings
- [ ] Compact branded draggable bar, edge snap, expand/collapse, light and dark themes on both platforms
- [ ] Live mic waveform, current step, mute, stop, fallback text, settings, capture indicators, focus and obstruction tests
- [ ] Simplify settings and eliminate irrelevant controls without breaking existing user configuration

## 5 · Android
- [ ] Accessibility tap, swipe, type, scroll, back, home, recents, launch and notifications
- [ ] Android 14/15 MediaProjection, foreground rules, overlay permission and bubble

## 6 · Pairing
- [ ] Authenticated LAN QR pairing, revocation, target either device and verify the result on that device

## 7 · Safety
- [ ] Spoken and visible category policy for send, delete, purchase, payment, password and settings with three-second cancellation
- [ ] User veto overrides policy, captcha stop, private frames and target-bound input

## 8 · Extras and quality
- [ ] MCP server with bounded capabilities and local-only, opt-in, expiring frame/action/transcript viewer
- [ ] Remove stale paths, dependencies and assets with removal log
- [ ] At least 30 real-state tasks spanning forms, calculator, Explorer, tabs, email, settings, Android launch, draft, Wi-Fi and feed
- [ ] Measure local dispatch below 100 ms, cloud action below 1.5 s and interruption below 200 ms on devices
- [ ] Unit, integration, lint, CI and platform packaging
- [ ] Five-minute README, architecture, safety and troubleshooting
- [ ] Publish previews and checksums, sync links and verify Cloudflare production

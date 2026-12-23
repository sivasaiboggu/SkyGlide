# RC37 acceptance plan

Checked items require passing evidence. An existing route or a source inspection alone does not establish device performance.

## 0 · Research
- [x] Compare Windows and Android entries, both Freefall projects, Nyx and LiquidLilly, platform documentation, issues and license boundaries. See [research](RESEARCH.md).

## 1 · Microphone
- [ ] WASAPI device IDs, automatic default recovery, explicit pins, busy, silent, denied and missing device diagnostics and privacy shortcut
- [ ] Output selection for replay, speech and system-audio testing
- [x] Synthetic PCM16 mono, VAD, resampling and bounded audio packet checks in tests/audio_frames.cpp and tests/gemini-live.test.js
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
- [x] Windows and Android CI, UI integration, Android lint and preview packaging passed in [run 51353139143](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51353139143)
- [x] [Five-minute README and architecture](README.md#five-minute-quick-start), [safety and troubleshooting](docs/RC37.md)
- [x] [Published preview binaries and checksums](https://github.com/sivasaiboggu/SkyGlide/releases/tag/v0.12.0-rc.37). README and landing page agree per tests/refresh_downloads.py.
- [x] Verified the [production homepage](https://skyglide.pages.dev/) after uploading all 40 files from the [checked Pages bundle](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51411929799). All nine visible release links pointed to RC37 after reload. The dashboard upload was manual because the Actions deployment credentials were absent.

## Evidence and outstanding acceptance

The [post-release build](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51411929982) also passed. The Windows job passed 98 Node tests plus C++ audio and capture tests, Go tests and the packaged panel simulations. It exercised 24 voice routes, interruption during delayed launches, cancelled countdowns, held-mic release and suppression of overlapping speech. Both Android emulator jobs finished 18 tests each on API 26 and 35. The installer job built the per-user preview. The release job published the unsigned installer and development APK. These checks are separate from physical-device testing.

The [40-scenario driver](tools/device_bench.py) lists 32 Windows and eight Android tasks. Browser reply and Settings scroll are fixtures. Separate Outlook and Feeder checks inspect the draft body and article positions. Device runs are outstanding. A populated task list and routing microbenchmarks do not establish a pass.

For unverified items use the [manual device checklist](docs/RC37.md#device-checklist). Local headset interruption sends overlapping words to review. Screen watching is explicit and bounded. The QR channel supports a single PC-to-phone app launch per grant. Unrestricted cross-device sessions, acoustic playback-reference cancellation, automatic cloud token renewal and complete result verification across apps remain open.

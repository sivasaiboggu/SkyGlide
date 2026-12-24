# RC40 acceptance plan

- [x] Local test of repeated absolute coordinates, jitter, slow movement and multiple monitors in tests/task_motion.cpp. The test uses simulated coordinates.
- [x] [Windows CI](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51534128322/job/159267370562) passed the packaged bar checks with a simulated host. They exercised stale takeover rejection, direct voice shortcuts, rejected speech, switching to typing, playback interruption and a verified app response. The job covered 24 single voice routes and 20 delayed launches interrupted by Stop. The [native desktop job](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51534128322/job/159267370075) launched the Windows UI.
- [x] [Installer speech replay](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51534128322/job/159269495597) matched 32 of 32 normalized synthetic transcripts, 28 confidently. Six low-gain clips matched, five confidently. The simulated controller recorded 25 exact actions, two pointer or grid responses, one review, two uncertain results and two other outcomes. Recognition scores did not improve over RC39.
- [x] All nine [RC40 release jobs](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51534128322) passed, including 21 runtime tests on each Android emulator. [Website verification](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51534128322/job/159272663298) verified SHA-256 on the public installer and APK. The deployment job lacked Cloudflare credentials. Deployed the checked bundle manually through Pages, verified 40/40 uploads and checked the ten release URLs, build link and duplex instructions on [production](https://skyglide.pages.dev/).
- [ ] Physical mouse, pen, headset and speaker tests on Windows 10 and 11.

## RC39 acceptance plan

- [x] Synthetic delayed playback, concurrent speech and quiet input checks with tests/duplex.cpp at 16 and 24 kHz. Real room acoustics and latency need separate measurement.
- [x] [Panel and transport tests](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51526539804/job/159242663365) checked duplex opt-in, interruption review, simulated live connections, Stop and cancellation.
- [ ] Verify speaker reference capture, provider streaming during replies and interruption timing on real hardware.
- [x] Compare transcripts separately from automatic actions. [RC39 installer test](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51526539804/job/159244691722) matched 32/32 normalized synthetic phrases, 28 confidently. Six low-gain clips matched, five confidently. The controller produced 25 exact actions.
- [x] The same Windows job ran the Go TLS test in both directions, including single-use claim, wrong credentials, unsupported apps, stale approval, receipts and disconnect. The panel simulation also rejected a stale launch.
- [ ] Scan a QR with a physical phone, check both foreground apps, verify interruption, timed expiry and revocation on a private network.
- [x] All nine [RC39 release jobs](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51526539804) passed. [Download verification](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51526539804/job/159247585395) checked both published files against SHA-256. Cloudflare credentials were absent in CI. Uploaded all 40 files from the verified bundle through the dashboard and checked all ten [production](https://skyglide.pages.dev/) release links, the build URL and the pairing guide.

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

- [x] Generated PCM detector regression with 153 cases in `python tests/voice_endpoints.py` covering background noise, quiet speech and speech from the first sample. This checks endpoint boundaries only.
- [x] Android grant, denial and dismissal callbacks, idle state across recreation and screen-sharing cancellation passed on [API 26 and 35](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51414006680). These activity tests simulate the permission result.

## 2 · Conversation
- [x] [Two local WebRTC negotiations](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51415893943) and packaged OpenAI and Gemini session tests passed. Each checks pre-capture consent using simulated peers.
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
- [x] Windows and Android CI, UI integration, Android lint and preview packaging passed in [RC38 run 51416188731](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51416188731) and [run 51353139143](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51353139143)
- [x] [Five-minute README and architecture](README.md#five-minute-quick-start), [safety and troubleshooting](docs/RC37.md)
- [x] [Published preview binaries and checksums](https://github.com/sivasaiboggu/SkyGlide/releases/tag/v0.12.0-rc.38). README and landing page agree per tests/refresh_downloads.py.
- [x] Verified the [production homepage](https://skyglide.pages.dev/) after uploading all 40 files from the [checked RC38 Pages bundle](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51416188731/job/158879916139). After propagation all ten release links pointed to RC38 and the build link pointed to run 51416188731. Both public binary checksums matched. The ZIP matched the GitHub artifact digest and its homepage was byte-identical to the synchronized source. The dashboard upload was manual because the Actions deployment credentials were absent.

- [x] Forty distinct device prompts and benchmark guard tests, including a negative feed change check. Four tests passed with `python -m unittest discover -s tests -p test_device_bench.py`.

## Evidence and outstanding acceptance

The [RC39 build](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51526539804) passed Android lint, debug and release unit tests and 21 runtime tests on each emulator (API 26 and 35). The Windows desktop job launched the app and captured the first setup page at 1024 × 768. The native installer replay recorded 25 exact actions, one review, one pointer response, three uncertain cases and two other outcomes. [Preview downloads and checksums](https://github.com/sivasaiboggu/SkyGlide/releases/tag/v0.12.0-rc.39) are tied to commit c85d102.

On the RC39 source, 98 Node tests and 14 Python unit tests passed locally. The detector bounded all 153 generated input cases. In a separate numeric simulation at 16 and 24 kHz, 500 ten-millisecond blocks per rate contained a 60 ms delayed reference at half amplitude. Adding a second 80 ms path at one seventh amplitude left about 7.5% of input echo power after filtering. The test used independent uniform samples. It does not measure acoustic echo in a room, recognition accuracy on a real microphone or end-to-end latency.

The [RC38 installer replay](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51416188731/job/158875729192) recorded 25 exact actions, one review, one pointer response, three uncertain cases and two other outcomes across 32 synthetic Windows speech trials. Both emulator jobs completed 21 tests each. Windows CI also ran the local WebRTC, provider and benchmark guard tests. No cloud-provider audio or physical headset was used.

For RC37, the [post-release build](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51411929982) also passed. The Windows job passed 98 Node tests plus C++ audio and capture tests, Go tests and the packaged panel simulations. It exercised 24 voice routes, interruption during delayed launches, cancelled countdowns, held-mic release and suppression of overlapping speech. Both Android emulator jobs finished 18 tests each on API 26 and 35. The installer job built the per-user preview. The release job published the unsigned installer and development APK. These checks are separate from physical-device testing.

The [40-scenario driver](tools/device_bench.py) lists 32 Windows and eight Android tasks. Browser reply and Settings scroll are fixtures. Separate Outlook and Feeder checks inspect the draft body and article positions. Device runs are outstanding. A populated task list and routing microbenchmarks do not establish a pass.

For unverified items use the [manual device checklist](docs/RC37.md#device-checklist). Local headset interruption sends overlapping words to review. Screen watching is explicit and bounded. The QR channel offers single-use handoff or a temporary, reviewed app-launch session. Real-room echo performance, physical pairing, automatic cloud token renewal and complete result verification across apps remain open.

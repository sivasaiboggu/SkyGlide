# SkyGlide on Windows 11

See [RC43 verification](docs/RC43.md) for the latest English speech, cross-app, freehand and window observation results. Earlier measurements below describe their original builds.

[Current desktop comparison and timing measurements](SKYDIVE-COMPARISON.md) · 27 December 2026

| Added since RC42 | Implementation | Check |
| --- | --- | --- |
| Single-row command and voice bar, mute-to-type and shortcut selection | ui/glide.html, ui/glide.js, windows/host.cpp | Browser geometry and host conflict simulation in tests/desktop_interactions.py |
| Gesture previews, animated desktop ink, temporary cards and an individual close target | ui/live-guide.js, windows/ink.h, windows/notes.h, windows/desktop.h | tests/live-guide.test.js, tests/ink_surface.cpp |
| Answer-only conversations and explicit follow-ups | ui/engine.js, ui/glide.js | Simulated turns and command-shaped reply isolation |
| Reviewed pronoun clicks, skipping a pending final step, moving the bar between monitors | ui/live-guide.js, ui/glide.js, windows/host.cpp | Panel dispatch and stale label tests. Physical displays remain a manual check. |

RC42 • [Release evidence and open device checks](docs/RC42.md) • 26 December 2026 • [SkyGlide baseline](https://github.com/sivasaiboggu/SkyGlide/tree/e1dd1c72bec72ceb335c7fb811115000dd69d276) • [Desktop build brief](docs/DESKTOP-AGENT.md) • [Test report](docs/DESKTOP-BASELINE.md)

The Windows app keeps its native input and WebView2 interface. The installer adds a Python worker for reviewed UTF-8 text file creation, rename, archive and restore. It uses the same bar, review and Stop controls. The portable archive omits that worker and the bundled speech recognizer.

| RC41 and RC42 changes | Implementation | Evidence |
| --- | --- | --- |
| Local navigation queue, correction and cancellation | ui/desktop.js, ui/glide.js | Simulated deferred dispatch and Stop. Restricted to 12 supported navigation steps. |
| Save and open a new note in Notepad | desktop_agent/notes.py, windows/host.cpp | Saved bytes tested on hosted Windows. Notepad UI readback tested with a simulated host. |
| Hosted text estimates | ui/spending.js, ui/glide.js | Price, limit, reservation and reported usage tests. External voice sessions remain separate. |
| Android offline percentage requests | android/src/main/java/dev/glidecue/PhoneCommands.kt | Debug and release unit tests |
| One-use review, stale controls and outcome reporting | ui/glide.js, ui/desktop.js | Simulated browser and unit checks |
| Localized commands and percentages | ui/desktop.js, ui/requests.js | Command tests. Native Calculator unavailable on the runner. |
| Notebook search, reset and action history | ui/requests.js, ui/glide.js | Local parser and panel checks |
| Windows model credentials and server selection | windows/settings.h, windows/endpoints.h, ui/providers.html | Endpoint and key isolation tests. Live accounts untested. |
| File actions | desktop_agent/notes.py, windows/host.cpp | Windows worker tests and simulated bar approval |
| Branding, motion, theme, shortcuts, capture exclusion | ui/glide.html, ui/glide.js, windows/host.cpp | Packaged interface and launch checks. Capture tools and real displays untested. |
| Development signing | windows/sign-development.ps1 | Signed installer and GitHub build provenance verified |

The [Windows reference suite](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51934379414/job/160570467116) passed **434 tests in 29.99 seconds**. It ran separately from SkyGlide. [Website checks](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51934318672/job/160570271817) passed the draft challenge at five screen widths.

## Source snapshots

| Project | Revision | Terms and use |
| --- | --- | --- |
| [ZeroTheGOAT/zero-dive](https://github.com/ZeroTheGOAT/zero-dive/tree/fd49900bae29a22d4605daefb2f3320e42738804) | `fd49900bae` | MIT · Python base |
| [Alezander9/OpenDive](https://github.com/Alezander9/OpenDive/tree/225d0c7ef5452cb9b5b2d725bc2173d53de81e75) | `225d0c7ef5` | MIT · Go behavior to port |
| [MiG-NJU/MiniSkydive](https://github.com/MiG-NJU/MiniSkydive/tree/3979e60fe35ad90b97a7f3c2ac1d9ec3cab85453) | `3979e60fe3` | Apache-2.0 · review NOTICE and asset terms on reuse |
| [Kryzern/Nyx](https://github.com/Kryzern/Nyx/tree/9a606ff6503cbee9a92bb75c4e05e038c2cca3b8) | `9a606ff650` | No license file found · ideas only |
| [OmesDev/Airspace](https://github.com/OmesDev/Airspace/tree/4896fec97eaeae48940da8c754e89930ba2d8540) | `4896fec97e` | No license file found · ideas only |
| [sivasaiboggu/freedive](https://github.com/sivasaiboggu/freedive/tree/4409ab8a7160da0b576094ce76bdf0986a90701e) | `4409ab8a71` | MIT · Android ideas only |
| [95percentile/awesome-skydive](https://github.com/95percentile/awesome-skydive/tree/2d918894b54bd6d89a06a21f6c0ce17d6b157bce) | `2d918894b5` | CC0-1.0 · comparison index |

Paths below are relative to each linked revision. **Z** starts in ZeroDive’s `zerodive/`, **O** in OpenDive, **M** in MiniSkydive’s `src/skydive_agent/` unless marked `windows/`, **N** in Nyx’s `nyx/`, **A** in Airspace, **F** in Freedive’s `src/` under the indicated source set and `kotlin/dev/freedive/`. **S** is the SkyGlide root.

## What runs and what changes

“Source only” means the implementation was located but its runtime behavior remains unverified. Unit checks exercise specific logic. No row certifies a five-run Windows 11 pass. Decisions describe the target implementation.

| Capability | Source evidence | Run evidence at baseline | Decision |
| --- | --- | --- | --- |
| Stream complete actions, stop a failed plan | Z `agent.py`, `script.py`, `runner.py` | Reference suite passed on hosted Windows | Keep grammar and failure boundary. Require a separate proof per step. |
| Frame updates, cancel pending work on human input | O `tick/loop.go`, `tick/process.go` | Source only | Port latest-frame scheduling and release held inputs on cancellation. |
| Compare outcome to requested result | M `agent/reflector.py`, N `end_check.py`, `answer_check.py`, F `control/AgentJournal.kt` | Source only | Rewrite. Separate dispatch, verified change and final goal. At most three replans. |
| UI Automation, screenshots and redaction | Z `eyes.py`, `win32.py`, `win_reader.py`, S `windows/observation.h` | Source only | Keep UIA first. Add local OCR, then opt-in masked vision. |
| Monitor origin, DPI and changed windows | Z `win_input.py`, S `windows/frame.h`, `windows/task_motion.h` | Physical monitors untested | Add mixed-scale tests, negative coordinates and stale target refusal. |
| Mouse, drag, scroll, Unicode, keys and app windows | Z `hands.py`, `win_input.py`, `runner.py` | Source only | Keep interruptible primitives with target checks before each input. |
| Background actions and settling | N `bg_input.py`, `pixel_settle.py`, Z `watch.py` | Source only | Rewrite. Prefer target-specific UIA events. Idle pixels permit observation only. |
| Browser tabs, dates, drafts and diagrams | N `page_notes.py`, `date_field.py`, `diagram_paste.py`, S `ui/requests.js` | SkyGlide parser unit checks only | Rewrite using readback, explicit locale and editable drafts. |
| Files and undo | Z `undo.py`, S `windows/workflows.h` | Source only | Keep reversible journal. Add sandboxed path, collision, move and hash checks. |
| Approval and popup handling | Z `allow.py`, `watch.py`, F `assistant/DestinationReview.kt` | Z permission phrase tests passed | Rewrite. A request cannot approve itself. Require fresh approval for every consequential step. |
| Voice, clicks, typing, queue, corrections | A `inbox.py`, `voice/push_to_talk.py`, O `tick/loop.go` | Source only | Rewrite. Ctrl+Space, hold to talk, mute, continuous opt-in, revisions and visible task state. |
| F12, double Esc, physical takeover | Z `hands.py`, S `windows/host.cpp`, `windows/task_motion.h` | [RC40 simulated checks](PLAN.md) only | Keep dedicated stop path. Measure under 500 ms on device. |
| Local shortcuts, safe early actions | N `instant.py`, A `desktop/instant.py`, S `core/routing.js` | SkyGlide routing unit checks passed | Rewrite in Python. Allow reversible guide previews during speech. |
| Local speech, VAD and selectable cloud ASR | M `audio/vad.py`, `audio/asr.py`, Z `voice.py` | No live microphone | Port end-of-utterance handling. Test English and Hindi independently. |
| Multilingual commands and labels | F `main/MultilingualRequests.kt`, M `windows/ui_i18n.py` | Source only | Rewrite normalization and localized stop handling. |
| Spoken replies and captions | Z `natural.py`, S `windows/captions.h` | Z natural voice unit tests passed, audio untested | Keep local speech output with interrupt and caption privacy. |
| Guide-only drawing and clearing | Z `overlay.py`, `ink.py`, O `command/command.go`, F `assistant/ScreenMarks.kt` | SkyGlide guide policy unit checks passed | Keep mark primitives. Port arrows, circles, labels, notes and underlines with no input capability. |
| Branded status bar, cursor ring and capture exclusion | A `ui/flower.py`, `ui/cursor_ring.py`, `ui/screenshot_keys.py` | Source only | Rewrite with step count and persistent capture exclusion. Avoid temporarily exposing the bar. |
| Accessible settings, onboarding and themes | M `windows/miniskydive_win.py`, `windows/ui_components.py`, `windows/ui_glass.py`, `windows/ui_theme.py`, `windows/ui_i18n.py` | Source only | Rewrite with SkyGlide assets, keyboard, Narrator and reduced motion. Show three alternatives first. |
| Providers and free local mode | Z `models.py`, S `ui/providers.html` | Z provider unit tests passed, live APIs untested | Keep adapter concept for OpenAI, Anthropic, Gemini, DeepSeek, OpenRouter, Ollama, LM Studio and compatible URLs. Verify live catalogs before use. |
| Realtime screen and audio | M `llm/realtime_bridge.py`, S `ui/gemini-live.js`, `ui/realtime.js` | SkyGlide simulated transport checks passed | Port explicit Gemini Live and OpenAI Realtime opt-ins with independent audio and image consent. |
| Privacy, costs and key storage | S `windows/settings.h`, `windows/account/secure_windows.go`, Z `models.py` | No live billing test | Add Credential Manager, outgoing-data preview, per-request reservation and daily ceiling. No plaintext key import by default. |
| Hostile pages, secrets, CAPTCHA and user veto | S `core/routing.js`, `ui/assisted.js`, `tests/assisted.test.js` | SkyGlide policy unit tests passed | Keep independent policy outside model. Exercise adversarial pages with zero-submit assertions. |
| Notes, memory, history, tasks, search and reset | M `context/memory.py`, `context/history_store.py`, O `command/command.go`, `tick/loop.go` | Source only | Port bounded local search, deletion and fresh context. No raw frame archive by default. |
| Private run review | N `runview.py`, F `control/AgentJournal.kt` | Source only | Rewrite as opt-in redacted events with retention and purge controls. |
| MCP and local bridge | M `api/security.py`, `mcp_server.py`, S `windows/account/mcp.go` | Source only | Port stdio tools behind the same policy. No model-accessible approval method. |
| Installer and updates | A `updates.py`, `installer/airspace.iss`, `installer/build.py`, S `windows/setup.iss`, `windows/update.ps1` | [RC40 CI](https://github.com/sivasaiboggu/SkyGlide/actions/runs/51534128322) only | Keep SkyGlide setup. Add publisher verification, downgrade protection and clean-user tests. |
| Other comparisons | 95percentile `README.md` platform tables | Index only | Add DeskDive takeover, Freefall geometry and LocalDive hardware sizing to comparison targets. See [prior research](RESEARCH.md). |

Airspace combines a Windows overlay, activity indicator, input queue, shortcuts, hold-to-talk and an installer. Its updater compares release metadata, size and SHA-256. Those checks alone do not establish publisher identity. No license file was found in its reviewed tree. No Airspace or Nyx code, artwork or branding is imported. See [notices](THIRD_PARTY_NOTICES.md).

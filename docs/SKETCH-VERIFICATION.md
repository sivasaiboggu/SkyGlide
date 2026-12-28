# SkyGlide sketch and voice verification

December 27, 2026 • Feature branch • No release approval

I started from [main at 5d61b86](https://github.com/sivasaiboggu/SkyGlide/commit/5d61b86c73f8ceaf7286eb1d844aa5962d4fde2c). The public [RC43 run](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52129849375) had ten successful jobs including publication and Pages deployment. The [live landing page](https://skyglide.pages.dev/) referenced RC43. This branch does not change those downloads, the site, appearance, animations or branding. The drawing brief comes from the supplied specification. The repository's historical issue 1 is a different item.

See [commands and captured local output](SKETCH-RESULTS.txt), [RC43 acceptance](RC43.md), [voice and browser checks](VOICE-BROWSER-VERIFICATION.md) and [the branch diff](https://github.com/sivasaiboggu/SkyGlide/compare/main...feature/local-sketch-and-voice). The local output includes the intentional failure in the rollback test. No end-user recordings or account data were used.

## 1. Draw and edit a scene

Use a public window. On Windows, say or type “Sketch a cat beside a rocket” or “Draw a system architecture with Browser then API then Queue then Worker”. The sketch uses the existing temporary drawing layer. Drag to add strokes. Stop, Escape or a changed target clears the layer. “Draw freehand” still opens Studio. “Draw freehand on this window” still starts manual ink.

The default route is local. Only an explicit “Sketch with AI a heron” requests a point list from the selected provider. That route sends the description, never the image or a control tree. Provider billing can apply. Unknown local subjects have no automatic remote fallback. A worker error, empty result, revoked view or invalid geometry cannot display a verified result. Use the CLI for persistent files. The packaged overlay does not write a permanent document.

From the root, using Python 3.12, choose a new directory for each export.

~~~sh
python -m pip install -r sketch_engine/requirements.txt
python -m sketch_engine "Diagram: Web -> API -> Queue -> Worker" --out architecture
python -m sketch_engine "Sketch a cat beside a rocket" --out picture
python -m sketch_engine "Sketch stroke 12,15 50,80 90,35" --out lines
python -m sketch_engine "Review edits" --program architecture/program.json --out edited
~~~

A program can contain up to 96 nodes, 128 edges and 128 patches. Coordinates are integers. A path uses local points within its bounding box. Replace the nodes or edit the patches array in a copy. For example, use `[{"op":"style","target":"n1","fill":"#ffc781"}]`. Inpaint replaces one raster stroke with new local points. It does not synthesize missing photographic content. Only upsert, delete, move, style and inpaint are accepted.

Each attempt checks geometry, raster content and the SVG root outside the critic. The critic returns typed edits. The controller rechecks after each revision. Success requires zero violations, with at most two revisions. Reports include the history, remaining gaps and output hashes. Exit codes are 0 for accepted output, 1 for an unresolved gap and 2 for input or execution errors. A rejected scene publishes no PNG, SVG or editable drawing. The optional 3D route writes camera and beat metadata and reports an explicit rendering gap.

The CLI creates PNG, SVG, a replayable program and a report. Diagrams also include editable Excalidraw JSON and a reviewable create_view request envelope with camera bounds. Optional rendering uses an explicit absolute path to an installed [mcp-excalidraw-server](https://github.com/yctimlin/mcp_excalidraw) CLI. No external process or MCP endpoint is selected by a model. The [official MCP](https://github.com/excalidraw/excalidraw-mcp) envelope is data for a caller-owned transport. We did not post it to a server. The core requires no browser, npm, database or API key.

| Requested check | Result |
|---|---|
| Architecture | Four editable labels, three arrows, PNG and parseable SVG. Zero errors at pass zero. An independent Excalidraw CLI rendered the file. |
| Degenerate geometry | Zero width, zero height, clipped text and invalid position were detected. One repair pass sufficed. Zero allowed passes failed closed. |
| Fallback | Seeded cat, rocket, mountain sunset, house, exact polyline and custom adapter passed. Unsupported local concepts return a gap. |
| Budget | An incompatible locked canvas stopped after two revisions. Only the report survived. |
| Extra checks | Empty text, overlap, patch identity, XML escaping, invalid tool data, stale AI replies, blank render, command-line export, relative placement and overwrite refusal were tested. |

I visually inspected the PNGs for an architecture diagram, a cat beside a rocket and a labeled vector layout. This establishes those examples only. Geometry checks cannot decide whether arbitrary line art resembles its subject. Local drawing supports its grammar, explicit coordinates and pluggable adapters. It is not an unlimited illustration model. No Blender render or embedded interactive Excalidraw editor was tested.

## 2. English capture and interruption

The original detector already passed 153 synthetic endpoint cases. Physical first-word loss was not reproduced here. RC43's test inferred history from a constant. The new replay consumes the actual 50-frame buffer. Windows captures conditioned 10 ms frames in a circular buffer and copies them chronologically at onset. Device changes clear history. A separate server path previously skipped frames while a request was pending and could submit a suffix. It now consumes whole turns and declines overlapping complete requests while busy.

The strict command vocabulary discarded standalone names. The standby and interruption parsers handled the short name inconsistently. The English decoder also compared literal spellings when reconciling uncertain short passes. Matching whole wake names can now get a padded unbiased retry. A command suffix cannot qualify as a wake-only match. Ordinary command thresholds are unchanged. Standalone names neither grant the next turn permission nor start a microphone. Say “Hey Glide, scroll down” in standby or explicitly say “Hey SkyGlide, wake up”. No language expansion was attempted.

| Local test | Result |
|---|---|
| Synthetic segmentation | Three voices, eight commands, five noise levels, 24 first-sample and nine low-gain trials. All 153 bounded before and after. This measures endpoints, not word accuracy. |
| PCM replay | 720,000 accelerated frames, 1,200 endpoints, impulse, clipping and silence tests. The old and new helpers produced identical 81,920 bytes on one synthesized chain. |
| Listening and recovery | 180.92 s simulated, 838 actions, 69 opens and closes, 21 recoveries, zero controller errors. No hours-long live device soak. |
| Review and Stop | 100 simulated Outlook trials. Final event to visible approval median 1.7 ms, p95 2.7 ms. Stop event to revocation request median 0.2 ms, p95 0.4 ms. |
| Delayed launch | 20 interruptions without a later snap. The separate Playwright round-trip test varied with system load. |
| Matched Chromium test | 51 measured samples after five warmups, alternating baseline and changed builds. See below. |

| Input to simulated host or caption | Baseline median / p95 ms | Changed median / p95 ms |
|---|---:|---:|
| Typed | 0.40 / 0.50 | 0.40 / 0.60 |
| Partial | 0.10 / 0.20 | 0.10 / 0.20 |
| Final voice event | 0.60 / 0.90 | 0.60 / 0.80 |

The median did not improve. These small tail differences do not establish a speed advantage. No microphone, network, display or native action time is included in these numbers. Earlier sub-second scroll trials used generated speech.

## 3. Action, browser and privacy checks

| Case | What was exercised |
|---|---|
| Calculator left and Notepad right | Four simulated dispatches without approval. The runner explicitly skipped native Calculator because the package was missing. Verify 18 percent of 2450 gives 441 in the app. |
| Search and pointing | The controller requested a mark without a click. Actual pointer movement on mixed-DPI devices is unverified. |
| Outlook, Send and payments | Review surfaced and cancellation suppressed input on fixtures. No email or payment was sent. |
| Steering | The controller changed an unfinished plan, skipped a pending step, stopped late work and refused a changed target. Arbitrary mid-task conversation remains unverified. |
| Unfamiliar pages | Real local Chromium documents exercised delayed controls, role disambiguation, duplicate names, navigation, tabs, search, scroll and review. Replanning used controlled responses. A planner finish request now ends with local evidence instead of a model success claim. No live general reasoning benchmark was run. |
| Windows browser and editor | Chrome and Edge passed native UI Automation, tab identity and stale approval checks. Native Notepad passed literal readback and spent ticket rejection. The local combined panel replay used a Chromium page and textarea. See Windows results below for the separate DLL replay. |
| Observation | A simulated local watch processed 114 frames over 62.52 s. Protected labels, Stop and a changed window ended the session. Identical images no longer displace history. No model or action calls in that fixture. |
| Distribution | Go account tests ran with controlled inputs. Existing production update checks require a separately pinned publisher. A development certificate does not satisfy the production gate. |

The [public Skydive guide](https://help.openai.com/en/articles/20001745-using-skydive-on-mac-and-windows) also covers mute, text entry, corrections, clearing annotations, takeover, shortcuts, preferences, action speed, plan-specific model speed and usage notices. The existing panel tests cover several of these interactions. SkyGlide does not inherit OpenAI entitlements, the ChatGPT sidebar, exact platform integrations, model behavior or allowance semantics. No binary inspection was used.

I reviewed the public READMEs for [FreeDive](https://github.com/sivasaiboggu/freedive), [Nyx](https://github.com/Kryzern/Nyx), [OpenDive](https://github.com/Alezander9/OpenDive), [awesome-skydive](https://github.com/95percentile/awesome-skydive), [Zero Dive](https://github.com/ZeroTheGOAT/zero-dive), [Airspace](https://github.com/OmesDev/Airspace) and [MiniSkydive](https://github.com/MiG-NJU/MiniSkydive). GitHub returned 404 for [BUADive](https://github.com/AliSharjeel/BUADive). These are design references, not evidence that their results transfer to SkyGlide.

## 4. Release gates

- Keep the branch separate from main. No deployment, installer publication or certificate trust change was made.
- Physical headset and laptop inputs, ambient noise, hot-swap, acoustic echo, interruption through the complete microphone path and hours-long recovery require hardware. Repeat the device cases five times as in RC43.
- Simulated scales do not substitute for two real mixed-DPI displays. Modern Calculator is absent on the hosted Windows image. Physical Android and desktop-to-phone continuity were not exercised. The new overlay is Windows-only.
- Continuous full-desktop AI video understanding is absent. Existing consent covers one window. The bounded provider option shares at most six changed images for one minute with approval. Expanding this to unrelated windows would exceed the displayed consent. No broader capture was enabled.
- Live subscription, API costs, online voice, entitlement, end-to-end AI drawing quality and arbitrary website reasoning need authorized live sessions. The GitHub connection supplies none of those credentials.
- No trusted production Windows signing identity and independently provisioned publisher pin were available. No production installation or trusted end-to-end update was performed.
- No matched Skydive hardware, account or benchmark was available for functional, visual or performance equivalence.

## 5. Changed files

Paths are relative to the repository root. Generated headers, fixtures, installation tools and local test directories are excluded from Git.

| File | Purpose |
|---|---|
| `sketch_engine/models.py` | Typed scene, node, edge and patch validation, atomic patch application |
| `sketch_engine/router.py` | Classifier, layout, seeded local strokes, multiple subjects and adapter interface |
| `sketch_engine/linter.py` | Bounds, labels, overlaps, path geometry and aspect checks |
| `sketch_engine/critic.py` | Bounded geometry and contrast repair proposals |
| `sketch_engine/render.py` | Pillow, escaped SVG, Excalidraw elements, MCP payload and CLI invocation |
| `sketch_engine/__init__.py` | Tool registry, verification, revision budget, gap and asset reports |
| `sketch_engine/__main__.py` | CLI, explicit executable and bounded JSON input |
| `sketch_engine/worker.py` | Temporary preview generation and coordinate-only model boundary |
| `sketch_engine/requirements.txt` | Pydantic and Pillow dependencies |
| `desktop_agent/notes.py` | Separate worker mode for sketches |
| `desktop_agent/build.ps1` | Package dependencies and smoke-test the actual executable |
| `desktop_agent/notices.py` | Collect dependency licenses |
| `windows/setup.iss` | Install license notices |
| `windows/sketch_preview.h` | Decode bounded worker PNGs and scale onto the existing temporary ink layer |
| `windows/host.cpp` | Ticket-bound asynchronous drawing, speech grammar and cancellation |
| `windows/speech.h` | Capture actual pre-roll and reject overlapping server submissions |
| `windows/voice/audio_frames.h` | Circular history and exact wake comparison |
| `windows/voice/engine.cpp` | Narrow padded retry on corroborating isolated names |
| `windows/voice/shortcuts.h` | Whole wake name and alternate prefix in restricted mode |
| `windows/voice/fixtures.ps1` | New synthetic browser-to-editor utterance separate from the existing 32 |
| `ui/desktop.js` | Wake translation and limits on task completion claims |
| `ui/glide.js` | Spoken and typed routing, validation, Stop handling and frame privacy |
| `tests/test_sketch_engine.py` | 12 scene, CLI, critic, renderer, worker and misuse tests |
| `tests/audio_frames.cpp` | Wake boundaries, PCM ordering, wrap and reset |
| `tests/quiet_capture.cpp` | Exercise production history in the packaged replay |
| `tests/voice_endpoints.py` | Calculate actual retained onset from real pre-roll length |
| `tests/continuous_voice.py` | Ensure standalone names cannot leak authority across turns |
| `tests/voice_dispatch.py` | Spoken sketch adapter, private rejection and delayed Stop measurements |
| `tests/voice_responsiveness.py` | Current bar and Outlook approval timing with explicit mic opt-in |
| `tests/voice_handoff.py` | Combined browser/editor replay and readback |
| `tests/browser_native.cpp` | Disposable Notepad, native worker preview and spent grant checks |
| `tests/desktop.test.js` | Standby, translation and model completion boundaries |
| `tests/desktop_interactions.py` | Model stroke parsing, data isolation and stale reply |
| `tests/window_watch.py` | Password-control termination |
| `tests/glide_panel.py` | Sensitive label filtering and changed-frame history |
| `.github/workflows/build.yml` | Branch checks, packaged worker, native replay and notices |
| `docs/WINDOWS-VOICE-CHECK.md` | Updated test scope and device references |
| `docs/SKETCH-VERIFICATION.md` | This implementation and verification record |
| `docs/SKETCH-RESULTS.txt` | Captured local commands, test output and benchmarks |

## 6. Environment and reproduction notes

The [local log](SKETCH-RESULTS.txt) includes commands for the feature suites, export CLI, Go checks and native cross-build. Local tools ran on Linux with Python 3.12, Pydantic 2.13.4, Pillow 13.0.0 and Chromium 133. These are the additional setup, comparison and compile commands used in the scratch environment. They include baseline and post-change steps. Run the old helper build on the baseline and the new helper build on the feature branch. Temporary paths are not repository dependencies.

~~~sh
python -m pip install ziglang==0.13.0
python -m pip install ruff
python -m pip install --target /tmp/gotool go-bin==1.26.6
npm install --prefix /tmp/ch-head --no-audit --no-fund --ignore-scripts @sparticuz/chromium@133
node -e "require('/tmp/ch-head/node_modules/@sparticuz/chromium').executablePath().then(console.log)"
npm install --no-audit --no-fund --ignore-scripts --prefix /tmp/tools-ex mcp-excalidraw-server@2.2.0
export CHROME=/tmp/chromium
mkdir -p /tmp/sgbefore /tmp/sgafter
git archive 5d61b86 | tar -x -C /tmp/sgbefore
git archive HEAD | tar -x -C /tmp/sgafter
(cd /tmp/sgbefore && python windows/build.py --ui && cp dist/Windows/panel.html /tmp/before.html)
python windows/build.py --ui
cp dist/Windows/panel.html /tmp/after.html
python desktop_agent/notices.py /tmp/license
ruff format sketch_engine tests/test_sketch_engine.py
ruff check sketch_engine tests/test_sketch_engine.py
node --test tests/desktop.test.js
g++ -std=c++17 -O2 tests/quiet_capture.cpp -o /tmp/oldquiet
g++ -std=c++17 -O2 tests/quiet_capture.cpp -o /tmp/newquiet
ffmpeg -v error -f lavfi -i "flite=text='open calculator then snap left':voice=slt" -af 'adelay=700,apad=pad_dur=1' -ar 16000 -ac 1 -f s16le - >/tmp/in.raw
/tmp/oldquiet </tmp/in.raw > /tmp/old.raw
/tmp/newquiet </tmp/in.raw > /tmp/new.raw
cmp /tmp/old.raw /tmp/new.raw
wc -c /tmp/new.raw
python -m ziglang c++ -std=c++17 -Os -target x86_64-windows-gnu -o dist/BrowserNative.exe tests/browser_native.cpp -lgdiplus -lole32 -loleaut32 -luuid -lwinhttp -lcrypt32 -luser32 -lgdi32 -lshell32 -ldwmapi -lwinmm -lws2_32 -ladvapi32 -lwtsapi32
git diff --check 5d61b86
~~~

The default system Chrome did not start in this environment. Chromium 133 above ran the actual panel. The first site tour failed to decode an image before gallery preparation. Running the CI gallery step in a disposable copy resolved it. The first responsiveness run expected the older panel to start its microphone automatically. The revised harness first verifies mic-off, then opts in. Earlier local watch assertions expected retained duplicates and a password control to remain in preview. The updated tests separately check duplicate suppression, non-secret sensitive labels and termination on password controls. The default /usr/bin/go was not a Go compiler. The isolated Go binary ran the account suite.

## 7. Hosted Windows and Android results

[Run 52137953330](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52137953330) tested [25631e7](https://github.com/sivasaiboggu/SkyGlide/commit/25631e76c82c309067433191965143702f303028). The previous branch run was superseded. The build, desktop capture, native browser checks, Android build and both emulator jobs passed. API 26 and API 35 each ran 25 device tests. Windows reported five freehand surfaces and 25 ink surfaces across five simulated scales. This run preceded the later local verification, privacy, layout and grammar refinements. Release jobs are restricted to a manual dispatch on main.

The [Windows installer job](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52137953330/job/161222128424) also passed. Both publication jobs were skipped. The development-signed and unsigned artifacts are test builds, not production releases.

- All 32 synthetic transcripts matched after normalization. The strict exact and confident count was 29/32. The two isolated wake names still had draft confidence. Both prefixed scroll commands were confident. The six longer turns decoded correctly. No threshold was lowered to improve the count.
- A synthetic command passed the packaged Whisper DLL, the panel and a local Chrome fixture with a controlled bridge, then the native Notepad helper verified the draft and rejected a second use of the grant. The worker image appeared and cleared on that disposable window. Final transcript to readback took 676 ms in that trial. Browser launch and destination checks used fixture adapters. No real GitHub session or physical microphone was involved.
- Synthetic end-of-speech to observed scroll median / p95 / max was 805 / 845 / 847 ms. All 20 trials were under one second. RC43 reported 796 / 830 / 892 ms on a different runner. This is not a demonstrated latency improvement.
- On December 28, the final panel replay explicitly checked the feedback for both names against the 32 synthetic results from the hosted job. Both names produced feedback with zero actions. The draft signal never authorizes an action or changes standby. The original confidence limitation remains.

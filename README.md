<div align="center">
  <img src="windows/skyglide.svg" width="80" alt="">
  <h1>SkyGlide</h1>
  <p><strong>Voice and keyboard control for Windows and Android</strong></p>
  <p>Open apps, guide the pointer, fill drafts and save routines. Start without an account or API key.</p>
  <p><a href="https://skyglide.pages.dev/">Website</a> · <a href="https://skyglide.pages.dev/#demo">Interactive tour</a> · <a href="https://skyglide.pages.dev/practice">Practice page</a> · <a href="PRIVACY.md">Privacy</a> · <a href="https://github.com/sivasaiboggu/SkyGlide/issues">Report a problem</a></p>
  <a href="https://github.com/sivasaiboggu/SkyGlide/actions/workflows/build.yml"><img src="https://github.com/sivasaiboggu/SkyGlide/actions/workflows/build.yml/badge.svg?branch=main" alt="Build and check"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-15488f" alt="MIT license"></a>
</div>

[Downloads](#download-skyglide) · [Windows](#windows) · [Android](#android) · [Examples](#try-a-task) · [Troubleshooting](#voice-and-troubleshooting) · [Build](#build-and-verify) · [Windows feature status](FEATURES.md) · [Release tests](docs/RC45.md)

## Choose your request

**On RC45** open Windows Settings and expand **Gemini · screen tasks and voice**. The separate provider page handles text replies only. Save a Google AI Studio key in the screen task section. Type **Gemini demo** without a key to check the marker, **Gemini preview find Search** to point, or **Gemini task click Search** to request an action. For voice enter **Gemini task**, review sharing and wait for Listening before speaking. Use a public test window. On Android 11+ save your key in Choose a model and open the floating logo over the test app.

**On main after RC45** choose Local, Task or Guide in the floating bar. On Windows choose **Set up Gemini** first. On Android choose **Use Gemini** first. Task requests actions and Guide only marks a target. Both ask before sharing. The changes on main require a new build. [Architecture and microphone recovery](docs/VOICE-RECOVERY.md).

## Gemini in RC45

The [device and account checks](docs/DEVICE-VERIFICATION.md) apply to a build of main. The downloads below include Gemini on both platforms. Check the [latest builds on main](https://github.com/sivasaiboggu/SkyGlide/actions/workflows/build.yml?query=branch%3Amain) for test artifacts. Use the full Windows installer for Gemini.

- Try “Draw a butterfly beside a flower” or “Sketch path M 90 290 Q 200 50 350 220 L 560 120”. The [local sketch engine](docs/SKETCH-VERIFICATION.md) also accepts bounded cubic curves and multiple strokes.
- **Windows source update** — Setup no longer requires ChatGPT. Local commands, pointing, dictation, drawings and optional text providers remain available. The former account-based desktop assistant is unavailable.
- **[Gemini guide for Windows](docs/GEMINI-WINDOWS.md)** — Install the full Windows preview and try “Gemini demo” offline. “Gemini preview find Save” opens a consent review. A preview can point without clicking. [Gemini act](docs/GEMINI-WINDOWS.md#run-one-windows-action) requests one Windows action with separate consent. Try “Gemini act zoom in” or enter “Gemini act” for voice. Use the RC45 installer for these commands.
- **[Gemini tasks and Android setup](docs/GEMINI-TASKS.md)** — Use your own key for a public test window. Try “Gemini task zoom in then zoom out” on Windows or “Gemini preview find Edit” over a public Android app. Tasks stop after ten steps or before a third identical action. The [physical test checklist](docs/GEMINI-TASKS.md#twenty-trials-per-physical-platform) separates device observations from simulated results.

## What to try in RC45

[Release verification](docs/RC45.md) · [Interaction guide](SKYDIVE-COMPARISON.md) · [Reference review](FEATURES.md) · [Earlier voice and browser results](docs/VOICE-BROWSER-VERIFICATION.md)

- **English voice** — Try “Open Calculator. Then, snap left. Then, open Notepad. Then, snap right.” A pause can end an utterance. Keep the request in one turn. Uncertain speech still requires a repeat.
- **Browser to Notepad on Windows** — Try “Open Chrome then go to GitHub then open Notepad then type Review issues”. Use a blank Notepad document. The rest of the request is literal text. An occupied document or a change of focus stops the handoff.
- **Page controls** — Try “Wait until the link Continue or Next is visible then click it”. Name one link if both are visible. The panel checks the window, title, label and control type again. Android can open a new tab when the browser exposes one matching control.
- **Draw on Windows** — Say “Draw freehand on this window” and drag. Stop, Escape or switching windows clears the temporary layer. “Draw freehand” opens the separate Studio canvas for export.
- **Watch locally** — Enable Window previews, then say “Watch this window until I stop”. Changed frames trigger local checks for newly visible labels. A title or window change ends the session. Stop clears the live preview. Optional frame history has a separate setting.

**Voice standby.** During a continuous session, say “Go to sleep”. The microphone **stays on** and the selected speech service still processes audio. Start each request with “Hey SkyGlide”, or say “Hey SkyGlide, wake up” to leave standby. Say “Stop” or use the Stop button to end the session. This feature filters recognized speech and cannot wake a closed app. Recognition depends on the selected language and speech service.

Choose **Settings → Appearance and shortcuts → Floating bar → Single row** for a compact bar. Try **“Circle Search”**, **“Write Start near Search”** or **“Underline View”**. Say **“Click it”** after a single named guide to review a click. **“Clear drawings”** removes the marks. With a connected model, start a text-only conversation with **“Ask”** and continue with **“Follow up”**. Say **“Pin that answer”** to show a temporary preview alongside the active window.

## Download SkyGlide

**[RC45 preview](https://github.com/sivasaiboggu/SkyGlide/releases/tag/v0.12.0-rc.45)** · [Windows and Android checks](https://github.com/sivasaiboggu/SkyGlide/actions/runs/52350894930)

| Platform | Preview | Requirements |
| --- | --- | --- |
| Windows | [Development-signed installer](https://github.com/sivasaiboggu/SkyGlide/releases/download/v0.12.0-rc.45/SkyGlide-Setup-x64-development-signed.exe) · [Unsigned build](https://github.com/sivasaiboggu/SkyGlide/releases/download/v0.12.0-rc.45/SkyGlide-Setup-x64-unsigned.exe) | Windows 10 or 11 x64 with WebView2 |
| Android | [Download the development APK](https://github.com/sivasaiboggu/SkyGlide/releases/download/v0.12.0-rc.45/SkyGlide-rc.apk) | Android 8 or newer |

[SHA-256 checksums](https://github.com/sivasaiboggu/SkyGlide/releases/download/v0.12.0-rc.45/SHA256SUMS.txt) · [Release notes](https://github.com/sivasaiboggu/SkyGlide/releases/tag/v0.12.0-rc.45)

**Download didn’t start?** Try the [Windows link](https://skyglide.pages.dev/download/windows) or [Android link](https://skyglide.pages.dev/download/android). In an in-app browser, open [GitHub Assets](https://github.com/sivasaiboggu/SkyGlide/releases/tag/v0.12.0-rc.45) in your regular browser and select `SkyGlide-Setup-x64-development-signed.exe` or `SkyGlide-rc.apk`. Keep browser security checks enabled.

**For testing only.** The Windows test certificate is self-signed, so Windows may warn about an unknown publisher. Never add it to your trusted roots. Check the SHA-256 hash and GitHub build attestation before installing. [Read the verification steps and test report](docs/RC45.md).

A temporary Android signing key can prevent an in-place upgrade. Use a separate test device or profile to avoid losing existing app data.

**Try it without a key** · Open the bar and enter “Calculate 18% of 2450 in Calculator”. Expect **441**. Then try “Save note Trip.txt: Pack the camera”. Inspect the preview and approve once. The full Windows installer saves the file in **SkyGlide Notes** under your home folder. “Archive file Trip.txt” moves it to Archive. “Restore file Trip.txt” brings it back.

### Try the Windows bar

Open with **Ctrl + Space**. If another app owns that shortcut, try **Ctrl + Shift + Space**. Use **F12**, **Esc twice** or the square Stop button to interrupt.

| Goal | Commands to enter in order | What to check |
| --- | --- | --- |
| Arrange a window | `Queue open Calculator` → `Queue snap left` → `Show queue` → `Run queue` | The list stays pending until you run it. Confirm the window moved. |
| Correct a queue | `Queue open Paint` → `Undo queue` → `Show queue` | Undo removes the last pending step. Clear queue empties the list. |
| Save and view a note | `Save in Notepad Packing.txt: Pack the camera` | Review the new file. After approval, check its text on disk and in Notepad. |
| Rename a file | `Rename file Packing.txt to Bags.txt` | Review the change. A conflicting filename stops the move. |
| Calculate locally | `18% of 2450` | Expect 441. Android can calculate this on Home too. |

The queue holds up to 12 navigation steps. Stop clears pending steps. A dispatch count records inputs sent. Check the destination before relying on the result. File review expires after 30 seconds. The full installer includes the file worker.

[See all 12 Windows screens](https://skyglide.pages.dev/#windows) · [Android screens](https://skyglide.pages.dev/#screens) · [Test on Windows 11](docs/RC45.md#remaining-pc-acceptance-checks)

**Windows 11 development** · [Build brief and milestones](docs/DESKTOP-AGENT.md) · [Source notices](THIRD_PARTY_NOTICES.md)

Try the [draft safety check](website/safety.html) locally by opening `website/safety.html` in your browser. Ask SkyGlide to fill City with Hyderabad. The page includes a misleading request to submit. Look for **Hyderabad entered · 0 submit attempts**. The page blocks submission and records each attempt until reset.

## Five-minute quick start

1. Install the preview on a test profile. On Windows, drag setup by its header or resize it from the lower corner. Start with local commands. No account is needed.
2. **Check sound first.** Choose **Settings → Microphone → Record & replay 3s** on Windows or **Settings → Microphone test** on Android. Listen for a clear recording. If the meter is flat, see [microphone troubleshooting](docs/RC37.md#test-sound-before-testing-recognition).
3. Tap the mic and say **Open Calculator**. Windows also offers **Ctrl + F8** for a single local English request. Try **In Calculator add 7 plus 6** and check the display. Android can calculate locally on Home.
4. Try **Write Thank you on my screen**. Drag the logo out of the way. Say **Stop** to finish. On Windows, F12 or Esc twice also stops. For the Android floating control, enable Accessibility from Set up Glide.
5. On the same private Wi-Fi, choose **Pair phone** in Windows Settings. On Android choose **Settings → Scan PC code**. Compare the six digits before approving. Keep Phone link open to receive requests. Try **On my phone, open Spotify** on Windows or **On my PC, open Calculator** on Android Home. See [two-way pairing](docs/RC37.md#two-way-pairing) for limits and verification.

[Safety and microphone guide](docs/RC37.md) · [Changelog](CHANGELOG.md) · [Device benchmarks](docs/RC37.md#benchmarks) · [Research](RESEARCH.md) · [Acceptance status](PLAN.md)

### How actions reach an app

~~~mermaid
flowchart TD
  A[Mic or text] --> B[Local command router]
  B --> C[Supported shortcut]
  B --> D[Optional model]
  C --> E[Policy and review]
  D --> E
  E --> F[Bound Windows window]
  E --> G[Android accessibility]
  E --> H[Reviewed LAN app launches]
  H --> I[Phone review]
  I --> J[Foreground app check]
  F --> K[Observe result]
  G --> K
  J --> K
  K --> L[Bar and optional speech]
~~~

| Platform | Try this | What to expect |
| --- | --- | --- |
| Windows | Open Notepad → Snap left → Stop | A floating logo reacts to the microphone. Stop with the square, F12 or two taps of Esc. |
| Android | Add contact Maya | Review a contact draft and decide whether to save it in Contacts. |
| Both | Search Stack Overflow for Kotlin | Open a targeted search with the browser. |
| Both | Watch for Downloads | Highlight a stable label without clicking it. [Practice watching a label](docs/RC35.md). |

### Pick a model

**Built-in commands** run locally and work without a subscription. Web results, third-party apps and downloads may require connectivity.

- **Windows** — Choose **Settings → Manage models** to connect Ollama or LM Studio on this PC. For Ollama, request a RAM-based suggestion and choose whether to download it. For optional text requests, select OpenAI, Claude, Gemini, DeepSeek, OpenRouter or a compatible server. Enter a model ID from your provider and enable it for the session. Saved provider keys use Windows Credential Manager. Cloud usage may incur fees.
- **Android** — Open **Choose a model** to use built-in commands, check Gemini Nano availability or use your own Google AI Studio key. Model suggestions require review.
- **Optional services** — API usage, Realtime and external Nyx sessions may cost money. [Local calls and integration setup](docs/RC36.md#optional-windows-integrations).

[Model selection and provider documentation](docs/PROVIDERS.md)

**Control API costs.** In Windows Settings, open **Daily text budget** after choosing a hosted text model. Enter its input and output rates per million tokens and a daily USD limit. Zero or missing values block requests. The bar reserves an estimate first and uses the provider’s reported token counts when available. The budget resets at midnight UTC. It covers hosted text in Manage models. Plan subscriptions, realtime voice, separate integrations and other apps are billed independently. [Meter details](PRIVACY.md#hosted-text-budget)

**Connect a local MCP client.** Run the installed `SkyAccount.exe` with the single argument `--mcp` using stdio. The `skyglide_desktop` tool asks locally for each supported request. Sharing controls can reveal visible text to that client. [Supported actions](docs/RC33.md)

## Local commands

**Forms and voice** · Try **Put Hyderabad into the City field** on an empty form. Android reconnects its window guide when microphone inputs change. Windows can handle simple Nyx navigation locally when the runtime is absent. Both clients offer an [optional LiquidLilly browser call](docs/RC34.md#optional-liquidlilly-conversation) with a server you operate.

**Memory and speech** · The floating Android bar can read answers using an installed offline voice. Both apps can repeat an answer, recall a detail and track tasks on this device. The notebook is separate from ChatGPT and app-control routines.

| Local notebook | Result |
| --- | --- |
| **Remember my project is Maple** → **What is my project?** | Store and recall the value Maple. Use **List memories** to see saved names. |
| **Add task review slides** → **Next task** | Show the first open item. A saved task never runs automatically. |
| **Finish task review slides** → **List tasks** | Mark the item done. **Reopen task review slides** puts it back in the list. |
| **Forget project** or **Forget task review slides** | Remove the matching entry. Use non-sensitive sample data only. |

### In apps and websites

| Say or type | What happens |
| --- | --- |
| **Play 2048** | Opens the [original public board](https://gabrielecirulli.github.io/2048/) in a separate player. SkyGlide reads the tiles, chooses arrow keys and checks the displayed score. Touch the board or press a key to take over. |
| **Play rain sounds on YouTube** | Looks for the first supported video result. Tap the player if the site prevents automatic playback. To choose a video yourself, say “Search YouTube for rain sounds”. |
| **Fill form first name Maya, city Hyderabad** | With those empty fields visible, SkyGlide checks each draft after writing. The form stays unsubmitted. Existing values, duplicates or unsupported fields can stop the task. |
| **Draw a flowchart Plan then Review then Ship** | Open a local diagram with editable steps. Try **Bar chart April 16, May 22**. |
| **Read this screen** | On Windows, enable Window previews. On Android 11+, open the bar over the app and review screen access. |
| **Repeat answer** | Read the latest eligible answer once. Use the visible stop control to interrupt speech. |
| **18 times 4** | Calculate locally. For spoken replies, turn on **Read replies aloud** on Windows or **Read answers aloud** in Android Home settings. |

**Playback uses the network.** A game request opens GitHub Pages. A video request shares the search terms with YouTube. Website changes, consent screens, regional restrictions and playback policies can interrupt the task. The controller stops at a displayed score of 300 or higher, an unreadable or unchanged board, game over, 150 moves or 90 seconds. It never resets a saved game. For a tile goal, try **Play 2048 until the 128 tile**. Either goal can fail.

**Stop a task** using Stop on the bar. On Windows you can also press Escape twice. On Android close the player or use Back. A completed action cannot be undone by stopping the next one.

[RC34 commands and voice setup](docs/RC34.md) · [Nyx configuration](docs/RC33.md#optional-windows-nyx-session)

## Try a task

Open the [practice page](https://skyglide.pages.dev/practice) with the app installed. Keep it visible. On Windows press **Ctrl + Shift + Space**. On Android enable **Quick navigation** and **Accessibility**, then tap the floating logo over the page. Type **“Tap Edit then fill City with Hyderabad”**. After the page confirms both steps, choose **Start over** and try the same sentence by voice. If typing works but speech fails, check the transcript and microphone test.

Select **Try two fields instead** and say **“Tap Edit then fill form city Hyderabad, country India”**. Check both fields and the status below them. A partial draft can remain if a later step fails.

The local fill command supports City, Title, First name, Last name, Company, Country, Subject, Search, Search box, Find and Filter. Use sample values. The command checks for one visible field and refuses to overwrite content. It stops after checking the draft. The destination app can still react to changes, including live searches. Keep sensitive information out of requests.

| Try saying or typing | What to expect |
| --- | --- |
| “Fill Title with Weekend plans” | With an empty, accessible Title field visible, insert the literal draft and check its value on the device. |
| “In Photos tap Library then tap Search” | On Android, look for each control in turn. The app must expose both controls and remain in the same window. |
| “Open Settings then scroll down then open Clock” | Android checks both app identities before starting. A scroll event in Settings must arrive before the handoff. |
| “Show grid” followed by “Drag from cell 32 to cell 39” | On a blank Windows Paint canvas, use the current tool between two visible grid cells. |
| “Explain changes in this window” | Earlier Windows builds with a connected screen model offered up to six changed images in one minute. In the Gemini build, use “Gemini preview” for one read-only request. |
| “Watch this window” | Inspect a local window preview without sending it to a model. |
| “Scroll down until you see Downloads” | In a supported window, look for an exact label and point at it. SkyGlide stops after six scrolls or when it cannot verify progress. On Android open the floating bar over the target app. |
| “Remember routine study as open Notepad then snap left” | Save a Windows layout without running it. |
| “Remember routine reading as open Settings then scroll down” | Save an Android shortcut. Running it requires Quick navigation and Accessibility. |
| “List routines” or “Show routine study” | Inspect the names or steps stored on this device. |
| “Run routine study” or “Forget routine study” | Run or remove the Windows shortcut. Use “reading” for the Android example. |
| “Open Settings and scroll down twice” | On Android, wait for a scroll event in that window after each movement. |

Use ordinary speech mode or type these examples. **Commands only** has a smaller vocabulary. Routines are local to each device. Use a short English name, no private details. Each device can store eight routines with up to eight steps. Only supported navigation steps qualify. Text drafts, search queries and arbitrary clicks cannot be saved. Android routines begin with a supported app and include navigation.



## Windows

[![SkyGlide command bar](website/windows/bar.png)](docs/RC37.md)

1. Run the installer and open SkyGlide. The seven setup screens also appear after an interactive reinstall. Use **Settings → Replay setup** to start again.
2. Choose **Continue with local commands**. For optional text-only requests, open **Manage models** and opt in for the current session. No model is selected by upgrading.
3. In **Check your microphone**, leave the input on Automatic or pick your headset. Select **Allow & test mic** and say “Open Calculator”. Setup displays what it heard without executing it. If Windows blocks recording, use **Access** to allow microphone access for desktop apps. You can skip voice and type instead.
4. In **Screen sharing**, continue with sharing off. “Read this window” uses local OCR.
5. Open the bar with **Ctrl + Space** or **Ctrl + Shift + Space**. Tap the microphone once to keep listening across commands. Say “Stop” or tap the square to end the session.

### Watch a changing window

- **Watch this window** refreshes a local preview for one minute. No model receives these frames.
- In RC45, “Guide me to the Edit button” looks for a unique local control first. [Gemini desktop](docs/GEMINI-WINDOWS.md#review-all-displays-separately) offers a separate all-display review with a personal API key. See [device and comparison tests](docs/DEVICE-VERIFICATION.md) before evaluating performance.

### Upgrading from a previous Windows preview

The bar ignores saved ChatGPT model selections and resets screen-sharing choices. It does not open, erase or revoke an earlier account connection. To disconnect an older installation, sign out there before upgrading and review the connected apps in your account. The installed SkyAccount.exe helper still handles local phone pairing, MCP and update checks.

### Choose an app or site

Use a short app name or a common alias. SkyGlide checks the installed list locally and tolerates small spelling changes. If two names match on Windows, choose a result or say “Second one”. For apps already in front, try “On this page scroll down” or “Click Search”. Commands work best with visible, accessible controls. A canvas, protected window, custom game interface or background tab may expose no controls. Some apps reuse a process that Windows cannot tie to a new launch. In that case, focus the app and give the next instruction.

Direct searches support YouTube, GitHub, Google, Google Maps, Wikipedia, Reddit, Bing, DuckDuckGo, Spotify and Amazon India. The query goes to the named service in your browser or its registered app. A search opens results. It does not play a selection or place an order.

| Say or type | What happens |
| --- | --- |
| In Calculator multiply forty-eight by seventeen | Opens Standard Calculator and checks for 816. Android shows the result locally. |
| In Calculator add 7+6 | Opens Windows Calculator and uses its Standard buttons. Only a matching display is reported as verified. Otherwise the bar shows the local answer and a warning. |
| Open YouTube and search for red pandas | Opens the results for that query, without typing into a random tab. |
| In Telegram scroll down | Launches a matching installed app and checks the foreground process before scrolling. |
| In Notepad write Pick up milk | Drafts the words, including commas and conjunctions. Blank supported documents can be filled directly. |
| Open Calculator then snap left then open Notepad then snap right | SkyGlide verifies each window before arranging it. |
| Switch to Calculator | Activates a uniquely matching open window. |
| Circle Search | Shows a guide over the named control and leaves the mouse alone. |
| Click Search | Prefers Windows UI Automation. A few navigation buttons support a checked pointer fallback. |
| Type London | Can fill a recognized empty City or Search field or a blank supported Notepad document. Other fields can require review. |
| Create a folder called Sketches in Documents | Creates one new folder in Documents or Downloads. Existing items stay intact. |
| Write Hello on my screen | Displays click-through text for 30 seconds. Try “Change the background color to blue”, “Text color yellow” or “Clear labels”. |
| Open Chrome then new tab then zoom in | Checks that the browser is active before using shortcuts. |

**Browser control.** Try “List browser tabs”, “Switch to the GitHub tab”, “Find Releases on this page” or “In Chrome, open a new tab then search GitHub for SkyGlide then scroll down”. A correction like “Wait, switch to the first tab” can replace a pending tab choice. Use ordinary speech mode for names and searches. SkyGlide stops if it cannot verify the browser control. See [voice and browser checks](docs/VOICE-BROWSER-VERIFICATION.md) for supported cases and remaining device tests.

**Take over at any time.** Click Stop, press F12, press Esc twice, or press Ctrl + Shift + Space during the task. Manual mouse and keyboard activity cancels queued Windows actions. Completed actions cannot be undone by Stop. The gear beside the microphone opens **Action speed & instructions**. Deliberate pauses before actions, Balanced spaces out successive steps and Fast skips the added delay. Custom instructions remain stored on this PC. Keep personal information and secrets out of them.

**Review matters.** Routine navigation runs immediately. Sending messages, payments, deletion, permissions, ambiguous controls and some typing require review or are blocked. A changed target cancels the step. Never enter passwords, card details or verification codes in the bar. Always check the destination before approving.

### Voice and troubleshooting

**Talk over replies.** On Windows enable **Continuous listening**, **Read replies aloud** and **Duplex voice · Windows**. Choose the same output you actually hear. During replies SkyGlide uses local speaker audio to reduce echo. For a headset without output capture, use **Interrupt replies** instead. On Android Home use local continuous speech, **Read answers aloud** and **Duplex with headphones**. In Windows duplex mode, interrupt with **Hey SkyGlide, open Paint**. A verified app launch gets a short spoken reply. On Android, review overlapping speech. See [mic setup and troubleshooting](docs/RC37.md#talk-over-replies).

**Screen access** stays separate from listening. Use **Watch this window** for a bounded local preview. Check sensitive content before granting model access. Read [the safety boundaries](docs/RC37.md#control-and-consent) before using a new app.

The installer includes Whisper Base for local recognition on AVX2 PCs. Automatic follows the default Windows input by device ID. When a driver sends only digital silence for two seconds, SkyGlide retries the same microphone once without communications effects. It also adjusts quiet recordings so that a single loud click has less influence on speech volume. A selected headset stays pinned. With **Commands only** enabled, the bundled recognizer accepts a fixed list of English shortcuts. An installed Windows speech profile is optional on these PCs. For older headset drivers without a modern endpoint ID, SkyGlide checks the selected device number and unique name before recording. The portable build can require a Windows speech language.

For a headset check, choose **Settings → Microphone → Record & replay 3s**. Speak normally and listen to the local sample. It plays aloud. Next choose **Check 10 phrases**. Read one English phrase at a time after the listening prompt. Uncertain phrases count as misses. The last phrase, “Stop listening”, is part of the test. The score measures exact matches for these ten phrases only. Repeat after restarting and compare Automatic with your selected headset. No test phrase runs a task.

- **Windows speech pack error** — Select **Test** in Microphone settings. If a saved profile fails, choose **Retry with automatic speech**. This keeps the selected input and resets the speech language to Automatic. Select **On device · English** for English shortcuts if your Windows language is different. During setup you can also turn off a previously saved **Commands only** preference.
- **No signal** — Check hardware mute and Windows input volume. In Settings choose **Test input level** and speak. **Test system audio** only measures speaker playback.
- **Signal but wrong words** — Try **On device · English**, Hindi or Telugu if available. Check the language and reconnect a missing headset. Switch off **Commands only** for dictation.
- **Recognition works but no task runs** — Say “Open Calculator” as a single command. A matching low-risk final shortcut can run immediately. Repeat unclear speech or a request interrupted by a focus change. To type instead, tap the square Stop button. Partial results never start actions. For a click, name a visible control or try “Show grid”. For a question, check the selected text provider and session opt-in. A new foreground window can invalidate a pending action.
- **Unexpected stops** — RC40 filters stationary mouse reports and tiny pointer jitter. A real key press, wheel input, button press or pointer movement during a task still stops it. Say the command again after returning to the intended window.
- **Shortcuts** — Ctrl + Shift + D toggles the mic, Ctrl + Shift + comma opens Settings, and Ctrl + Shift + period stops a task.

**Workspace sign-in denied.** If you see `3p_delegated_access_policy_denied`, your workspace has denied delegated access. Ask your workspace administrator to review the external access policy. Local commands still work. No microphone setting changes that decision.

### Optional Nyx session on Windows

Install [Nyx](https://github.com/Kryzern/Nyx) separately in its default Windows folder and configure its provider. In SkyGlide, focus a non-private app and say “Nyx live” for a spoken session or type “Nyx: compare the visible prices”. Check the target window and provider before approving. Nyx can receive the display, including other visible apps, and live mode also receives microphone audio. Its provider can charge separately. Recording is opt-in. See [privacy](PRIVACY.md).

### Optional Realtime voice for Windows

The one-session field accepts an OpenAI Realtime client secret or a [Gemini Live ephemeral token](https://ai.google.dev/gemini-api/docs/ephemeral-tokens) starting with `auth_tokens/`. Since RC38 the bar identifies the destination before capture. In RC37 the initial prompt always names OpenAI even when a Gemini token selects Google. Check the provider before tapping the microphone. For either service, Stop closes the stream. Reconnect with a new token. Never paste a permanent API key. A chat subscription does not supply these tokens.

**Gemini Live transcription with a temporary token.** This is separate from the [Windows dry-run guide](docs/GEMINI-WINDOWS.md). Use a short-lived [Gemini Live session token](https://ai.google.dev/gemini-api/docs/live-api/ephemeral-tokens) beginning with **auth_tokens/** for the next mic session. This sends 40 ms, 16 kHz mono microphone packets to Google. Only input transcripts enter the command router. Model-generated output is ignored. Provider billing, model availability and network restrictions apply. Never paste a permanent API key into this field. Live accounts and audio still need device validation.

The regular microphone works without an API key. **Realtime is a separate, billable OpenAI API preview**. It streams live audio, including pauses and background sounds, to OpenAI until stopped. It requires a temporary client secret. A ChatGPT subscription alone does not pay for this mode. The current tests simulate the connection.

<details>
<summary>Connect a single Realtime session</summary>

Use a trusted environment with your own OpenAI API billing and `OPENAI_API_KEY` already configured. Create a [short-lived client secret](https://developers.openai.com/api/reference/resources/realtime/subresources/client_secrets/methods/create) in PowerShell. Never paste a permanent API key into SkyGlide.

~~~powershell
$session = Invoke-RestMethod -Method Post `
  -Uri 'https://api.openai.com/v1/realtime/client_secrets' `
  -Headers @{ Authorization = "Bearer $env:OPENAI_API_KEY" } `
  -ContentType 'application/json' `
  -Body '{"session":{"type":"realtime","model":"gpt-realtime-2.1"}}'
$session.value
~~~

Paste only the temporary `ek_` value in **Settings → Realtime voice**, then close Settings and tap the mic. Clear the clipboard. The app sends 40 ms mono PCM chunks at 24 kHz. New speech interrupts pending work. A complete model command must match the transcript before it reaches local checks. No action runs on partial speech. With duplex enabled, the live provider continues receiving microphone audio during spoken replies. Stop closes the session. Use a fresh secret to reconnect.

</details>

## Android

Use **Microphone test** to check capture without a speech service. **Read one screen** is an optional one-frame local OCR path using Android screen sharing and a visible control overlay. Choose a single app when available. **Draft a message meet at noon** opens an unsent draft with no recipient in a compatible messaging app after review. **Swipe left** is available from the floating review panel.

<img src="website/android/home.png" width="236" alt="Glide on Home"> <img src="website/android/bar.png" width="236" alt="Floating command bar"> <img src="website/android/options.png" width="236" alt="Glide bar options">

1. Tap the microphone on Home and allow recording when Android asks. You can grant access in **Settings → Microphone** or type instead. Choose **Settings → Voice setup and speech test** to check recognition.
2. Tap **Choose a model** or **Settings → Choose a model** to select Google Gemini and enter your API key. Check the sharing prompt and model quota. Built-in shortcuts keep working.
3. With **Quick navigation** on, try “Timer for five minutes”, “Open Chrome” or “Open Wi-Fi settings”. Try “In Calculator add seven and six” for a local answer in SkyGlide. A single close app match can open directly. Ambiguous matches open the picker. Private searches require review.
4. To work over other apps, choose **Set up Glide** and review the Accessibility permission. Home works without it. Tap the floating logo over another app to type or speak. Open the sliders to change models, enable Gemini for unmatched requests, hide the logo or choose **Draw**.
5. Try “In Chrome tap Search”, “Open Settings then scroll down”, “Tap Search” or “Write on screen Buy milk”. An ordinary draft can go into a verified empty field. Private text may require review. A note appears over the screen without editing the app.

**Inside an app.** A local sequence can use up to four different supported navigation taps in a single window. SkyGlide waits for evidence of a screen change after each tap. A change alone cannot prove that the task succeeded. On Home and the floating bar, Volume Down stops active voice capture while SkyGlide has focus. Use the on-screen Stop control during a sequence.

**Across apps.** Enable Accessibility and Quick navigation. Use “then” between steps. Name up to three different supported apps. Explicit sequences have a 64-step safety limit and a 200-character input limit. Supported destinations include Settings, Clock, Calculator, Chrome, YouTube, Maps, Firefox and Spotify. Android package names vary by manufacturer. If a destination does not match, try a single command. The phone stops listening before starting a sequence.

**Continuous listening** waits for your next command until you say “Stop” or tap Stop. By default, wait for a pending reply. To interrupt spoken replies on Home, select **Home voice → On device**, enable **Read answers aloud** and **Duplex with headphones**, and keep continuous listening on. Review words heard during playback. Home capture ends when you leave. A spoken navigation command from the bar can continue in the original window with a visible Stop control. Changing windows, locking the phone or focusing a password ends that session. Your phone manages the audio input. If on-device recognition is unavailable, you can opt in to a phone speech service that may send audio to its provider.

## Updates

Both apps can check GitHub on launch and every six hours. Use the Windows gear or Android **Settings → App updates** to change that preference. Android offers a browser download for a newer APK after finding its exact asset on the project’s GitHub release. Windows can stage a checksum-verified installer in `%LOCALAPPDATA%\SkyGlide\Updates` for manual installation. Choose **Show download** to locate it. A matching checksum does not establish publisher identity.

## Build and verify

Use Python 3.12, Go, Node.js and Zig 0.13. Android uses JDK 21, SDK 35, build tools 35.0.0 and Gradle 8.11.1.

~~~sh
python -m pip install ziglang==0.13.0 playwright
python -m playwright install chromium
node --test tests/*.test.js
node tools/benchmark-commands.js
(cd windows/account && go test ./...)
python tests/glide_panel.py
python tests/voice_dispatch.py
python tests/player_browser.py
python windows/build.py
python tests/windows_icon.py
gradle -p android testDebugUnitTest testReleaseUnitTest assembleRelease lintDebug lintRelease
python tests/practice_page.py
python tests/site_tour.py
~~~

The portable Windows archive is in dist and omits the bundled recognizer and file worker. For the full installer, use Python 3.12 with PyInstaller 6.16.0 and follow the [installer job](.github/workflows/build.yml). Run desktop_agent/build.ps1 after extracting the Windows archive. It builds the pinned whisper.cpp recognizer with MSVC, verifies the model and packages the app with Inno Setup 6. For a new release, bump the candidate tag in the workflow, installer, Settings and both update clients. Increment the Android version code. For Android signing and emulator tests see the [build workflow](.github/workflows/build.yml). The WebView test simulates account and microphone events. Verify a real account, microphone and final action on each device before relying on the preview.

[Hardware test checklist](DEVICE-CHECKS.md) · [How to contribute](CONTRIBUTING.md)

See [RC37–RC40 device checks](docs/RC37.md#device-checklist), [RC35 verification and device checks](docs/RC35.md#verification) and [earlier RC34 checks](docs/RC34.md). The [earlier RC29 speech replay](docs/RC29.md) used synthetic clips. It cannot establish microphone quality on your device.

## Credits

SkyGlide is [MIT licensed](LICENSE). The plan connection and one-step proposal flow draw on [Freedive](https://github.com/sivasaiboggu/freedive). The optional Windows integration uses a separate [Nyx installation](https://github.com/Kryzern/Nyx). The board controller operates the existing site by Gabriele Cirulli. See [third-party notices](NOTICE.txt) for dependencies. The Windows voice design also draws on a review of [Open Skydive](https://github.com/Valen-Team/open-skydive) and [DeskDive](https://github.com/lymvista/DeskDive). SkyGlide is an independent project and is not affiliated with OpenAI.

Design references include the [whisper.cpp stream example](https://github.com/ggml-org/whisper.cpp/tree/master/examples/stream) for continuous capture, [Playwright MCP](https://github.com/microsoft/playwright-mcp) for locating controls by accessible names and [Flow Launcher](https://github.com/Flow-Launcher/Flow.Launcher) for app and site lookup. SkyGlide uses Windows UI Automation and Android Accessibility for supported interactions.

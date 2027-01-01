# SkyGlide compact controls · development build

## First run

Use a disposable local profile with public test content. Leave cloud providers disconnected. Check the exact GitHub Actions revision on the download page before comparing builds. Download the Windows installer archive or Android candidate archive, extract it and compare the included SHA-256 checksum with the executable or APK. A matching checksum checks the download. It does not establish publisher trust.

On Windows, open the extracted installer only if you trust the project. The unsigned build lacks trusted publisher identity. Do not add a development certificate to your trusted roots. Choose Start now. The default microphone and built-in commands are ready without device selection. Tap the mic to begin. Click the logo to collapse an idle bar and click again to expand it. Drag the logo to move the bar. The three dots open Settings, including Next request. Local multi-step plans can pause for up to 15 seconds. If the input was already being prepared, the controller may cancel and ask for a fresh task. Stop or press Esc twice to cancel. Elevated and secure desktops are outside normal control.

On Android, open the extracted SkyGlide-rc.apk in Files on a test profile. Review Android's installation prompt. A temporary signature may conflict with an existing installation. Keep existing app data and use another test profile if this happens. Review Microphone and Accessibility separately. For sideload restrictions, see App info → More → Allow restricted settings only on a trusted build. Respect administrator or Advanced Protection blocks. In the floating panel, the settings icon exposes available modes and Fastest step pacing. With text present the action button runs the draft. During capture or review it becomes Stop.

## Spending and privacy

Windows hosted text requires daily and monthly caps plus input and output prices. Use the highest applicable prices. Both ledgers use UTC. An incomplete stream retains the estimate. The initial monthly estimate includes the daily record available at upgrade. Earlier usage is unknown. Select **Block unmetered AI in this bar** to restrict the panel's other AI integrations. For a zero-cost local trial, leave text limits at zero, use on-device speech and leave external apps disconnected.

Android Gemini defaults to zero new requests. Models offers a monthly attempt limit shared by retries, Live and fallback requests. Attempts use Pacific time and include available daily usage at upgrade. A phone-side request count cannot verify Google billing. Use built-in commands for a local trial. External speech and model services can receive voice, text or screen content when enabled.

## Acceptance matrix

A partial entry indicates a limited path or missing real-device evidence. No physical success rates are inferred from controller fixtures. Use the [20 tasks and acceptance thresholds](REBUILD-CHECKS.md) on both platforms.

| Feature | Windows | Android | Check |
|---|---|---|---|
| Launch and shortcut | Partial | Partial | Tray and shortcut, bubble and notification |
| Voice and push-to-talk | Partial | Partial | Input meter, first partial and final phrase on hardware |
| Hands-free | Partial | Partial | Wake gate with unrelated speech and echo |
| Voice and typing | Partial | Partial | Alternate input without duplicating actions |
| Work during speech | Partial | Partial | Preview or prepare only until a final command |
| Screen changes | Partial | Partial | Approved windows, fresh targets and private-screen refusal |
| Local actions | Partial | Partial | Real foreground window, literal readback and gestures |
| Cross-app plans | Partial | Partial | Check foreground identity before each handoff |
| Interrupt and correct | Partial | Partial | Delayed response, replacement and cancellation |
| Progress display | Partial | Partial | Confirm state and visible stop at small sizes |
| Draw and explain | Partial | Partial | Compare overlay alignment with underlying target |
| Voice styling | Partial | Partial | Change colours independently |
| Teach | Partial | Partial | Assert zero input while pointing |
| Spoken responses | Partial | Partial | Interrupt output without echoing into a task |
| Dictation | Partial | Partial | Ordinary empty field, protected field and focus loss |
| Pointer speed | Partial | Partial | Time movement and check target before input |
| Default and Fastest | Partial | Partial | Compare local pacing without skipping verification |
| Spending | Partial | Partial | Submitted usage, retained reservations and attempt caps |
| Sensitive actions | Partial | Partial | Review or refuse unsafe actions, reject stale approval |
| Stop and takeover | Partial | Partial | Measure stop latency and physical takeover separately |

## Device gate

1. Windows first. In Settings run the input meter, then Record and replay, then Test with “Open Calculator”. Check the selected endpoint and first signal. In Local, run “Open the notes app and type hello” in a new blank Notepad five times by typing and five times by voice, each time in a fresh blank document. Inspect the literal result and try Stop during a delayed command.
2. On Android run Record and replay and Check English speech. Say “Open Calculator”. Check the timing labels. Test a blank supported Notes app with Accessibility enabled and a separate non-empty note that must remain unchanged. Test Stop from the notification.
3. Record app revision, OS version, audio route category, result and time. Keep audio, images, device names, personal text and keys out of reports. Full acceptance requires 60 real trials per platform and an hour on hardware. No public release until acceptance and signing are resolved.

## Start without setup

On Windows choose **Start now** on the welcome screen. Tap the microphone to start, or type straight away. The app follows the Windows default input and uses built-in commands. No provider key or microphone selection is required. Customize is optional. An existing pinned headset is still honored. Running Start now from Replay setup resets the pin and language to automatic. Use Settings to pin a device again if needed.

On Android tap the microphone. The device chooses the input. Automatic language mode tries the device locale and then Indian and US English when the on-device service specifically reports a missing language. Explicit languages stay fixed. Android may need microphone permission or a speech pack. A separate system speech service can process audio remotely and still requires permission.

Try “Notes open cheyi tarvata type Hello World”, “YouTube pe search karo Red Pandas”, or “Click the City field then type Jaipur”. For field trials use a visible, empty, uniquely named public field. Only the draft is requested. No Enter or Submit. Search queries go to the named website. For the notes test use a fresh blank Notepad or an eligible empty Keep or Samsung Notes editor.

### Website and dictation checks

Try “Open Chrome and go to github.com and search for SkyGlide”. Use Chrome, Firefox, Edge or Brave, with GitHub, YouTube, Google or Reddit. The browser must be installed. On Android a successful handoff means Android accepted the explicit website request. Verify the result page separately. On Windows try “Instead open Paint” while a previous launch is still waiting. Any queued movement from that old plan should be cancelled.

For Android dictation, focus an empty public editor, tap the floating logo and say “Dictate Hello World”. Keep the editor in focus. SkyGlide checks the text once inserted and will not retry the write automatically if the field changes. It does not send the draft.

### Multilingual speech

On Windows, Automatic starts in the device language. A speech language selected in Settings overrides it. If an eligible shortcut appears, repeat the request or choose Edit suggestion to put it in the text box. Check the text and press Enter to run. Ignoring the suggestion never executes it. On Android 14 or later, automatic on-device recognition requests high-precision language switching. Support depends on the installed recognizer and speech packs. A fixed language disables switching.

Try these first by typing, then speaking. All three request a YouTube search for Red Pandas in Chrome. Search terms go to the website.

- Chrome kholo aur YouTube pe Red Pandas search karo
- क्रोम में यूट्यूब पर Red Pandas खोजो
- క్రోమ్ లో యూట్యూబ్ లో Red Pandas వెతుకు

A typed success verifies routing. Check the actual transcript and destination separately when speaking.

### Everyday commands

- “Could you please take a note saying Red Pandas” opens a blank Notes editor for a draft. Windows uses Notepad. Android needs a supported Notes app.
- “Open up Google Chrome and look up SkyGlide on GitHub” targets the named browser. A search shares the query with the site.
- “नोट्स में लिखो Red Pandas” and “నోట్స్ లో రాయి Red Pandas” request a draft. Try these as text first to check the editor independently of speech.

On supported Android devices, automatic language switching includes vocabulary for all three languages. The vocabulary contains no personal data. Windows uses the device language by default. A second, vocabulary-assisted reading in Hindi or Telugu can suggest an exact navigation command for editing. A different reading cannot execute automatically.

### Verify a website or search inside an app

- Use “In this app search for Red and Blue” to draft a query in an empty public Search field without pressing Enter. Use the floating bar over the target on Android. Multiple Search fields or an occupied editor stop the write.
- Use “In Chrome, search GitHub for Red Pandas then scroll down” for a website. Android needs Accessibility, a named browser and a visible native address with the full matching HTTPS URL. If a browser hides the scheme, redirects, omits the address or cannot expose one scrollable document, check the page yourself. SkyGlide does not retry a dispatched scroll.
- Windows reads the active browser document URL. Android checks a native toolbar address in the named package. Neither proves the quality or contents of a result. A URL match never authorizes sending a form.

- “In this app tap Library then search for Red and Blue” opens Library before filling a single empty search box. Inspect the draft before submitting.
- “In Chrome, search GitHub issues for Red and Blue then scroll down” uses GitHub's issues filter. Repositories, pull requests and discussions also have their own filters.
- In Android Voice Doctor choose English, Hindi or Telugu and say the displayed phrase. No action runs. On Android 13 or newer check the matching pack first. A separate Request pack button asks Android to download it when supported. Check availability again after the download.

### Navigation and interruption

Try “In this website tap Filters then type Jaipur into City” on a public test page with an empty labelled field. Check the value yourself before submitting. On Windows a small count over the logo previews supported local navigation and draft steps. Editing discards the parse. Nothing is clicked or read from the screen while preparing this preview. The count treats selecting and filling a named field as one step.

On Android, Pause holds a running sequence after it has bound to the target window. Stop remains available. Resume checks the active app, window and password focus. A pause cannot undo an input already sent. The total pause allowance per stage is 15 seconds. Changing windows while paused can cancel the sequence.

Windows Automatic uses a separately installed Whisper Small model for Hindi and Telugu device locales when available. Explicit model choices take priority. On Android 14 and later, automatic local speech can narrow its switching list after the recognizer reports installed packs. This affects subsequent listening turns and does not start a download. Test transcription separately from typed control.

### RC48 task examples

Use an app or website with accessible labels and empty fields. These commands prepare drafts without submitting them.

- In this app go to Library and find Red and Blue
- In this website wait for Filters then tap it and set City to Jaipur
- शहर में जयपुर लिखो
- నగరంలో హైదరాబాద్ రాయి

Wait checks the named control again before tapping. Only the named control can trigger the requested navigation. Several matching controls, an occupied field or a changed window can prevent completion. Type first to check routing separately from the microphone. Recognition of Hindi and Telugu remains experimental.

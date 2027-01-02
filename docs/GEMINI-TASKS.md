# Gemini screen tasks on Windows and Android

This is a development feature for eligible adult developers testing public content. Start offline. The current release number is shown on the [downloads page](https://skyglide.pages.dev/#downloads). RC43 and earlier builds cannot run these commands.

## Try it without a key

Open a public test window, for example the [practice page](https://skyglide.pages.dev/practice). In Windows use the floating bar. On Android set up Accessibility as described below and tap the floating glider. Type **Gemini demo**. Look for the marker near the center and verify that no button was pressed. This path uses a saved reply without a provider call. No microphone permission is needed.

## Choose what to share

1. Check [Google's terms](https://ai.google.dev/gemini-api/terms), [pricing](https://ai.google.dev/gemini-api/docs/pricing) and [project limits](https://aistudio.google.com/rate-limit). Use an eligible developer project without billing if you need zero cost. Free access depends on model, project and location. Do not attach billing to complete a test. Google restricts the service to adults and imposes additional regional and use restrictions. Never use private, sensitive or confidential content. People may review unpaid requests and Google may use them to improve products.
2. Create your own restricted [AI Studio key](https://aistudio.google.com/apikey) on your device. Do not send it to another person or put it in source code, a build script, a terminal, a recording or an issue.
3. **Windows** — Open Settings → Set up Gemini from RC46 or Gemini · screen tasks and voice in RC45. The separate text provider page cannot configure screen tasks. Save the key in Windows Credential Manager. See the [worker and installer instructions](GEMINI-WINDOWS.md). Legacy sign-in and the separate real-time token field are unnecessary.
4. **Android** — Choose a model → Google Gemini. Enter your key, select the model, read the consent and choose Use Gemini. Android Keystore protects the encryption key. Choosing a cloud model allows unmatched Home requests, including completed speech transcripts, to go to Google as text. The separate screen path uses the floating bar. Gemini Nano and built-in commands work independently.
5. Verify the attempts counter before and after a test. It counts local attempts by model since Pacific midnight, including failed attempts. Other devices can use the same project quota. At the December 28, 2026 review, Google listed 65,000 tokens per minute for [Gemini 4 Live on the free tier](https://ai.google.dev/gemini-api/docs/rate-limits#gemini-4-live). Its table did not specify a daily or per-minute request count. Check the dashboard before testing.

| Command | Windows | Android floating bar |
|---|---|---|
| Gemini demo | Offline marker | Offline marker |
| Gemini preview find Edit | Image review, guidance only | Guidance only after consent |
| Gemini act zoom in | One action | Use a supported phone command instead |
| Gemini task | Consent, then voice | Consent, then voice |
| Gemini task click Edit then type Hyderabad | Same window, blank field only | Same app window, focused blank field only |
| Gemini task flash zoom in then zoom out | Direct Flash-Lite route | Choose Flash-Lite in Models instead |

The user must start each session. **Preview** can mark but cannot dispatch input. **Task** starts a bounded sequence with separate consent. Only speak when Listening appears. From RC46 choose Task or Guide on the floating bar before typing or tapping the mic. The choice lasts one request. Android screen controls appear after Gemini setup on Android 11+. In RC45 use the original next-mic controls or type the explicit command. For read-only voice guidance, type **Gemini preview** with no other words.

**Stop** cancels remaining work. Esc also stops a Windows session. Android has a Stop overlay, and a voice session has a notification. A completed click, text already pasted or a request already transmitted cannot be recalled. Check the actual app before retrying.

### Correct a request

With the local mic in the floating bar, say “Gemini, click Search” on Windows or “Gemini, tap Search” on Android. The review shows the recognized words before sharing. Decline if the text is wrong. During a Windows Task, type a replacement command when the text field is available. The previous turn stops as soon as you edit. A new screen request needs fresh consent. Already delivered input cannot be undone by Stop.

Android now obtains the current image after a Live connection is ready or after recording for Flash-Lite. Each fallback rechecks the target. The local text route has no image callback.

## Test Android fallback

Use a public fixture. With a key and consent, choose Flash-Lite and speak a request while the fixture changes. The still image is captured after speech. A retry or switch from Live also refreshes the image. A changed window, ambiguous label or differently named control must stop input. Use Stop while waiting and verify no late tap. Do not send private data or deliberately exhaust quota.

For an offline regression check, run `gradle -p android testDebugUnitTest --tests dev.glidecue.AccountProtocolTest` and `node --test tests/gemini-preview.test.js` from the repository root. These check the frame selection policy, revoked capture, wake-only input and the repeat limit with fake data. Use `git revert` on the corresponding change to undo it and rebuild. If the window cannot be verified, return to the public fixture and start a new session.

## Android installation

Use a test phone and verify the APK signature and checksum from the matching build. The development key is temporary. Android rejects updates signed by a different key. Removing an older app erases its data, so preserve anything important first. No Play Store is needed.

1. Allow the installer you trust to install this APK. Turn that permission off afterwards. Open the app first. Home works without Accessibility.
2. For the floating bar, choose **Set up Glide** and enable **SkyGlide voice controls** in Android Accessibility. That service can read controls, draw its overlay and send gestures. Review the system warning carefully. No separate unrestricted overlay grant is needed for that service.
3. On Android 13 or newer, a trusted sideload may require **App info → ⋮ → Allow restricted settings** and device authentication before Accessibility can be enabled. See [Android's guidance](https://support.google.com/android/answer/12623953). If unavailable or managed, keep using Home. Do not bypass device administration.
4. Use Android 11 or newer for Gemini screen tasks. Android 11–13 can share the entire default display, including system content and notifications. Clear other windows and notifications first. Android 14+ requests the chosen window only. Screen capture can fail on protected content. Never rely on automatic private-field detection.
5. Turn on **Microphone** when you want voice. If denied, use App info → Permissions → Microphone or keep typing. Granting the permission alone does not start a stream. Tap the glider again after the permission prompt.

## What actually runs

The Windows WebView2 panel calls the existing C++ host, which controls capture, UI Automation and input. The bundled Python worker talks to Google. Android uses Kotlin, Compose, a microphone foreground service and AccessibilityService. No SkyGlide server is involved.

- [Gemini 4 Live](https://ai.google.dev/gemini-api/docs/models/gemini-4-live) uses short, user-started turns. The voice path streams mono 16 kHz PCM and changed images for up to 45 seconds. The provider receives no open-ended background view. Speech output is native. For unreliable connections, the fallback can send the same voice as WAV with one JPEG in a single REST request. A partial audio stream may stop instead of being retried.
- Flash-Lite 3.5 precedes 3.1. Helium requires explicit selection. See [Windows configuration](../desktop_agent/gemini_config.py) and [Android configuration](../android/src/main/java/dev/glidecue/AccountProtocol.kt). The requested thinking level is minimal. Allow at least four seconds between requests. In RC47 a quota response stops the task without retry or fallback. A missing model or server error can still trigger fallback. The screen worker and Android client cap counted attempts at 100 per device per Pacific day. This is an extra local limit, not a billing guarantee. Confirm the project has billing disabled in AI Studio before saving or activating a key. Check a rejected key in AI Studio instead of retrying it.
- Tasks stop after three stalled observations or before a third identical proposal in the recent action window. A screen change alone does not prove success. Follow-ups use the original command, a fresh image and up to five recent results. Submitted input is not proof of its effect. Verify changes in the target app. A changed title, focus, package or window can end the session. Back and Home finish Android tasks. Use local commands for supported cross-app handoffs.
- The host prefers named controls. Missing or ambiguous targets may stop or need review. Sensitive actions require a separate check. Some operations, including protected credentials and payments, must be completed manually. Never accept a review that disagrees with your request. Screen text and model replies cannot approve an action.
- Existing [Wind](https://github.com/anshkumarjain2/skywindows-voice) credit and [license](../desktop_agent/LICENSE.wind) are retained. The design uses the idea of separate media and control paths with cancellation. Rust's Windows bindings are useful for an isolated native component, but adding another input dispatcher here would duplicate the existing C++ authorization state. No Rust toolchain or additional native ABI was introduced.

## Build and check

Use Python 3.12, Node 22 and the [Windows build steps](GEMINI-WINDOWS.md#build-and-test-in-powershell). Run the following from the repository root. Android requires JDK 21, Gradle 8.11.1 and Android SDK 35 with build tools 35.0.0. Connect only a disposable test device or emulator. The connected tests install test packages.

~~~sh
node --test tests/gemini-preview.test.js
python -m unittest discover -s tests -p 'test_gemini*.py' -v
gradle -p android testDebugUnitTest testReleaseUnitTest assembleRelease lintDebug lintRelease
gradle -p android connectedDebugAndroidTest
~~~

For an installable local development APK use the SDK debug signer on a test device. The hosted [build](../.github/workflows/build.yml) signs and checks a non-debuggable APK with a temporary development certificate. It also tests the Windows installer, including the frozen worker and uninstallable per-user install.

~~~sh
gradle -p android assembleDebug
adb install -r android/build/outputs/apk/debug/*-debug.apk
adb shell am start -W -n dev.glidecue/.Main
~~~

## Twenty trials per physical platform

Keep the exact installer or APK under its download name in a writable folder. Run these commands from the repository root with the packages in that directory. Keep packages and logs out of Git. With no case number the tool only reports progress. For each case read the instructions, use public fixtures, then press Enter at submission and at the visible effect. Record pass, fail or blocked. Run five cases a day or fewer if the project is near its limit. Check usage between tasks. An observation is a human measurement including reaction time. No credentials, screenshots or audio are logged.

~~~sh
python tools/gemini_trials.py windows SkyGlide-Setup-x64-development-signed.exe
python tools/gemini_trials.py windows SkyGlide-Setup-x64-development-signed.exe --case 1
python tools/gemini_trials.py android SkyGlide-rc.apk
python tools/gemini_trials.py android SkyGlide-rc.apk --case 1
~~~

Continue with cases 2 through 20. Use the same file and device for a platform. The report separates blocked tests from failures, counts distinct test days and shows median and p95 time for passes. A missing trial has no measured speed. Automated fixtures are not physical-device trials.

## Undo

Stop, choose **Forget key** on each device, and revoke the key in AI Studio if needed. Switch Android back to built-in commands and disable the Accessibility service and microphone permission. Deleting a local credential does not revoke a previous ChatGPT connection. Review that separately in your account. For a source comparison without overwriting local work, use a separate worktree at the pre-migration Android version with the Windows single-action fixes.

~~~sh
git worktree add --detach ../SkyGlide-single b32e29600675ad767e5f047e03db1ecab86030e3
~~~

### Draft public form fields on the development branch

Use a disposable form with two blank text fields. Check that their accessible labels match exactly. Use plain double quotes and type the request in the bar.

`Gemini task fill "Survey group" with "North Trail" then enter "East" into "Planning zone"`

The task checks each field locally and stops after verifying the last write. A duplicate, occupied or missing field stops the write. Previous writes remain. SkyGlide blocks taps and clicks between these writes. A site can still autosave or respond to a text change. Use only non-sensitive test data. An intermediate observation may share the first draft with Google.

### Short rate limits during a task

In the development branch, a short provider throttle can pause planning even on the first typed task request after capture. Wait for Resume and click it once within 30 seconds to authorize a new observation from the same window. The app does not replay the last input. A changed window or stale state stops the task. A daily limit, a long wait or another throttle stops it. No automatic quota fallback or audio replay. On Android a rejection before the first frame also stops the task.

### Speech without screen sharing

The optional speech-only route uses [Gemini Transcribe Live 1](https://aistudio.google.com/docs/live-api/live-transcribe) in verbatim mode with automatic language detection. Check [pricing](https://aistudio.google.com/docs/pricing) and [unpaid service terms](https://aistudio.google.com/docs/terms) before use. Use only a project with billing disabled. Audio is transmitted to Google. Google may use it for product improvement and human reviewers may see it. Keep all test content public. SkyGlide does not save this audio.

- Windows · The optional realtime microphone token must allow Transcribe Live 1 with text output and automatic languages. Old tokens locked to Gemini 4 Live do not match. The local default and screen-task model selection are unchanged. The unmetered-provider lock still takes precedence.
- Android · With Gemini configured, select Live transcription on Home and review the audio-only disclosure. Allow microphone access if requested and then tap again. Wait for the editable phrase. Check the words before submitting. Editing, Stop and leaving the foreground cancel the stream. One session counts toward daily and monthly requests. No cloud fallback is automatic.
- This path has no 12-second packet limit. Google documents a ten-minute session maximum. For a separate screen task SkyGlide ends the microphone turn on a pause, rejects idle input after 12 seconds, and caps the consented capture at 45 seconds. It never executes an incomplete turn.

### Windows speech with a saved Gemini key on the development branch

Open Settings → Set up Gemini. Use a project with billing disabled. Leave the language on Auto for mixed speech or choose English (India or US), Hindi or Telugu to hint a language. On Android, select the hint in the Live transcription consent dialog. After saving the Windows key, recheck the billing-off box and select **Prepare live speech for one session**. Tap the bar microphone within 45 seconds. Stop ends sharing. The control requests a one-use speech token, counted as a device attempt. The saved key stays in the native credential and worker path. Preparing speech sends no audio or screen image. The optional unmetered AI lock blocks this route. Google may use unpaid inputs for training and people may review them. Use only public data.

### Ordinary requests on the development branch

Local commands still work offline. With Gemini configured, a public request outside the local route can now open a sharing review directly from the bar. Try a disposable form with `fill "Survey group" with "North Trail" then fill "Planning zone" with "East"`. No provider prefix is needed. One approval covers the current task in the selected window, including later observations. A fresh task or another window needs its own review. Stop cancels remaining work. Use Guide for pointing only.

### Moving from a verified screen to a local action

On the development branch, try a public browser page with a uniquely labelled control. Use straight double quotes.

- Windows — `Browse until "Trail index" is visible then open Notepad then type North`
- Android — `Browse until "Trail index" is visible then open Google Keep and type North`

Check the proposed handoff before sharing. The screen planner receives the first part of the request. The remaining actions come from the original text only. SkyGlide checks the control twice, ends sharing and uses its local runner. Notepad must have a blank editor. Android needs a supported installed application, quick navigation and a blank note intent for note creation. Android can refuse a background launch. Some apps autosave.

A short wait or a missing control can lead to another observation. Missing targets cannot authorize input. A third consecutive miss ends the task. Android has a timeout for each provider request and each review. Progress does not expire just because three minutes have passed. Usage caps still apply.

### Plain-language field assignments

In a public practice form, try “Could you fill the Project field with North Trail then put East into the Zone field?” Review the sharing scope first. The original command supplies the exact labels and values. The planner cannot substitute other text or submit the form. Use quoted assignments for values with punctuation or ambiguous connecting words. A delay on a slow page counts toward the stall guard and preserves the pending instruction.

The branch-only live probes use generated practice content and the free project. Windows checks navigation, unquoted drafting, ordered assignments, an untrusted instruction in the page, asynchronous reveal and a changed field order. Each scenario runs three times. Android checks three navigation and drafting trials in a disposable activity. These are narrower than the independent cross-app task matrix.

The live speech check sends 30 synthetic utterances in memory through separate language-hinted Gemini sessions. It measures exact final command routing using the Windows listener. It cannot measure accent coverage or device microphone quality. The test never executes a voice command. Generated voice and test page data may be used by Google for product improvement and seen by human reviewers on the free tier.

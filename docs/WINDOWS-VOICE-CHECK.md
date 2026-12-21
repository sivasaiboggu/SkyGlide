> For the current release, use the [RC27 microphone and task checklist](../DEVICE-CHECKS.md). The earlier review workflow below is historical.

# Does voice control feel responsive?

Separate **recognition**, **showing a review**, and **carrying out an action**. A fast animation or fast transcript parser says nothing about the time a user waits for the microphone or a window to respond.

### A 30-second live demonstration

Use a disposable Notepad document. Start with the Basic provider, no other applications on screen, and the local microphone visibly on in previously enabled **Voice standby**.

1. Say “Hey SkyGlide, walk me through open Calculator then snap right.” Show the actual review. No application should open yet.
2. Read the displayed approval phrase once. Keep the shot running until Calculator actually opens and the second step's review appears.
3. Say “Change this step to snap left.” Show the changed direction and the **new** approval phrase. Say that phrase and show Calculator move.
4. Request the same plan again, but now say “Stop.” The pending review should disappear without another action. Say “Stop listening” and show the mic-off indicator. Stopping pending work does not reverse a completed action.

Record the real desktop with audible commands and a visible clock. Leave the pause after speech in the edit. If a phrase is misheard, report it rather than substituting clicks or calling the take voice-only. Don’t include private app content, notes, notifications or device identifiers. This is a demo sequence, not a claim of tested hardware support.

### Automated panel check

Requires Python, Playwright for Python and Chromium. Run from the repository root:

```sh
python tests/voice_responsiveness.py --runs 25
# If using an existing Chromium: CHROME=/path/to/chrome python tests/voice_responsiveness.py
```

The harness opens the assembled panel, opts its test fixture into local standby, and injects recognized speech; it does **not** activate a microphone or Windows APIs. The OS bridge is stubbed. Each trial checks that a provisional wake phrase cannot arm a plan, a final transcript opens the first review, Stop requests revocation, and replaying a stale approval sends no action. It reports one warmup, measured sample count, median, p95, and maximum:

| Metric | Start | End |
|---|---|---|
| Final → review DOM | Accepted wake-plus-command transcript delivered to panel | DOM observer sees the first step and open review |
| Stop final → revoke request | Accepted “Stop” transcript delivered to panel | The panel calls the stubbed native stop bridge |

Neither interval includes capture, speech detection/decoding, WebView2 bridge round trips, screen refresh, OS dispatch or native cancellation completion. The native host can revoke an interrupt before its WebView event arrives; the second measure is **not** that path. Keep no fixed millisecond pass threshold across computers. Compare matched conditions, and also check for wrong actions.

### What the microphone implementation actually does

- Embedded Whisper captures mono, 16 kHz audio in 10 ms frames. One provisional decoder pass may start after 70 voiced frames (~700 ms accumulated voiced material), not every 700 ms. The final pass normally follows 36 frames of trailing quiet (~360 ms), with minimum speech and length guards. Inference, scheduling and noise can add delay. Newer work invalidates older decoder work; partial words are not a live token stream.
- In standby a confident final wake opens a 15-second follow-up window. A lower-confidence final from bundled Whisper can open a five-second window only when its entire transcript is the exact default **Hey SkyGlide** phrase with no command attached. There is no shorter-window shortcut for aliases, custom phrases, partials or a different speech provider. It opens no plan and sends no command. A target change, Stop, mute or lock clears it. These windows are not response-time guarantees. Provisional speech cannot grant approval, and the native host may treat interrupt hypotheses as cancellation before notifying the panel.
- Windows Speech uses the installed Windows engine’s hypotheses and final results. The optional local whisper-server route sends a completed clip after its separate 27-frame trailing-quiet rule. Report each backend separately; do not extrapolate any one to the others.
- For built-in Whisper and the manual Whisper server route, the microphone is ready only after Windows delivers a PCM packet. If communications processing cannot start, SkyGlide can retry ordinary shared capture on the same device. If processing starts but supplies no PCM for 2.5 seconds, SkyGlide can make the same retry without extending the four-second startup watchdog. An established device that stops delivering packets is reported after 2.5 seconds and is not automatically reopened. Quiet audio is still a valid packet. A device selected in Tools is never replaced automatically.
- Inspect [capture](../windows/speech.h), [embedded decoding](../windows/local_voice.h), [native interrupt handling](../windows/host.cpp) and [panel/standby gates](../ui/app.js) when changing timing rules.

### Quick microphone check after installing

Use the full Windows installer, not the portable ZIP, to check the bundled Whisper and planner. On the last setup screen, leave **Open SkyGlide** checked and click **Finish**. This opens the app once. **Open SkyGlide when I sign in to Windows** is a separate, optional setup task. On a fresh install the microphone starts off. In **Tools → Offline speech**, select your microphone, run **Test microphone**, then enable **Voice standby** and choose **Save and listen**.

If the check fails, read its final message before changing settings. “Recognition did not start” means the recognizer never reported ready, not that your microphone is muted. “No signal” after readiness means the test saw neither a level rise nor speech. If the level moved but speech wasn’t detected, check the selected input and Windows input volume. If speech was detected without a recognized phrase, or none of the three phrases matched, compare Base with Windows speech. The Windows speech test uses the Windows default speech input. No recording is needed.

1. With a harmless browser page in front and Calculator closed, say “Hey SkyGlide,” wait for **Listening**, then say “Walk me through open Calculator then snap right.” Check that both steps appear and nothing opens yet. Use the whole phrase: “Open Calculator” by itself can act immediately in hands-free mode.
2. Say “Stop.” The pending plan must disappear and Calculator must stay closed. Then say “Stop listening” and check that the mic turns off.
3. Turn standby back on and repeat with one combined sentence: “Hey SkyGlide, walk me through open Calculator then snap right.” Read the review before approving the first step. Check that Calculator opens and then the second step waits for its own approval.
4. Repeat once with background speech or moderate noise. Count a missed wake, unwanted wake, wrong transcript, or incorrect action as a separate failure. If a headset works but the laptop mic does not, report both results instead of averaging them.

A quick check needs no recording or logs. Feedback can be as simple as the command you said, what appeared, and whether the mic was a laptop mic or headset. Never send a clip containing unrelated conversations or private screen content.

### Physical Windows check before making a latency claim

Use local processing and record only the consenting tester, using a blank Windows test desktop. Note exact build, Windows version, speech backend/model, mic type, capture frame rate, and cold versus warm state. Measure a laptop mic and a headset separately if both are claimed to work.

1. Use a single synchronized audio/video recording with a known time base, ideally 60 fps or better and no pause trimming. From 20 repeated cold or warm trials per condition retain speech end → first visible review, speech end → visible move **after approval**, and Stop speech end → visible cancellation. Keep cold and warm results separate. For cancellation tests, attempt the old approval and verify there is **no** late action.
2. Record misses, wrong transcripts, wrong-target actions, and delayed or canceled commands separately. Publish success/attempt count alongside median, nearest-rank p95 and maximum **of successful trials**; a failed trial is not zero latency. Include video measurement uncertainty (at least a frame for visible transitions) and note how you chose speech-end times. Do not infer acoustic latency from the internal level meter.
3. In Tools, use the microphone diagnostic’s *sound end to final* and *first partial* values to investigate sluggish behavior; they measure application events, not actual sound hitting a physical microphone. Bench the first visible review independently.
4. Repeat with another window taking focus between review and approval, Notepad switching tabs where supported, speech at low volume, and the mic unplugged. State clearly which Windows builds/devices were not tested. Never claim instant stop or arbitrary app control from a green browser fixture.
5. In standby with built-in Whisper, compare **Hey SkyGlide** followed by a pause and a separate **Scroll down** with the continuous **Hey SkyGlide, scroll down** request. Record wake misses and unintended wakes during quiet and ordinary nearby conversation. Try the two-part request again after a window switch, Stop, mute, or Windows lock. For Windows Speech and a custom wake phrase, verify that their usual confident wake still works. A browser transcript fixture does not verify detection or false-wake rates on the microphone.

### Example instrumented run (not a product benchmark)

With the panel at `cf1f5a6`, Linux x86-64 and headless Chromium 133.0.6943.0 with reduced motion, 25 warm synthetic trials passed after one discarded warmup. Recognized-command event to review DOM: **median 5.6 ms, p95 34.6 ms, maximum 112.5 ms**. Recognized Stop event to panel revocation request: **median 0.1 ms, p95 0.3 ms, maximum 9.6 ms**. No desktop action was dispatched by the stub across those trials. These values describe only this computer and fixture; the upper tail varied under load. **End-to-end microphone to visible response and physical cancellation latency: not measured.**

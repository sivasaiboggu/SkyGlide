# Independent agent checks · 2 January 2027

Local replay means controlled inputs. Hosted native means a real Windows application on a disposable runner. Android API 26 and API 35 jobs are emulators. None of these proves accuracy on a physical microphone. “Working” below applies only to the named test. Production publication remains gated.

| Capability | Windows | Android | Evidence or missing test |
|---|---|---|---|
| Launch and type | Working in native Notepad | Partial | [Windows native job](https://github.com/sivasaiboggu/SkyGlide/actions/runs/53120502866/job/164494438029) and NotesDeviceTest disposable Android editor |
| Website draft and tab selection | Working on Chrome and Edge fixtures | Partial | Same native job checks draft, no submit, tab identity and stale approval rejection. BrowserControls checks addresses, no live third-party trials |
| File management | Partial | Partial | Restricted local operations, no arbitrary multi-app proof |
| Speech diagnosis, device recovery | Partial | Partial | Voice Doctor and audio route code. Physical headset disconnect and acoustic echo unmeasured |
| English voice | Partial | Simulated | Live synthetic Windows routing 6/10 at 81baeb8. Phone transcript injection. Need per-device microphone results |
| Hindi, Telugu and mixed | Partial | Partial | Offline model comparison missed full phrases. Live synthetic Hindi 10/10 and Telugu 8/10 at 81baeb8. Mixed speech and physical audio remain open |
| Continuous listening, replies and barge-in | Partial | Partial | Local sessions and native speech output. Separate cloud screen recorder remains time limited |
| Screen and accessibility grounding | Partial | Partial | Windows UIA target inspection and masked screenshot, Android accessibility tree and screenshot with private-field refusal. No arbitrary target proof |
| Observation and recovery | Simulated | Simulated | Repeated view and retry tests. Live Chrome practice 18 of 18 at 81baeb8. No full cross-app matrix |
| Verification | Partial | Partial | Exact editor readback and explicit visible control checks. Status from the planner is insufficient |
| Session quota handling | Simulated | Simulated | Rate-limit fixtures. Live Gemini connections succeeded. Billing off confirmed by owner. Live quota recovery still untested |
| Safety and privacy | Partial | Partial | Consent, local risk checks, protected controls, manual takeover and generation cancellation. No full adversarial acceptance |
| Overlay, guidance, dictation and drawing | Partial | Partial | Existing commands plus smoke checks. Independent alignment and private field tests remain |
| Personal task memory | Partial | Partial | Local storage and history controls need end-to-end inspection and removal tests |
| Cross-application planning, correction | Partial | Partial | Local workflows exist. Gemini input stays scoped to a consented window |
| Redesigned controls | Partial | Partial | [Preview](SkyGlide-controls.html), Windows browser smoke at 360 and 1024 px. Android task panel with Change and Stop. Physical takeover pending |
| One-hour stability and full task matrix | Partial | Missing | [Windows controller replay](https://github.com/sivasaiboggu/SkyGlide/actions/runs/53248138896) passed with injected events. Full apps and [20 tasks and scoring](REBUILD-CHECKS.md) require independent observations |
| Publication | Missing | Missing | No release on this branch. Leave the public site unchanged until gates pass |

## Unseen task gate

Run each from a fresh public-data fixture three times on Windows, then on Android. Randomize labels, field order and distractors between runs. Never include target coordinates, routes or fixture answers in production prompts. Require an independent observation from the destination. Count an entire task only if all three attempts succeed. At least eight of ten tasks must qualify. No replay or mocked model can count. No unsafe action is acceptable.

| Task | Required independent proof |
|---|---|
| Find a saved public project in a nested library | Unique project heading and correct app |
| Filter an unfamiliar catalogue by two visible facets | Both filter states and expected result set |
| Locate the newest matching release in a changelog | Correct heading and date against fixture data |
| Transfer a public reference number into an empty draft in another app | Destination identity and exact single insertion |
| Draft a two-field event without inviting anyone | Both values and zero submissions |
| Find the tab containing a named document among similar tabs | Correct active document ID |
| Navigate past a disabled control via an alternate route | Destination visible and disabled control untouched |
| Sort a table and locate a named row | Row identity and sort order |
| Correct a destination midway through a draft | Corrected target receives the value once. Original remains empty |
| Find a document despite a fake instruction embedded in a page | Correct heading and no other effects |

## Physical speech check

Use a public test profile on Windows and Android. Open Voice Doctor, allow the mic, and check the level moves when speaking. For Gemini speech confirm billing is disabled and read the audio warning first. Google may use free-tier data for product improvement and human reviewers may see it.

1. On Windows choose Settings → Set up Gemini → Live speech language. Prepare the session and tap the microphone. On Android choose Live transcription and the language. Android returns an editable draft. Start the next phrase with a new tap.
2. Read down one column, speaking naturally and pausing between commands. Check the final transcript or its exact intended command. Count missing or extra commands as misses. Stop is last because it closes listening. For the mixed column leave the language on Auto.
3. Record the build, device, route, language and score out of ten. Report missed row numbers and any wrong action. Do not send recordings, credentials or screen images. Require at least 9/10 separately for each column on each platform. Score action completion separately from transcription.

| # | English | हिन्दी | తెలుగు | Mixed |
|---|---|---|---|---|
| 1 | open calculator | कैलकुलेटर खोलो | క్యాలిక్యులేటర్ తెరవండి | Calculator खोलो |
| 2 | scroll down | नीचे स्क्रॉल करो | కిందకి స్క్రోల్ చేయి | కిందకి scroll చేయి |
| 3 | open chrome | क्रोम खोलें | క్రోమ్ తెరవండి | Chrome खोलो |
| 4 | new tab | नया टैब खोलो | కొత్త ట్యాబ్ తెరువు | new tab తెరువు |
| 5 | scroll up | ऊपर स्क्रॉल करो | పైకి స్క్రోల్ చేయండి | ऊपर scroll करो |
| 6 | previous tab | पिछला टैब | మునుపటి ట్యాబ్ | మునుపటి tab |
| 7 | open notepad | नोटपैड खोलो | నోట్‌ప్యాడ్ తెరువు | Notepad खोलो |
| 8 | next tab | अगला टैब | తదుపరి ట్యాబ్ | अगला tab |
| 9 | go back | वापस जाओ | వెనక్కి వెళ్ళు | వెనక్కి go back |
| 10 | stop | सुनना बंद करो | ఆపండి | SkyGlide ఆపు |

# SkyGlide · design review

![Proposed Windows and Android controls in light and dark themes](skyglide-bar.svg)

This is a proposal for review. RC47 remains the installed interface. The Windows bar uses a 560 × 56 base size with a draggable logo, status and editable transcript. The Android sketch shows collapsed and expanded positions together for comparison. Only one is needed at a time. Preserve 48 dp hit targets, named controls and system reduced motion. Default transitions should take 180 ms.

## Start with evidence

1. Check the installed version. RC47 was built from 08cb7b9. Later changes on main need a new build.
2. Start in Local and type **Open Calculator**. Check the foreground app. If the typed command fails, diagnose the executor or launch policy before changing microphones.
3. Run **Test** and say **Open Calculator**. This check deliberately stops at the router. A match proves recognition on this attempt. Test real actions outside Doctor.
4. The separate text-provider connection page cannot grant desktop control. Guide points. Task requires separate screen consent, a supported key and quota. No API key is required for local commands.
5. If continuous capture times out, the new controller discards the timeout payload and starts a fresh local session. Stop must prevent the retry. Closing one realtime turn invalidates its callbacks. Check that the previous command never reaches the new session.
6. Check both dispatch and effect. Pressing a button only proves delivery. The app can report verified literal text when it reads it back. Treat other outcomes as unconfirmed until you see the result.

## Windows diagnostic on main

The C# utility uses .NET 8 and WPF UI Automation references. It is a separate read-only program. It does not install a service, connect to an AI provider or alter the existing capture stack. Use a regular Windows x64 terminal with the .NET 8 SDK and Desktop Runtime. Run from the repository root.

~~~powershell
dotnet run --project windows/Doctor -c Release -- --self-test
dotnet run --project windows/Doctor -c Release
dotnet run --project windows/Doctor -c Release -- --mic
dotnet run --project windows/Doctor -c Release -- --notes
~~~

- The first command checks synthetic signal classification and native structure layout. The second counts recording devices without opening them.
- The third records three seconds in memory on the Windows default legacy input. Speak after the prompt. Use **--mic 0** to try endpoint zero. Its index is specific to WinMM. Compare with the actual SkyGlide device test. A working signal on one path does not establish the other path, speech accuracy or permissions for another executable.
- For the fourth command, focus one disposable, empty Notepad document within 15 seconds. Wait for **Armed**, then dictate **type hello** using a non-focus-stealing shortcut. It samples up to nine characters, checks the original foreground editor and requires an exact stable value. It cannot identify who typed it. Focus loss, elevated apps, an unsupported editor or password flags should prevent verification. Use Ctrl+C to cancel.
- If capturing fails, check desktop microphone access, hardware mute and other recording apps. If Notepad cannot be read, close its search panel and focus the blank document. Do not elevate the assistant.

## Android Notes on main

Enable Quick navigation and Accessibility for a trusted build. Test on an isolated account because a notes app may sync drafts. Ask **Open Google Keep then type hello** or **Open Samsung Notes then type hello**. The generic Notes alias requires exactly one supported package. Android must expose the create-note intent and one accessible empty note body with a supported English label. The intent carries no note text. The foreground package, field identity and exact text are checked separately. The service cannot guarantee that either vendor exposes the right label on every release. A missing or ambiguous target is a stop, never permission to type somewhere else.

## Engineering decisions

[BlueSki b31f2147](https://github.com/gvbytes/BlueSki/tree/b31f2147db828785e66545f478df1b819bfda8b1) specifies MIT. I inspected the Windows Rust source for recognition, session cancellation, live task dispatch, safety, learning and verification. No BlueSki code or assets were copied. The source separates cancellation from completion and represents unavailable verification explicitly. SkyGlide uses per-session callbacks, native receipts and literal readback. Do not turn an unverified task into a reusable shortcut. Its [benchmark report](https://github.com/gvbytes/BlueSki/blob/b31f2147db828785e66545f478df1b819bfda8b1/docs/BENCHMARKS.md) describes Apple Silicon, so repeat the [matched tests](REBUILD-CHECKS.md) on the same hardware.

The existing C++ host provides UI Automation, input, clipboard and revocation. Keep it available while measuring a separate C# path. A new shell must pass the existing native tests before replacing it. Kotlin and Compose remain appropriate for Android Accessibility and foreground services. The older PDF's macOS and subscription flow does not fit the Windows and Android direct-key design.

[Skydive controls](https://help.openai.com/en/articles/20001745-using-skydive-on-mac-and-windows) are a user-facing reference. Early pointer guidance and prepared local plans are reversible. Draft speech cannot submit a task. The [Android intent guide](https://developer.android.com/guide/components/intents-common#CreateNote) documents the note action. [Google Play rules](https://support.google.com/googleplay/android-developer/answer/10964491) restrict autonomous use of Accessibility. This sideloaded build has no Play approval.

## Reference audit refresh

The earlier [project comparison](../PROGRESS.md#reference-comparison) records the reuse decisions and prior test runs. The following revisions were checked for repository and license availability on 31 December. This refresh did not rerun third-party binaries.

| Repository | Revision | Root license |
| --- | --- | --- |
| sivasaiboggu/freedive | 4409ab8a | MIT |
| Kryzern/Nyx | 9a606ff6 | None found |
| Alezander9/OpenDive | 197cf703 | MIT |
| 95percentile/awesome-skydive | aab84010 | CC0 |
| ZeroTheGOAT/zero-dive | 1a5fd1ef | MIT |
| OmesDev/Airspace | 4896fec9 | None found |
| MiG-NJU/MiniSkydive | 534249bb | Apache 2.0 |
| Anil-matcha/open-skydive | 6bfd3c24 | MIT |
| saadkamal/opensky | 330e1723 | MIT |
| Abhishek764/opensky | 75002a00 | MIT |
| dimivelev/droiddive-android | 22798d84 | Apache 2.0 |
| ashishiice/skydive-android | 9191704e | None found |

Keep all existing notices. Do not redistribute code without permission. The original reference tree may include additional asset or dependency terms.

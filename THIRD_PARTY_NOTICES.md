# Third-party notices

The current packages retain their existing [Windows notices](NOTICE.txt), [Android notices](android/src/main/assets/licenses/) and [website font license](website/FONT-LICENSE.txt). This index records the desktop research separately from shipped code. Follow the original notice files when redistributing an existing build.

## Desktop source review · 26 December 2026

| Repository | Revision | License file and scope |
| --- | --- | --- |
| [ZeroTheGOAT/zero-dive](https://github.com/ZeroTheGOAT/zero-dive/tree/fd49900bae29a22d4605daefb2f3320e42738804) | `fd49900bae` | MIT · Python base |
| [Alezander9/OpenDive](https://github.com/Alezander9/OpenDive/tree/225d0c7ef5452cb9b5b2d725bc2173d53de81e75) | `225d0c7ef5` | MIT · Go behavior to port |
| [MiG-NJU/MiniSkydive](https://github.com/MiG-NJU/MiniSkydive/tree/3979e60fe35ad90b97a7f3c2ac1d9ec3cab85453) | `3979e60fe3` | Apache-2.0 · review NOTICE and asset terms on reuse |
| [Kryzern/Nyx](https://github.com/Kryzern/Nyx/tree/9a606ff6503cbee9a92bb75c4e05e038c2cca3b8) | `9a606ff650` | No license file found · ideas only |
| [OmesDev/Airspace](https://github.com/OmesDev/Airspace/tree/4896fec97eaeae48940da8c754e89930ba2d8540) | `4896fec97e` | No license file found · ideas only |
| [sivasaiboggu/freedive](https://github.com/sivasaiboggu/freedive/tree/4409ab8a7160da0b576094ce76bdf0986a90701e) | `4409ab8a71` | MIT · Android ideas only |
| [95percentile/awesome-skydive](https://github.com/95percentile/awesome-skydive/tree/2d918894b54bd6d89a06a21f6c0ce17d6b157bce) | `2d918894b5` | CC0-1.0 · comparison index |

The baseline tests use a separate checkout of ZeroDive, copyright © 2026 ZeroTheGOAT. Its [MIT license](https://github.com/ZeroTheGOAT/zero-dive/blob/fd49900bae29a22d4605daefb2f3320e42738804/LICENSE) and [speech model notices](https://github.com/ZeroTheGOAT/zero-dive/blob/fd49900bae29a22d4605daefb2f3320e42738804/THIRD_PARTY_NOTICES.md) remain with that checkout. The tests do not install ZeroDive in SkyGlide.

OpenDive is copyright © 2026 Alexander Yue under [MIT](https://github.com/Alezander9/OpenDive/blob/225d0c7ef5452cb9b5b2d725bc2173d53de81e75/LICENSE). MiniSkydive uses [Apache-2.0](https://github.com/MiG-NJU/MiniSkydive/blob/3979e60fe35ad90b97a7f3c2ac1d9ec3cab85453/LICENSE). The Freedive fork retains [Larry Wang’s MIT license](https://github.com/sivasaiboggu/freedive/blob/4409ab8a7160da0b576094ce76bdf0986a90701e/LICENSE). The [project index](https://github.com/95percentile/awesome-skydive/blob/2d918894b54bd6d89a06a21f6c0ce17d6b157bce/LICENSE) is CC0. DeskDive, Freefall and LocalDive were identified through the index. See [research](RESEARCH.md) for earlier comparisons.

The Windows installer packages SkyNotes with [CPython](https://docs.python.org/3/license.html) and the [PyInstaller bootloader](https://pyinstaller.org/en/stable/license.html). The bounded frame reader and action record in [notes.py](desktop_agent/notes.py) adapt ZeroDive’s models.py and script.py. The installer includes Python-LICENSE.txt and [ZeroDive-LICENSE.txt](desktop_agent/LICENSE.zerodive). No reuse permission is assumed for Airspace or Nyx. Preserve license texts, copyright and attribution when bringing in code. For Apache-2.0 adaptations mark modifications and preserve applicable NOTICE material. Review each weight, font, icon, data set and binary separately.

## Desktop interaction review · 27 December 2026

[AliSharjeell/BUADive](https://github.com/AliSharjeell/BUADive/tree/5749133826df4ae161b7244ec88c48950571e12a) was reviewed for steering, annotations, cursor motion and bar layout. No repository-wide source licence was identified at that revision. Ideas only. No code, artwork, fonts or binaries were incorporated. [Public product demo and control references](SKYDIVE-COMPARISON.md) informed an independent implementation using SkyGlide branding.

Android uses [OkHttp](https://github.com/square/okhttp) and [Okio](https://github.com/square/okio) for direct HTTPS and WebSocket requests. The [Apache 2.0 license](android/src/main/assets/licenses/okhttp.txt) ships in the APK. The Windows Gemini design references [Wind](https://github.com/anshkumarjain2/skywindows-voice), whose [MIT notice](desktop_agent/LICENSE.wind) ships with the Python worker.

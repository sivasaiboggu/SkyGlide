# SkyGlide website

The original animated homepage and walkthrough share `index.html`. Keep `_redirects` in the Pages bundle for old /tour bookmarks. Update the homepage and root README together. The Windows application uses the separate `ui/` directory.

## Cloudflare Pages

The [website workflow](../.github/workflows/website.yml) checks site changes on pull requests and pushes to main. The production target is the existing **skyglide** Pages project. It serves the static `website/` folder at [skyglide.pages.dev](https://skyglide.pages.dev/).

For direct upload, set the repository Actions secrets `CLOUDFLARE_ACCOUNT_ID` and `CLOUDFLARE_API_TOKEN` for the owning account. Follow [Cloudflare’s Pages token guide](https://developers.cloudflare.com/pages/how-to/use-direct-upload-with-continuous-integration/) and scope Pages Edit to that account. Run **Website checks and Cloudflare Pages** on main. Without these secrets the workflow checks the site and records a skipped deployment. Confirm the publish step ran before announcing a release. A separate Pages Git integration can also serve this folder. Use one deployment mechanism.

For production pushes the workflow also checks the public EXE and APK against the release checksums before saving the bundle. After verification, the workflow saves a SkyGlide-Pages ZIP for seven days. To deploy manually, upload the ZIP to the existing skyglide production project. Check the live download targets against the release tag.

The browser demo runs locally. The Pages `_headers` file disables camera, microphone, location and display capture on the site. Keep it at the root of any direct upload alongside `index.html`. The native apps request permissions separately.

The Android demo includes eight examples. The optional voice button appears only if the browser reports an installed English voice. It reads fixed examples and never opens a microphone. The practice page can check one or two fields without submitting a form.

## Publishing an approved preview

When a manual **Build and check** release creates a new preview, the deployment job calls this same website workflow. The job renders the new tag and build link in its temporary workspace, runs the browser tests and verifies the public bytes. It also rejects a stale preview version. The deployment job checks main again before calling Cloudflare. Without the two secrets, download the tested Pages bundle and upload it in the dashboard.

To keep source links synchronized, run `python tools/refresh_downloads.py v0.12.0-rc.44 52304405574` with the actual tag and build run number. Review the resulting changes, refresh the release notes and commit the README, homepage and generated _redirects together. An automatic deployment never writes to the main branch. The matching tag check is scoped to the current 0.12.0 preview series.

## Updating downloads

When publishing a new preview, update every download link for that platform in `index.html`, along with the checksum, release notes, requirements and signing details. Keep the release tag and file names in sync with the repository README. The site tests compare the homepage and README download links. After publishing the release, run `python tools/verify_downloads.py` to stream both installers and verify their file headers and their SHA-256 hashes against the published checksum list. Repeat with `--live` after deployment to check production links too. Check publisher identity separately.

## Check the tour and gallery

From the repository root, install Playwright for Python and Google Chrome with H.264 support, then run `python tests/site_tour.py`. Set `CHROME` to an existing Chrome executable to reuse it. The test checks the demos, keyboard navigation, motion settings, both galleries and eight video chapters at seven viewport widths. The full tour has open captions, a transcript and no autoplay.

See [the film guide](../tools/FILM.md) to edit the narration or render the two video layouts. Keep the vertical export outside the site output so regular visitors only load the widescreen player.

The website workflow captures the Windows gallery from the current packaged panel with simulated inputs. Run `python tests/practice_page.py` to check the packaged Windows panel against the local practice page with a simulated native bridge. The interactive Guide me and Assist me example uses a sample Notes window. It requires no device permissions or account. The setup test simulates a clean launch, an interactive reinstall and a returning user independently. The Android tour includes seven screens from the API 35 gallery, including the model picker and bar options. Keep direct downloads on the last published preview until the next release has both packages and checksums. The release job accepts a manual **Build and check** run on main. Ordinary pushes do not publish installers.

## Listening bar preview

The sample in `#voice-bar` is an opt-in animation. With page motion off, Play shows the sequence in one line. The demo uses fixed text, requests no microphone permission and stops when hidden. The Windows gallery is captured from the current panel during website verification.

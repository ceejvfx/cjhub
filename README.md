# CJ Hub

The front door for all of Carl's apps. One small app that lists
everything he has made — starting with **Hatch by CJVFX** and
**Pack by CJVFX** — and gives each app a friendly page of its own:
what it is, **what it is for / why you need it**, a **step-by-step
tutorial**, and an **Install / Update / Open** button.

- Package: `com.cjd.ziijhayhub`
- Version: 0.21
## What's new in 0.21

In-app **Report a problem** (Settings → About): write what happened, optionally attach a screenshot, and your own email app opens addressed to the developer with the app/version/device/Android details filled in — you review everything and only you press Send. No account, no server. Offline is fine: drafts auto-save and a queued copy stays on your phone until you clear it; Share works as a fallback.

Also on every app page, and **Send feedback** uses the same form.

## What's new in 0.20

Help and what's-new dialogs scroll inside the dialog (capped
at 60% of the screen) with the button always visible, so long
text can no longer push it off-screen. Back or a tap outside
closes every dialog.

## What's new in 0.19

Back stays inside the Hub: from an app page or Settings, Back
returns to the Apps tab; dialogs and the full-screen screenshot
viewer close first; only on the Apps tab does Back leave, after
a second press ("Press back again to exit"). Predictive back
on Android 13+.

## What's new in 0.18

Less scrolling, help in one place:

- Compact header and app rows, so the Apps tab fits far more
  on one screen; the main action is one button, no card.
- **Help button** (Apps, each app page, Settings): all
  instructions — including each app's how-to steps — live
  inside Help, not spread across the main screens. The
  first-run guide still shows once.
- App pages: Install / Update / Open is pinned above the tab
  bar (sticky) and About / Watch & screenshots / Why /
  What's new / Details are expandable, closed by default.
- Settings: Updates on top; Look & feel, Advanced and
  About & feedback are expandable sections.

## What's new in 0.17

User-friendly restructure:

- **Start here card** on the Apps tab: the one main action in
  one tap — Update all when updates are ready (Stop while the
  queue runs), Install for the first app when nothing is
  installed yet, otherwise Check for updates.
- **First-run guide** ("How CJ Hub works"), shown once,
  dismissible, and re-openable from Settings → Help.
- **Help first in Settings**, then Updates, look and feel, and
  the rest; Help covers installing, updating, the offline
  note and troubleshooting in plain language.
- **Empty state**: an empty app list explains why and offers
  Check for updates right there.
- **Consistent labels**: Install / Update / Open / Update all /
  Check for updates name the same action everywhere (the old
  Refresh and Download-and-install wordings are gone).

## What's new in 0.16

Feature wave:

- **Appearance**: System / Light / Dark (dark mode), six preset
  **accent colors** (Blue, Violet, Teal, Pink, Orange, Green)
  that recolor buttons, links, highlights and the header in
  both themes, and a **Haptics** toggle for tap feedback.
- **What's-new dialog** the first time a newer Hub opens.
- **Crash report**: an uncaught crash is stored on the phone
  only; Settings can copy, share or clear it. Nothing is ever
  sent automatically.
- **Update all**: queues every outdated app (the Hub itself
  last) and downloads/installs them in turn. Android still
  asks you to confirm each install, one at a time, unless
  Install without prompts is set up; the queue resumes when
  you come back from each installer screen, and can be stopped
  from the Apps tab banner.
- **Sizes & storage** on each app page: download (APK) size,
  installed size, app data and cache when Android allows
  reading them (otherwise it says so), any downloaded APK left
  on the phone, and cache clearing — directly for the Hub,
  via App info for other apps (Android allows nothing else).
- **Smooth animations**: page cards now rise in with a soft
  stagger on top of the existing press/page motion; all of it
  steps aside when the system animator scale is off.
- **Quick Settings tile** ("CJ Hub updates"): tap to open the
  Hub and check for updates immediately. No home-screen widget.
- **Offline-first**: the catalogue (bundled, then cached),
  bundled icons and every page work with no connection; the
  Apps tab says so plainly ("Works offline \u2014 online just
  makes it better", and "Online: fresher updates" when online).
  Online only refreshes the list, icons, screenshots, ad
  videos and downloads; failures degrade quietly to the
  cached/bundled copy, never block or nag.
- **Beta channel** toggle: when a catalogue entry carries a
  `beta` object (`versionName`, `versionCode`, `apkSizeBytes`,
  `downloadUrl`, `downloadUrlFallback`, `whatsNew`, `sha256`),
  beta builds are offered (marked "(beta)", fingerprint-checked
  like stable); apps with no beta fall back to stable.

## What's new in 0.15

Audit-and-fix pass (0.12-0.14 were the CJVFX rebrand, the
mini-mascot icons and the stale-icon fix):

- **Icons come from the catalogue now.** Each entry's `icon`
  link is loaded over the bundled copy (which still shows
  instantly and offline), keyed by link — a newly published
  icon under a new link (the `-v2` links) appears with no Hub
  update and no stale cache. Gx Galaxy's bundled fallback is
  her real icon artwork, not the old vector recreation.
- **Back button behaves**: from an app page or Settings it
  returns to the app list instead of leaving the Hub, and a
  rotation reopens the page you were on.
- **Fault-isolated checks**: catalogue fetch, update check,
  picture loading and downloads catch `Throwable`, so a broken
  or hostile list, a huge picture or an out-of-memory can no
  longer crash the Hub or leave it stuck "checking". The JSON
  reader rejects absurd nesting instead of overflowing, the
  catalogue download is size-capped and cached atomically, and
  GitHub raw links are cache-busted so a just-published list
  is not hidden by the CDN.
- **Download integrity**: a stream that ends early is now
  rejected by byte count, and the SHA-256 check runs per link
  — a bad primary copy falls through to the fallback link
  instead of giving up. Cancel gives feedback; progress only
  repaints when the percentage moves.
- **Screenshots keep their order** (slots are laid out in
  catalogue order and filled as pictures arrive), pictures are
  decoded downsampled with a byte-capped cache, and duplicate
  picture requests share one download.
- **The silent-install helper serves only ping + install.**
  The unused root/shell file commands it was adapted from are
  gone, and the staged APK gets an unpredictable name.
- Copy refreshed (Settings link card, Apps tip, About now
  credits Gx Galaxy by ZGDNEXT, ad poster no longer hardcodes
  a duration) and the desktop proof updated to the seven-app
  family — it passes again.

## What's new in 0.11

- **Wake by CJVFX joins the family.** The seventh app in the
  catalogue — wake up at your stop — shows its own built-in
  C2 artwork (`ic_app_wake`, picked by `iconFor()` like her
  sisters) instead of the generic default tile.
- **Bundled offline catalogue refreshed** to all seven apps at
  their current published versions (Hatch 0.5, Pack 0.5,
  Hub 0.11, K-Task by CJVFX 0.6, Gx Galaxy 0.12, Dupe 0.9,
  Wake 0.7), so a first run with no connection still lists
  the whole family. The Hub's own bundled entry leaves its
  fingerprint empty, as before — the live catalogue carries
  the real one.

## What's new in 0.10

- **Dupe by CJVFX gets her real icon.** The sixth app in the
  catalogue now shows its own built-in C2 artwork
  (`ic_app_dupe`, picked by `iconFor()` like her sisters)
  instead of the generic default tile.
- **Bundled offline catalogue refreshed** to all six apps at
  their current published versions (Hatch 0.5, Pack 0.5,
  Hub 0.10, K-Task by CJVFX 0.6, Gx Galaxy 0.12, Dupe 0.9), so a
  first run with no connection still lists the whole family.
  The Hub's own bundled entry leaves its fingerprint empty,
  as before — the live catalogue carries the real one.

## What's new in 0.9

- **The family mini mascot becomes the Hub's host.** Bo the box
  is retired as the family's face. She greets from a rich
  gradient header on the Apps page — bobbing, swaying (her
  raised hand leads, so it reads as a wave), with a drawn
  sparkle pulsing beside her hand and happy little leg kicks —
  and signs off at the foot of every app's page. She holds
  still while the page scrolls or she is off-screen.
- **A prettier Hub:** the gradient greeting header, gradient
  primary buttons, and directional page motion — app pages now
  slide in from the right, tab pages cross-fade.
- **Icons for all five apps** are bundled (`iconFor()`): Hatch,
  Pack, K-Task by CJVFX, Gx Galaxy — and the Hub itself, which lists
  itself like any other app.
- **Ad-video player fixed.** Carl reported pause and seek
  sticking or lagging, worst when the page was scrolled during
  playback. Diagnosis: the player was the framework
  `MediaController` — a separate floating window *anchored* to
  the VideoView — inside scrolling page content, and the video
  card itself was resized by a layout listener after first
  layout. Every scroll re-measured the card and dragged the
  anchored controller window with it, so taps queued behind
  layout passes and the controller kept re-positioning instead
  of answering. Fix: the card now has its final size from the
  first layout; the `MediaController` is gone, replaced by the
  player's **own transport bar laid into the card** (play/pause,
  seek bar, ±10 s, time label) — ordinary views that scroll
  with the card as one unit, so pause and seek apply the moment
  they are tapped; the seek thumb takes the touch stream for
  itself while dragging; and the viewer's place is remembered
  across page rebuilds, so leaving and returning resumes the ad
  where it stopped instead of restarting it.
- (0.7–0.8 were the catalogue address change for the GitHub
  rename and the Gx Galaxy icon.)

- v0.6: detail pages can play an app's **ad video** — when a
  catalogue entry carries a `video` link, a small player above
  the screenshots streams it in place (see "What the Hub
  does"). Nothing is bundled; the player is the framework's
  own VideoView.
- v0.5: adds the built-in K-Task by CJVFX icon, so the `ktaskzj`
  catalogue entry shows Bo in his nightcap instead of the
  generic tile.
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- **APK size: 261,877 bytes (about 256 KB)** — one bundled font
  (Inter, open license — the closest open stand-in for Apple's
  SF Pro, which cannot legally be bundled in an Android app;
  see `LICENSE-Inter.txt`). **One library**: the Shizuku API,
  for the optional "Install without prompts" mode — this app
  family's one approved dependency. Everything else is plain
  Android framework APIs; even handing downloaded app files to
  the installer uses the tiny `ApkProvider` below instead of a
  library.

## The one idea: the app list is data, not screens

Everything the Hub shows about an app comes from a **catalogue**:
a JSON file with one entry per app. The Hub ships a bundled copy
(`app/src/main/assets/catalogue.json`) and can later load a newer
one from a link (below). **Adding a future app means adding a
JSON entry — the Hub itself does not need an update.**

### Catalogue format, field by field

Top level:

| Field | Meaning |
| --- | --- |
| `catalogueVersion` | A number that goes up with each published list. For your own bookkeeping; the Hub shows the newest list it has. |
| `updated` | Date of the list, shown at the bottom of the Apps tab (e.g. `"2026-12-05"`). |
| `apps` | The list of app entries, in the order they should appear. |

Each entry in `apps`:

| Field | Meaning |
| --- | --- |
| `id` | Short unique name with no spaces (e.g. `"ziijhayhatch"`). Also names the downloaded file and picks the built-in fallback icon; future apps get a plain tile until the catalogue gives them an `icon` link. |
| `package` | The app's Android package name (e.g. `"com.cjd.spaceextract"`). This is how the Hub knows whether the app is on the phone, and which version. It must be exact. |
| `name` | The app's display name. |
| `tagline` | One short line under the name, in the list and on the detail page. |
| `description` | A short paragraph for the "About this app" section. Plain, friendly words. |
| `why` | A list of short lines for "Why you need it" — what the app is for, and the problem it solves. Three or four lines is a good size. |
| `tutorial` | The "How to use it" steps, in order. One simple action per step. The Hub numbers them for you. |
| `versionName` | The version to show (e.g. `"0.1"`). |
| `versionCode` | The version number Android compares. If it is **higher** than the version on the phone, the Hub offers an **Update**. When you publish a newer build of an app, raise both this and that app's own `versionCode`. |
| `apkSizeBytes` | The app file's size in bytes, shown as "Download size". |
| `minAndroid` | The oldest Android the app runs on (e.g. `"8.0"`), shown as "Needs Android 8.0 or newer". |
| `downloadUrl` | Direct link to the app's APK file. **Empty (`""`) for now** — the Install button then explains there is no link yet and points to "Install from a file". |
| `whatsNew` | One or two sentences for the "What's new" section. |
| `sha256` | **Optional.** The APK file's SHA-256 fingerprint, lowercase hex. When present, a download is only installed if the downloaded file's fingerprint matches (see "Download safety check"). Empty or missing means no check — the behaviour before this field existed. The live catalogue carries these; the bundled copy leaves them empty. |
| `screenshots` | **Optional.** A list of picture links for the detail page's screenshot strip. Pictures load lazily; one that fails to load simply never appears. The bundled copy starts each app with its icon artwork from the published repository; real phone screenshots can replace them through the live catalogue alone. The pictures are full phone captures, so the Hub crops the status bar off the top at display time (see "What the Hub does"). |
| `video` | **Optional.** A direct link to the app's ad video (an MP4). When present, the detail page shows a small player above the screenshots (see "What the Hub does"). The video is **streamed**, never bundled into the Hub and never downloaded to keep. Empty or missing — as in every catalogue written before this field existed, including older cached copies on phones — means the page simply has no video block. |
| `beta` | **Optional.** An object with the same download fields as the entry itself (`versionName`, `versionCode`, `apkSizeBytes`, `downloadUrl`, `downloadUrlFallback`, `whatsNew`, `sha256`). Offered only when the user turns on Settings → Beta channel; missing means stable only. |
| `icon` | **Optional.** Direct link to the app's current icon picture. When present it is shown over the Hub's bundled copy, so a new icon published under a new link appears without a Hub update. Empty or missing means the bundled icon. |

Entries may carry extra fields in the future; the Hub ignores
ones it does not know, and missing fields fall back to safe
defaults, so a partly-filled entry still shows.

### Where the list comes from

1. **Downloaded copy** — if Settings has a list link and a
   download has succeeded, that copy (cached on the phone) wins.
   A download only replaces the cache after it parses cleanly,
   so a broken link can never empty the app list.
2. **Bundled copy** — the `catalogue.json` inside the Hub.
   Always there, so the Hub works offline and on first run.

In **Settings → App list link**, paste a link and tap
**Check for a newer list now**. This is where the planned GitHub
setup fits: when Carl's projects live on GitHub later, the
catalogue can be one file in a repository (edited in the web
editor, or attached to a release), each app's APK next to it,
and the `downloadUrl`s pointing at those files. Paste the raw
link to the JSON file into the Hub once, and from then on new
apps and new versions appear in the Hub on their own.

The Hub also carries **built-in default links** — primary
`https://raw.githubusercontent.com/ceejvfx/ceejvfx-apps/main/catalogue.json`,
with `https://raw.githubusercontent.com/ziijhayvfx/ziijhay-apps/main/catalogue.json`
as fallback — which the automatic update checks use when
Settings has no link of its own; a link pasted in Settings
always wins over the built-in ones. Each catalogue entry may
also carry a `downloadUrlFallback`, tried when `downloadUrl`
cannot be read. That repository is published now, so the checks
run against its catalogue; if a check ever fails (offline, a
dead link, a server error), it fails quietly and the Hub
behaves exactly as before.

### A fresh list on open, and the NEW badge

The Hub's standing rule is that **new things appear on their
own** — nobody should have to go hunting for a newly published
app or version:

- **Every cold start** quietly downloads the catalogue again
  from the link the checks use. This fetch is **not** paced by
  the six-hour clock below — the list is only a few KB. If the
  list changed, the Hub swaps it in right away: new apps
  appear, changed entries update, removed apps disappear.
- **Coming back after a while:** if the Hub was in the
  background for **more than 15 minutes**, returning fetches a
  fresh list the same quiet way (Settings is never redrawn
  under the user's fingers, as always).
- **NEW badge:** the Hub remembers every catalogue id it has
  ever seen. An app whose id was **not** in the previously
  seen list wears a small filled **NEW** badge next to its
  name — on its Apps-tab row and on its own page — until the
  user opens that page once; leaving the page clears the
  badge for good. The very first run seeds the seen set from
  the first list silently, so the bundled apps do **not** all
  light up as NEW. The seen set and the badge state are kept
  on the phone and survive restarts.
- **Online only, silent failures:** before any fetch, the Hub
  asks Android whether the phone is online. Offline — or a
  dead link, or a server error — means nothing is attempted or
  the attempt quietly fails: the list already on screen stays,
  and there is never an error message for an automatic fetch.

### Update checks and the "Update found" card

On top of the fresh-list fetch, tapping back into the Apps
tab re-checks the remote list under the older, stricter
manners:

- **When:** whenever the Apps tab is shown — but **at most
  once every 6 hours** (the time of the last check is
  remembered on the phone). A successful fresh-list fetch on
  open stamps this same clock, since it did the same job, so
  the tab check does not immediately repeat it.
- **Online only:** before any check, the Hub asks Android
  whether the phone is online. Offline means no check is
  attempted, nothing is shown, and the 6-hour clock is not
  stamped — the next online start checks right away.
- **Silent failures:** a failed check (no repository yet, a
  dead link, a server error) changes nothing on screen. There
  is never an error message for an automatic check.
- **The card:** when an installed app's catalogue
  `versionCode` is higher than the one on the phone, an
  **"Update found — \<App\> v\<version\>"** card appears on the
  Apps tab and on that app's own page, showing the entry's
  **What's new** text and two buttons:
  - **Download and install** — the usual download + system
    installer flow (from the Apps tab it first opens the app's
    page, where the download progress lives).
  - **Skip for now** — the card for **that version** never
    appears again. The skip is remembered per app and per
    version: a later, higher version prompts normally. The
    app's row still shows its quiet **Update available** chip,
    and the updates banner still counts it — only the card is
    suppressed.

### Checking by hand

The same full check can be run whenever you like, from two
places: the **Check for updates** button in **Settings →
Updates**, and the small **Refresh** button under the app list
on the Apps tab. A manual check ignores the six-hour clock:

- It fetches the list from the link the checks use (the
  Settings link, or the built-in repository link when none is
  set), caches it exactly like the automatic check, and weighs
  every app against it — **the Hub itself included**, via the
  list's own entry for the Hub's package. A newer Hub surfaces
  as its own "Update found" card at the top of the Apps tab,
  exactly like any other app's.
- It always reports, in plain words, where you tapped:
  *"Everything is up to date."*, *"2 updates are ready — see
  the Apps tab."* (plus *"A new version of the Hub itself is
  ready."* when that is one of them), or, offline or with an
  unreadable list, *"Could not check for updates. Check your
  connection and try again."*
- A successful manual check stamps the six-hour clock, so the
  automatic check does not immediately run again; a failed one
  leaves the clock alone.

### Download safety check (SHA-256)

When a catalogue entry publishes a `sha256` fingerprint, the
Hub checks every finished download against it **before**
anything installs it — including before the silent install
below. If the fingerprint does not match, or the file cannot
be read, the download is deleted and the Hub says plainly:
*"The downloaded file did not pass its safety check, so it was
not installed. Please try again."* Entries without a
fingerprint are not checked (the pre-0.2 behaviour); the live
catalogue is where fingerprints get published.

### Install without prompts (root / Shizuku)

Settings carries an optional mode, **off by default**: with it
on, and one way in set up, an Install or Update whose download
passed its safety check is installed **directly** — the APK
streams to a small helper, which stages it and runs
`pm install -r` — instead of opening Android's installer
screen.

- **Root** — a helper process runs this app's own code as root
  (the phone's root app, e.g. Magisk, is asked first).
- **Shizuku** — a helper service runs inside the free Shizuku
  app's shell process. Shizuku itself is never bundled; the
  Settings section carries the same step-by-step setup guide
  Pack by CJVFX uses.

The Settings section shows each way's live status (Available /
Ready / Needs setup / Not installed, "In use" on the picked
one). If the picked way is not ready when an install starts —
or the helper fails halfway — the Hub says why, plainly, and
opens the normal installer instead, so nobody is ever stuck.
"Install from a file" always uses the normal installer. The
pattern (PrivAccess / PrivBackend / PrivProtocol) is ported
from Pack by CJVFX, where it reaches game folders; here the
backend interface carries only the one job: install.

## What the Hub does

- **Apps tab** — the family mini mascot greeting from the header,
  the app list with each app's icon, tagline and a status chip
  (**Not installed** / **Installed** / **Update available**),
  a **NEW** badge on apps that just arrived in the list (see
  "A fresh list on open" above), a
  banner when any installed app has an update waiting, an
  **Update found** card for each unskipped update (see "Update
  checks" above), and a **Refresh** button under the list that
  runs the full check by hand (see "Checking by hand").
- **Detail page** per app — icon, name, tagline, a plain status
  line, the main button (**Install** / **Open** / **Update**),
  **Install from a file** (pick an APK already on the phone —
  this is how the prototype is tested while download links are
  still empty), then **About this app**, the **ad video** when
  the entry carries one (below), a **Screenshots**
  strip when the catalogue carries pictures (swipe sideways,
  tap one to see it full-screen), **Why you need it**,
  **How to use it** (the tutorial as numbered steps),
  **What's new**, **Details** (version, download size,
  oldest Android), and a **Report a problem** button.
- **Ad video** — when a catalogue entry carries a `video`
  link, the detail page shows a dark, rounded player card in
  the ads' own 9:16 shape, above the screenshots. At rest it
  is a poster: the app's icon, a drawn play badge, and the
  line **"Watch the ad — 23 seconds"**. Tapping it streams
  the video in place (the framework's `VideoView` with its
  media controller — tap the playing video to bring the
  controls up and pause or resume), with a spinner while it
  buffers. A stream that fails leaves one plain line —
  *"Video could not load — check your connection"* — and
  tapping that line tries again. When the video ends, the
  poster comes back, ready to watch again. Leaving the page,
  switching tabs, or leaving the Hub stops and releases the
  player. An entry without a video shows no block at all, and
  the page is exactly as before. The Hub's own page follows
  the same rule — its live-catalogue entry carries a video
  too. No video file is ever bundled into the Hub, which is
  why the APK stays small.
- **Screenshot cropping** — the catalogue's screenshots are
  full phone captures, so each carries the phone's status bar
  (clock, signal and battery icons) in its top strip. The Hub
  hides that strip **at display time only**: in the strip and
  in the full-screen viewer alike, every picture is drawn with
  its top ~7% shifted above the frame (the same 7% rule for
  every picture, matching the website's crop of the same
  files), keeping the strip's rounded corners. The image files
  and the catalogue are never modified.
- **Installs and updates** — Install downloads the APK from the
  entry's `downloadUrl` with a progress bar, checks it against
  the catalogue's SHA-256 fingerprint when one is published,
  then hands it to the **system installer**, which asks the
  user to confirm, like any normal install — or, with
  **Install without prompts** on and ready, installs it
  directly (see above). If Android has not yet allowed the Hub
  to install apps, the Hub opens the right settings screen
  first and explains. Update is the same path, offered when
  the catalogue's `versionCode` beats the installed one.
  **Open** launches the app.
- **Settings tab** — Appearance (**Light / Dark / Automatic**),
  **Check for updates** (the manual full check, see "Checking
  by hand"), the app-list link, **Install without prompts**
  (off by default), About: "Made by Carl Justine Dagohoy" /
  "CJVFX", and **Send feedback**.
- **Feedback** — "Report a problem" on each app page and
  "Send feedback" in Settings both open the public issues page
  (github.com/ceejvfx/ceejvfx-apps/issues) in the browser, under
  the line *"Found a bug? Tell us what happened so it can be
  fixed."*
- Same family look as the sister apps: Inter, iOS blue
  (`#007AFF` / `#0A84FF`), grouped `#F2F2F7` light background and
  true-black dark mode with `#1C1C1E` cards, big rounded
  corners, a floating frosted pill tab bar, iOS-style press
  animations (97% scale, gentle spring back), smooth page
  fades. No emojis anywhere — icons are drawn vectors; the two
  apps' icons in the list are small vector recreations of their
  real logos.

## Permissions, honestly

- `INTERNET` — for the list link, app downloads, the ad
  videos streamed on detail pages (only when you tap one),
  and the
  update checks: the quiet automatic ones (the list fetch on
  every open and after a long background stay, the Apps-tab
  re-check at most once every 6 hours — all only right after
  the online check below passes) and the manual ones you start
  with **Check for updates** or **Refresh**.
- `ACCESS_NETWORK_STATE` — so the Hub can ask whether the
  phone is online before an automatic fetch or check. Offline
  means no fetch and no message; the Hub learns nothing about
  what the connection is used for.
- `QUERY_ALL_PACKAGES` — so the Hub can see which of its apps
  are installed and at what version. **Google Play note:** like
  Pack by CJVFX's, this permission needs a policy declaration on
  the Play Store; it is unproblematic for direct APK
  distribution, which is how these prototypes are shared.
- `REQUEST_INSTALL_PACKAGES` — so the Hub can hand a downloaded
  APK to the system installer. By default the installer still
  shows its own confirmation screen for every install. The one
  exception is the optional **Install without prompts** mode
  (Settings, off by default): a user who turns it on and sets up
  root or Shizuku is choosing to skip that screen, and installs
  then go through their own helper instead. Root and Shizuku
  need no Android permission of their own — root is granted by
  the phone's root app, Shizuku by the Shizuku app.

## Signing

The Hub has its **own key**, different from Hatch by CJVFX's and
Pack by CJVFX's, so all three install side by side and update
independently: `signing/ziijhayhub.keystore`, details in
`signing/keystore-info.txt`. Keep it safe — every future Hub
update must be signed with it.

Signer (this build): CN=CJHub, cert SHA-256
`25:26:11:66:64:89:47:73:7A:AC:B4:CA:2F:B9:E6:5C:B6:F8:FA:95:
C9:41:0E:B4:8C:3C:E6:5E:D8:E2:E0:95`.

## Desktop proof

The catalogue code (`MiniJson` + `Catalog` + `CatalogApp` +
`SeenApps`) is
pure Java, so it is proven on the desktop before the APK is
built — see `desktop-test/` and `desktop-test.log`. The check
parses the real bundled catalogue and verifies: both apps are
present with the right package names; every field the detail
pages render is filled (description a real paragraph, at least
three "why" points, at least five tutorial steps, version, size,
minimum Android, what's-new); no emojis in the text; and a made-up
future entry parses the same way, proving new apps can arrive by
catalogue alone — including the newer fields: each entry's
`sha256` field exists (empty in the bundled copy until
fingerprints are published), each screenshot strip starts with
the app's published artwork, and a made-up future entry's full
64-character fingerprint and two-picture list parse in full;
and that a catalogue entry for the Hub itself (the live list
carries one) parses and is found by its package name — the
lookup the manual check's Hub-self test relies on — while the
bundled list correctly has none. It also proves the ad-video
field (`video`): a future entry's video link parses in full,
an entry whose video field is present but empty parses as
empty, and the bundled entries — written before the field
existed — parse as empty too, so older catalogues keep
working. It also proves the NEW-badge
logic (`SeenApps`): the first run seeds the seen set and badges
nothing; a later list badges exactly the newly added app, which
joins the seen set; reconciling the same list twice changes
nothing; a cleared badge never comes back; and a badge for an
app that left the list is dropped while the seen set remembers
it. All 48 checks PASS.

Not covered by the desktop proof, by design: the on-phone
install flows (the system installer, the unknown-apps
permission, and the root/Shizuku helpers — the Shizuku helper
starting a `pm install` from its service process is a
phone-test item), the screenshot strip's rendering and
status-bar crop, the ad video's actual streaming and playback
(the player card's 9:16 sizing, the controller, the failure
line, and the player releasing when the page is left are all
phone-test items), the manual check's on-screen reporting, the
fresh-list fetch's timing on a real phone, the NEW badge's
rendering, and
the actual page rendering — those are phone-test items, same
as the sister apps.

## How to build

Toolchain used here (all under `~/workspace/toolchain/`):
OpenJDK 17, Gradle 8.2, Android SDK platform 34 + build-tools
34.0.0.

Normal build (any regular machine):

```
gradle assembleDebug
```

Note for this sandbox VM: the Gradle daemon talks to its client
over a loopback socket, and this VM intercepts outbound TCP
connections from Java processes, so Gradle cannot run here. The
APK in this repo was produced with the same official tools AGP
drives, run directly by `build/manual/build.sh`: `aidl` →
`aapt2 compile` + `aapt2 link` → `javac` against `android.jar`
(plus the Shizuku AARs' `classes.jar`s, kept in
`build/manual/shizuku/`) → `d8` → `zipalign` → `apksigner`
with the project's own keystore (`signing/`). The Gradle
project itself is complete and standard; it builds normally on
a regular machine.

## Roadmap (planned, not in this build)

- **Real phone screenshots in the catalogue** — the screenshot
  strip ships with each app's icon artwork as its first
  picture; replacing those links with true screenshots needs
  only a catalogue edit, no Hub update.
- **Per-app icons from the catalogue** (an icon link per entry),
  so future apps do not need a Hub update to get their real icon.
- A "What's new in the Hub" feed, driven by the same catalogue
  file.

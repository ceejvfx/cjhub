<img src="logo/ziijhayhub-icon.png" alt="ZiiJhay Hub icon" width="110">

# ZiiJhay Hub

The front door for all of Carl's apps. One small app that lists
everything he has made — starting with **ZiiJhayHatch** and
**ZiiJhayPack** — and gives each app a friendly page of its own:
what it is, **what it is for / why you need it**, a **step-by-step
tutorial**, and an **Install / Update / Open** button.

- Package: `com.cjd.ziijhayhub`
- Version: 0.1 (prototype)
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- **APK size: 104,951 bytes (about 102 KB)** — one bundled font
  (Inter, open license — the closest open stand-in for Apple's
  SF Pro, which cannot legally be bundled in an Android app;
  see `LICENSE-Inter.txt`). **No libraries at all**: plain Android
  framework APIs only, even for handing downloaded app files to
  the installer (the tiny `ApkProvider` below does that job).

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
| `id` | Short unique name with no spaces (e.g. `"ziijhayhatch"`). Also names the downloaded file and picks the built-in icon for the two current apps; future apps get a plain Bo tile until the Hub learns their icon. |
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

The Hub also carries a **built-in default link** —
`https://raw.githubusercontent.com/ZiiJhay/ziijhay-apps/main/catalogue.json`
(the planned repository address) — which the automatic update
checks use when Settings has no link of its own; a link pasted
in Settings always wins over the built-in one. That repository
does not exist yet, so until it does, the automatic checks
simply fail quietly and the Hub behaves exactly as before.

### Update checks and the "Update found" card

The Hub re-checks the remote list on its own, under strict
manners:

- **When:** on app start and whenever the Apps tab is shown —
  but **at most once every 6 hours** (the time of the last
  check is remembered on the phone).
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

## What the Hub does

- **Apps tab** — Bo the mascot in his welcoming pose (arms up),
  the app list with each app's icon, tagline and a status chip
  (**Not installed** / **Installed** / **Update available**), a
  banner when any installed app has an update waiting, and an
  **Update found** card for each unskipped update (see "Update
  checks" above).
- **Detail page** per app — icon, name, tagline, a plain status
  line, the main button (**Install** / **Open** / **Update**),
  **Install from a file** (pick an APK already on the phone —
  this is how the prototype is tested while download links are
  still empty), then **About this app**, **Why you need it**,
  **How to use it** (the tutorial as numbered steps),
  **What's new**, and **Details** (version, download size,
  oldest Android).
- **Installs and updates** — Install downloads the APK from the
  entry's `downloadUrl` with a progress bar, then hands it to
  the **system installer**, which asks the user to confirm, like
  any normal install. If Android has not yet allowed the Hub to
  install apps, the Hub opens the right settings screen first
  and explains. Update is the same path, offered when the
  catalogue's `versionCode` beats the installed one. **Open**
  launches the app.
- **Settings tab** — Appearance (**Light / Dark / Automatic**),
  the app-list link, and About: "Made by Carl Justine
  Dagohoy" / "ZiiJhayy".
- Same family look as the sister apps: Inter, iOS blue
  (`#007AFF` / `#0A84FF`), grouped `#F2F2F7` light background and
  true-black dark mode with `#1C1C1E` cards, big rounded
  corners, a floating frosted pill tab bar, iOS-style press
  animations (97% scale, gentle spring back), smooth page
  fades. No emojis anywhere — icons are drawn vectors; the two
  apps' icons in the list are small vector recreations of their
  real logos.

## Permissions, honestly

- `INTERNET` — for the list link, app downloads, and the
  quiet automatic update checks (at most once every 6 hours,
  and only right after the online check below passes).
- `ACCESS_NETWORK_STATE` — so the Hub can ask whether the
  phone is online before an automatic update check. Offline
  means no check and no message; the Hub learns nothing about
  what the connection is used for.
- `QUERY_ALL_PACKAGES` — so the Hub can see which of its apps
  are installed and at what version. **Google Play note:** like
  ZiiJhayPack's, this permission needs a policy declaration on
  the Play Store; it is unproblematic for direct APK
  distribution, which is how these prototypes are shared.
- `REQUEST_INSTALL_PACKAGES` — so the Hub can hand a downloaded
  APK to the system installer. The installer still shows its own
  confirmation screen for every install; the Hub never installs
  anything silently.

## Signing

The Hub has its **own key**, different from ZiiJhayHatch's and
ZiiJhayPack's, so all three install side by side and update
independently: `signing/ziijhayhub.keystore`, details in
`signing/keystore-info.txt`. Keep it safe — every future Hub
update must be signed with it.

Signer (this build): CN=ZiiJhayHub, cert SHA-256
`25:26:11:66:64:89:47:73:7A:AC:B4:CA:2F:B9:E6:5C:B6:F8:FA:95:
C9:41:0E:B4:8C:3C:E6:5E:D8:E2:E0:95`.

## Desktop proof

The catalogue code (`MiniJson` + `Catalog` + `CatalogApp`) is
pure Java, so it is proven on the desktop before the APK is
built — see `desktop-test/` and `desktop-test.log`. The check
parses the real bundled catalogue and verifies: both apps are
present with the right package names; every field the detail
pages render is filled (description a real paragraph, at least
three "why" points, at least five tutorial steps, version, size,
minimum Android, what's-new); no emojis in the text; and a made-up
future entry parses the same way, proving new apps can arrive by
catalogue alone. All 29 checks PASS.

Not covered by the desktop proof, by design: the on-phone
install flow (system installer, the unknown-apps permission) and
the actual rendering — those are phone-test items, same as the
sister apps.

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
drives, run directly by `build/manual/build.sh`: `aapt2 compile`
+ `aapt2 link` → `javac` against `android.jar` → `d8` →
`zipalign` → `apksigner` with the project's own keystore
(`signing/`). The Gradle project itself is complete and
standard; it builds normally on a regular machine.

## Roadmap (planned, not in this prototype)

- **Publish the catalogue + APKs on GitHub** (Carl's planned
  future setup) and fill in the `downloadUrl`s, so Install and
  Update work end to end. The Hub's built-in default link
  already points at the planned repository
  (`ZiiJhay/ziijhay-apps`), so publishing `catalogue.json`
  there switches the automatic update checks on with no Hub
  update.
- **Silent install/update with root or Shizuku**, like
  ZiiJhayPack's privileged modes, for Carl's own rooted phone —
  normal users keep the system installer's confirmation.
- **Per-app icons from the catalogue** (an icon link per entry),
  so future apps do not need a Hub update to get their real icon.
- A "What's new in the Hub" feed, driven by the same catalogue
  file.

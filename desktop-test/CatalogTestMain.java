import com.cjd.ziijhayhub.BackLogic;
import com.cjd.ziijhayhub.Catalog;
import com.cjd.ziijhayhub.CatalogApp;
import com.cjd.ziijhayhub.SeenApps;
import com.cjd.ziijhayhub.StartGuide;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Desktop proof for the Hub's catalogue: parses the real bundled
 * catalogue (app/src/main/assets/catalogue.json) with the same
 * pure-Java code the app runs, and checks that the whole family
 * and all the fields the detail pages render are present and sane.
 *
 * Run: sh desktop-test/run-tests.sh
 */
public class CatalogTestMain {

    private static int failures = 0;

    private static void check(boolean ok, String label) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + label);
        if (!ok) failures++;
    }

    public static void main(String[] args) throws Exception {
        String json = new String(Files.readAllBytes(
                Paths.get("app/src/main/assets/catalogue.json")), StandardCharsets.UTF_8);

        Catalog catalog = Catalog.parse(json);
        check(catalog.catalogueVersion >= 1, "catalogue version is present");
        check(!catalog.updated.isEmpty(), "catalogue date is present: " + catalog.updated);
        check(catalog.apps.size() == 7, "catalogue holds the seven family apps (" + catalog.apps.size() + ")");

        CatalogApp hatch = catalog.byId("ziijhayhatch");
        CatalogApp pack = catalog.byId("ziijhaypack");
        check(hatch != null, "Hatch by CJVFX entry found");
        check(pack != null, "Pack by CJVFX entry found");
        if (hatch == null || pack == null) {
            System.out.println("RESULT: FAIL");
            System.exit(1);
        }

        check("com.cjd.spaceextract".equals(hatch.pkg), "Hatch package name");
        check("com.cjd.ziijhaypack".equals(pack.pkg), "Pack package name");

        for (CatalogApp app : catalog.apps) {
            String n = app.name;
            check(!app.tagline.isEmpty(), n + ": tagline present");
            check(app.description.length() >= 100, n + ": description is a real paragraph");
            check(app.why.size() >= 3, n + ": at least three 'why' points (" + app.why.size() + ")");
            check(app.tutorial.size() >= 4, n + ": at least four tutorial steps (" + app.tutorial.size() + ")");
            check(!app.versionName.isEmpty() && app.versionCode >= 1, n + ": version present");
            check(app.apkSizeBytes > 0, n + ": APK size present (" + app.apkSizeBytes + ")");
            check("8.0".equals(app.minAndroid), n + ": minimum Android is 8.0");
            check(app.downloadUrl.startsWith("https://"), n + ": download URL is a real https link");
            check(!app.whatsNew.isEmpty(), n + ": what's-new text present");
            check(app.sha256.length() == 64, n + ": SHA-256 fingerprint published");
            check(app.video.startsWith("https://"),
                    n + ": ad video link present");
            check(app.icon.startsWith("https://raw.githubusercontent.com/ceejvfx/"),
                    n + ": current icon link present (" + app.icon + ")");
            check(app.screenshots.stream().allMatch(u -> u.startsWith("https://")),
                    n + ": screenshot links are https (" + app.screenshots.size() + ")");
            // Plain-English guard: no emoji or pictographs anywhere.
            String all = app.name + app.tagline + app.description
                    + String.join(" ", app.why) + String.join(" ", app.tutorial) + app.whatsNew;
            boolean emojiFree = all.codePoints().allMatch(cp -> cp < 0x1F000 && cp != 0x2764);
            check(emojiFree, n + ": no emojis in the catalogue text");
        }

        // The detail page's three sections all render from these
        // fields, so a parsed entry with the fields above is a
        // renderable page. Also prove a future remote entry parses
        // the same way (unknown fields ignored, missing ones safe).
        String future = "{\"catalogueVersion\":2,\"updated\":\"2027-01-01\",\"apps\":[{"
                + "\"id\":\"futureapp\",\"package\":\"com.cjd.future\",\"name\":\"Future\","
                + "\"tagline\":\"Later.\",\"description\":\"" + "x".repeat(120) + "\","
                + "\"why\":[\"a\",\"b\",\"c\"],\"tutorial\":[\"1\",\"2\",\"3\",\"4\",\"5\"],"
                + "\"versionName\":\"1.0\",\"versionCode\":3,\"apkSizeBytes\":12345,"
                + "\"minAndroid\":\"8.0\",\"downloadUrl\":\"https://example.invalid/f.apk\","
                + "\"whatsNew\":\"New.\",\"sha256\":\"" + "a".repeat(64) + "\","
                + "\"screenshots\":[\"https://example.invalid/a.png\","
                + "\"https://example.invalid/b.png\"],"
                + "\"video\":\"https://example.invalid/ad.mp4\","
                + "\"someFutureField\":true}]}";
        Catalog f = Catalog.parse(future);
        check(f.apps.size() == 1 && f.apps.get(0).versionCode == 3,
                "a future catalogue entry parses (new apps need no Hub update)");
        check(f.apps.size() == 1 && f.apps.get(0).sha256.length() == 64,
                "a published SHA-256 fingerprint parses in full");
        check(f.apps.size() == 1 && f.apps.get(0).screenshots.size() == 2,
                "a future entry's screenshot list parses");
        check(f.apps.size() == 1
                        && "https://example.invalid/ad.mp4".equals(f.apps.get(0).video),
                "a future entry's ad-video link parses in full");

        // The manual "Check for updates" also weighs the Hub
        // itself: it finds the catalogue entry whose package is
        // the Hub's own (com.cjd.ziijhayhub) and compares version
        // codes. The live list carries such an entry; prove that
        // shape parses and is findable by package, and that the
        // bundled list (which has none) looks the entry up as
        // absent rather than crashing.
        String withHub = "{\"catalogueVersion\":3,\"updated\":\"2026-12-05\",\"apps\":[{"
                + "\"id\":\"ziijhayhub\",\"package\":\"com.cjd.ziijhayhub\","
                + "\"name\":\"CJ Hub\",\"versionName\":\"0.3\",\"versionCode\":3,"
                + "\"video\":\"\"}]}";
        Catalog hc = Catalog.parse(withHub);
        CatalogApp self = null;
        for (CatalogApp a : hc.apps) {
            if ("com.cjd.ziijhayhub".equals(a.pkg)) self = a;
        }
        check(self != null && self.versionCode == 3,
                "a catalogue entry for the Hub itself parses and is found by package");
        check(self != null && self.video.isEmpty(),
                "an entry whose video field is present but empty shows no video");
        boolean bundledHasSelf = false;
        for (CatalogApp a : catalog.apps) {
            if ("com.cjd.ziijhayhub".equals(a.pkg)) bundledHasSelf = true;
        }
        check(bundledHasSelf,
                "the bundled list carries the Hub's own entry");

        // A hostile or broken list must fail as a parse error,
        // never as a stack overflow that kills the Hub.
        boolean deepRejected = false;
        try {
            Catalog.parse("{\"apps\":" + "[".repeat(500) + "]".repeat(500) + "}");
        } catch (IllegalArgumentException e) {
            deepRejected = true;
        }
        check(deepRejected, "absurdly nested JSON is rejected, not crashed on");

        // The NEW badges (SeenApps): an app is marked NEW the
        // first time its id shows up in a list, and only then.
        // First run seeds the seen set silently; a later list
        // with an extra app badges exactly that app; a cleared
        // badge never comes back; a badge for a removed app is
        // dropped, while the seen set remembers it.
        Set<String> bundledIds = new HashSet<>(Arrays.asList("ziijhayhatch", "ziijhaypack"));
        SeenApps.Result seed = SeenApps.reconcile(null, null, bundledIds);
        check(seed.badged.isEmpty(),
                "first run seeds the seen set and badges nothing");
        check(seed.seen.equals(bundledIds),
                "first run seeds the seen set from the first list");

        Set<String> withNew = new HashSet<>(bundledIds);
        withNew.add("ktaskzj");
        SeenApps.Result grown = SeenApps.reconcile(seed.seen, seed.badged, withNew);
        check(grown.badged.equals(Collections.singleton("ktaskzj")),
                "a newly added app — and only it — gets the NEW badge");
        check(grown.seen.contains("ktaskzj"),
                "the newly added app joins the seen set");

        SeenApps.Result again = SeenApps.reconcile(grown.seen, grown.badged, withNew);
        check(again.badged.equals(grown.badged) && again.seen.equals(grown.seen),
                "reconciling the same list twice changes nothing");

        // The user opened the new app's page, so the caller
        // cleared its badge; it must not reappear next time.
        SeenApps.Result cleared = SeenApps.reconcile(grown.seen,
                Collections.emptySet(), withNew);
        check(cleared.badged.isEmpty(),
                "a cleared badge does not come back");

        SeenApps.Result shrunk = SeenApps.reconcile(grown.seen, grown.badged, bundledIds);
        check(shrunk.badged.isEmpty(),
                "a badge for an app that left the list is dropped");
        check(shrunk.seen.contains("ktaskzj"),
                "the seen set remembers an app that left the list");

        // Beta channel: an entry with a "beta" object offers it only
        // when beta is on; without one, beta falls back to stable.
        String betaJson = "{\"apps\":[{\"id\":\"a\",\"package\":\"com.cjd.a\","
                + "\"versionName\":\"1.0\",\"versionCode\":10,"
                + "\"downloadUrl\":\"https://example.invalid/stable.apk\","
                + "\"sha256\":\"" + "b".repeat(64) + "\","
                + "\"beta\":{\"versionName\":\"1.1-beta\",\"versionCode\":11,"
                + "\"apkSizeBytes\":999,\"downloadUrl\":\"https://example.invalid/beta.apk\","
                + "\"whatsNew\":\"Beta notes.\",\"sha256\":\"" + "c".repeat(64) + "\"}},"
                + "{\"id\":\"b\",\"package\":\"com.cjd.b\",\"versionName\":\"2.0\","
                + "\"versionCode\":20,\"downloadUrl\":\"https://example.invalid/b.apk\"}]}";
        Catalog bc = Catalog.parse(betaJson);
        CatalogApp ba = bc.byId("a");
        CatalogApp bb = bc.byId("b");
        check(ba != null && ba.hasBeta() && ba.versionCodeFor(true) == 11
                && ba.versionCodeFor(false) == 10
                && ba.downloadUrlFor(true).endsWith("beta.apk")
                && ba.downloadUrlFor(false).endsWith("stable.apk")
                && "Beta notes.".equals(ba.whatsNewFor(true))
                && ba.apkSizeFor(true) == 999,
                "beta entry is used only when the beta channel is on");
        check(bb != null && !bb.hasBeta() && bb.versionCodeFor(true) == 20
                && bb.downloadUrlFor(true).endsWith("b.apk"),
                "an app with no beta falls back to stable");

        // StartGuide (v0.17): one main action, empty state, help.
        check(StartGuide.nextAction(7, 3, 2, false) == StartGuide.UPDATE_ALL,
                "updates ready -> Update all is the main action");
        check(StartGuide.nextAction(7, 3, 2, true) == StartGuide.STOP_UPDATE_ALL,
                "queue running -> Stop updating all");
        check(StartGuide.nextAction(7, 0, 0, false) == StartGuide.INSTALL_FIRST,
                "nothing installed -> install the first app");
        check(StartGuide.nextAction(7, 3, 0, false) == StartGuide.CHECK_UPDATES,
                "all up to date -> Check for updates");
        check(StartGuide.nextAction(0, 0, 0, false) == StartGuide.CHECK_UPDATES,
                "empty list -> Check for updates (never a dead end)");
        check("Update all (2)".equals(StartGuide.nextLabel(StartGuide.UPDATE_ALL, 2, null)),
                "Update all label carries the count");
        check("Install Hatch by CJVFX".equals(StartGuide.nextLabel(
                StartGuide.INSTALL_FIRST, 0, "Hatch by CJVFX")),
                "first-install label names the app");
        check(StartGuide.LABEL_CHECK.equals(StartGuide.nextLabel(
                StartGuide.CHECK_UPDATES, 0, null)),
                "check label is the one shared wording");
        String guideAll = StartGuide.GUIDE_TEXT + StartGuide.HELP_TEXT
                + StartGuide.EMPTY_TEXT;
        check(guideAll.contains("Works offline \u2014 online just makes it better"),
                "guide/help/empty state carry the offline line");
        check(StartGuide.HELP_TEXT.contains("Install an app")
                && StartGuide.HELP_TEXT.contains("Update an app")
                && StartGuide.HELP_TEXT.contains("Something not working?"),
                "help covers install, update and troubleshooting");
        check(guideAll.codePoints().allMatch(cp -> cp < 0x1F000 && cp != 0x2764),
                "no emojis in guide/help text");

        // BackLogic (v0.19): Back stays inside the Hub.
        check(BackLogic.decide(true, true, false, 1000, 0)
                == BackLogic.Action.DISMISS_OVERLAY,
                "back: open viewer/dialog closes first");
        check(BackLogic.decide(false, true, false, 1000, 0)
                == BackLogic.Action.BACK_TO_APPS,
                "back: detail page returns to Apps tab");
        check(BackLogic.decide(false, false, true, 1000, 0)
                == BackLogic.Action.BACK_TO_APPS,
                "back: Settings returns to Apps tab");
        check(BackLogic.decide(false, false, false, 1000, 0)
                == BackLogic.Action.CONFIRM_EXIT,
                "back: first press on Apps tab only asks");
        check(BackLogic.decide(false, false, false, 2500, 1000)
                == BackLogic.Action.EXIT,
                "back: second press inside window exits");
        check(BackLogic.decide(false, false, false, 3001, 1000)
                == BackLogic.Action.CONFIRM_EXIT,
                "back: stale first press does not exit");
        check(BackLogic.decide(false, true, false, 1500, 1000)
                == BackLogic.Action.BACK_TO_APPS,
                "back: detail wins over a pending exit press");

        System.out.println(failures == 0 ? "RESULT: PASS" : "RESULT: FAIL (" + failures + ")");
        if (failures > 0) System.exit(1);
    }
}

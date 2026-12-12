package com.cjd.ziijhayhub;

/** Plain-language guidance (v0.17): the one next step on the
 *  Apps tab, the first-run guide, and the Help text. Pure
 *  logic so the choice is desktop-tested: the Apps tab always
 *  offers one clear main action in one tap, and an empty list
 *  offers a real way forward, never a dead end. The same
 *  words name the same action everywhere (Install, Update,
 *  Open, Update all, Check for updates). */
public final class StartGuide {
    public static final int UPDATE_ALL = 0;
    public static final int STOP_UPDATE_ALL = 1;
    public static final int INSTALL_FIRST = 2;
    public static final int CHECK_UPDATES = 3;

    public static final String LABEL_CHECK = "Check for updates";
    public static final String LABEL_CHECKING = "Checking for updates\u2026";
    public static final String LABEL_OPEN = "Open";
    public static final String LABEL_INSTALL = "Install";

    private StartGuide() {}

    /** Updates first (that is what most people open the Hub
     *  for), then a first install when nothing is on the phone
     *  yet, else checking. An empty list can only check. */
    public static int nextAction(int totalApps, int installedOthers,
                                 int updates, boolean queueActive) {
        if (queueActive) return STOP_UPDATE_ALL;
        if (updates > 0) return UPDATE_ALL;
        if (totalApps > 0 && installedOthers <= 0) return INSTALL_FIRST;
        return CHECK_UPDATES;
    }

    public static String nextLabel(int action, int updates,
                                   String firstAppName) {
        switch (action) {
            case STOP_UPDATE_ALL: return "Stop updating all";
            case UPDATE_ALL: return "Update all (" + updates + ")";
            case INSTALL_FIRST:
                return firstAppName == null || firstAppName.isEmpty()
                        ? "Install your first app"
                        : "Install " + firstAppName;
            default: return LABEL_CHECK;
        }
    }

    public static String nextText(int action, int updates, int queueLeft) {
        switch (action) {
            case STOP_UPDATE_ALL:
                return "Updating all: " + queueLeft
                        + " still in the queue. Android asks you to "
                        + "confirm each install, one at a time.";
            case UPDATE_ALL:
                return updates == 1
                        ? "An update is ready for one of your apps. "
                                + "Tap Update all, or open the app below "
                                + "and tap Update. Android still asks you "
                                + "to confirm each install."
                        : "Updates are ready for " + updates
                                + " of your apps. Tap Update all, or open "
                                + "an app below and tap Update. Android "
                                + "still asks you to confirm each install.";
            case INSTALL_FIRST:
                return "New here? Pick any app below to see what it "
                        + "does, or start with the first one. Installing "
                        + "is one tap, and Android asks you to confirm.";
            default:
                return "Everything installed is up to date. Tap "
                        + "Check for updates any time, or open an app "
                        + "below. Works offline \u2014 online just makes "
                        + "it better (fresher updates).";
        }
    }

    public static final String EMPTY_TITLE = "No apps to show yet";
    public static final String EMPTY_TEXT =
            "The app list is empty right now. That can happen with "
            + "no connection on a first open, or if a list link in "
            + "Settings points at the wrong place. Tap Check for "
            + "updates to try again \u2014 the built-in list comes "
            + "back on its own. Works offline \u2014 online just "
            + "makes it better.";

    public static final String GUIDE_TEXT =
            "CJ Hub is one place for all of CJVFX's apps: see what "
            + "each app does, install it, open it, and keep it "
            + "updated.\n\n"
            + "Start here\n"
            + "1  On the Apps tab, tap an app to see what it does "
            + "and how to use it.\n"
            + "2  Tap Install on its page. Android asks you to "
            + "confirm \u2014 that is normal.\n"
            + "3  When a newer version is ready, the Apps tab says "
            + "so at the top. Tap Update all, or Update on the "
            + "app's page.\n\n"
            + "Good to know\n"
            + "Works offline \u2014 online just makes it better. "
            + "The app list and pages open with no connection; "
            + "being online only makes the list fresher and lets "
            + "downloads happen.\n"
            + "Help, appearance and more live in Settings. You can "
            + "read this guide again there any time.";

    public static final String HELP_TEXT =
            "CJ Hub lists every CJVFX app in one place. Tap an app "
            + "on the Apps tab to see what it does, why it helps, "
            + "and how to use it.\n\n"
            + "Install an app\n"
            + "Open the app, tap Install, and confirm on Android's "
            + "installer screen. If Android asks whether CJ Hub may "
            + "install apps, allow it \u2014 that permission is only "
            + "for installing the apps you pick here. Already have "
            + "the app file (the APK) on this phone? Use Install "
            + "from a file on the app's page.\n\n"
            + "Update an app\n"
            + "When a newer version is ready, the top of the Apps "
            + "tab says so. Tap Update all to update everything in "
            + "turn, or open one app and tap Update. Android asks "
            + "you to confirm each install, one at a time. Skipped "
            + "an update? It stays in the list \u2014 only the pop-up "
            + "card goes away. Tap Check for updates (Apps tab or "
            + "Settings) to look again right now.\n\n"
            + "Works offline \u2014 online just makes it better. "
            + "The app list, icons and pages work with no "
            + "connection. Online only refreshes the list, "
            + "screenshots, videos and downloads.\n\n"
            + "Something not working?\n"
            + "Download stops or fails: check your connection and "
            + "tap Install or Update again \u2014 nothing is half-"
            + "installed. An update you expected is missing: tap "
            + "Check for updates; if you skipped it, it is still on "
            + "the app's page. The list looks empty or old: clear "
            + "the App list link in Settings (leave it empty) and "
            + "tap Check for updates. Install without prompts is "
            + "optional and off by default \u2014 most phones should "
            + "leave it off and use Android's installer screen.";
}

package com.cjd.ziijhayhub;

/**
 * Pure back-button decision for CJ Hub (no Android types, so the
 * desktop tests can prove it). Back always moves one step inside
 * the app first: an open overlay closes, then an app detail page
 * or Settings returns to the Apps tab (the home tab). Only on
 * the Apps tab itself does Back leave, and even there it takes
 * two presses inside EXIT_WINDOW_MS so one stray press never
 * drops the user on the phone home screen.
 */
public final class BackLogic {

    public enum Action {
        DISMISS_OVERLAY,
        BACK_TO_APPS,
        CONFIRM_EXIT,
        EXIT
    }

    public static final long EXIT_WINDOW_MS = 2000L;

    private BackLogic() { }

    /**
     * @param overlayOpen a dialog or full-screen viewer is open
     * @param detailOpen an app detail page is showing
     * @param onSettings the Settings tab is showing
     * @param nowMs current time
     * @param lastRootBackAtMs when Back was last pressed on the
     *        Apps tab (0 = never / already navigated away)
     */
    public static Action decide(boolean overlayOpen,
            boolean detailOpen, boolean onSettings,
            long nowMs, long lastRootBackAtMs) {
        if (overlayOpen) return Action.DISMISS_OVERLAY;
        if (detailOpen || onSettings) return Action.BACK_TO_APPS;
        if (lastRootBackAtMs > 0
                && nowMs - lastRootBackAtMs <= EXIT_WINDOW_MS
                && nowMs >= lastRootBackAtMs) {
            return Action.EXIT;
        }
        return Action.CONFIRM_EXIT;
    }
}

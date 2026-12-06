package com.cjd.ziijhayhub;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The NEW-badge bookkeeping, as pure logic: which catalogue ids
 * the Hub has ever seen, and which of them still carry their
 * "NEW" badge. Kept free of Android so it is proven on the
 * desktop (desktop-test/); CatalogStore persists the two sets
 * and MainActivity renders the badges.
 *
 * Rules:
 * - The very first reconcile (previousSeen == null) seeds the
 *   seen set from the current list and badges nothing — the
 *   whole bundled list must not light up as NEW on first run.
 * - Later, an id in the current list that is not in the seen
 *   set is genuinely new: it joins the seen set and the badge
 *   set.
 * - The seen set only grows. The badge set keeps an id until
 *   the user opens that app's page (the caller then clears it)
 *   or the app leaves the catalogue (a badge for a missing app
 *   is dropped here).
 * - Reconciling the same list twice changes nothing.
 */
public final class SeenApps {

    private SeenApps() {
    }

    /** The outcome of one reconcile: persist both sets. */
    public static final class Result {
        public final Set<String> seen;
        public final Set<String> badged;

        Result(Set<String> seen, Set<String> badged) {
            this.seen = seen;
            this.badged = badged;
        }
    }

    /**
     * @param previousSeen ids seen before this list, or null when
     *                     the Hub has never loaded a list (first
     *                     run — seed silently, badge nothing)
     * @param currentBadged ids still carrying a badge (may be null)
     * @param currentIds    ids in the list just loaded
     */
    public static Result reconcile(Set<String> previousSeen,
                                   Set<String> currentBadged,
                                   Collection<String> currentIds) {
        Set<String> current = new LinkedHashSet<>(currentIds);
        if (previousSeen == null) {
            return new Result(current, new LinkedHashSet<>());
        }
        Set<String> seen = new LinkedHashSet<>(previousSeen);
        Set<String> badged = new LinkedHashSet<>();
        if (currentBadged != null) badged.addAll(currentBadged);
        for (String id : current) {
            if (!seen.contains(id)) {
                seen.add(id);
                badged.add(id);
            }
        }
        // A badge for an app no longer in the list is useless.
        badged.retainAll(current);
        return new Result(seen, badged);
    }
}

package com.cjd.ziijhayhub;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A parsed app catalogue: the data behind the Hub's app list.
 *
 * The catalogue is data, not screens: the Hub ships a bundled copy
 * (assets/catalogue.json) and can later load a newer one from a
 * link the user sets in Settings. Adding an app means adding an
 * entry to the JSON — no Hub update needed. Pure Java, proven on
 * the desktop (desktop-test/).
 */
public final class Catalog {

    public final int catalogueVersion;
    public final String updated;
    public final List<CatalogApp> apps;

    private Catalog(int catalogueVersion, String updated, List<CatalogApp> apps) {
        this.catalogueVersion = catalogueVersion;
        this.updated = updated;
        this.apps = apps;
    }

    /** An empty catalogue (last-resort fallback; should never be seen). */
    public static Catalog empty() {
        return new Catalog(0, "", new ArrayList<>());
    }

    /** Parses catalogue JSON text. Throws on malformed input. */
    public static Catalog parse(String json) {
        Object root = MiniJson.parse(json);
        if (!(root instanceof Map)) {
            throw new IllegalArgumentException("Catalogue is not a JSON object");
        }
        Map<?, ?> m = (Map<?, ?>) root;
        int version = 0;
        Object v = m.get("catalogueVersion");
        if (v instanceof Number) version = ((Number) v).intValue();
        Object u = m.get("updated");
        String updated = u instanceof String ? (String) u : "";

        List<CatalogApp> apps = new ArrayList<>();
        Object list = m.get("apps");
        if (list instanceof List) {
            for (Object item : (List<?>) list) {
                if (item instanceof Map) {
                    CatalogApp app = CatalogApp.fromMap((Map<?, ?>) item);
                    if (!app.id.isEmpty() && !app.pkg.isEmpty()) apps.add(app);
                }
            }
        }
        return new Catalog(version, updated, apps);
    }

    public CatalogApp byId(String id) {
        for (CatalogApp app : apps) {
            if (app.id.equals(id)) return app;
        }
        return null;
    }
}

package com.cjd.ziijhayhub;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * One app in the Hub's catalogue. Pure Java (no Android imports),
 * so the catalogue parser can be proven on the desktop — see
 * desktop-test/.
 *
 * Every field comes from the catalogue JSON; see README.md for the
 * field-by-field format. Missing fields fall back to plain,
 * harmless defaults so a partly-filled entry still shows.
 */
public final class CatalogApp {

    public final String id;
    public final String pkg;
    public final String name;
    public final String tagline;
    public final String description;
    public final List<String> why;
    public final List<String> tutorial;
    public final String versionName;
    public final long versionCode;
    public final long apkSizeBytes;
    public final String minAndroid;
    public final String downloadUrl;
    public final String whatsNew;

    private CatalogApp(String id, String pkg, String name, String tagline,
                       String description, List<String> why, List<String> tutorial,
                       String versionName, long versionCode, long apkSizeBytes,
                       String minAndroid, String downloadUrl, String whatsNew) {
        this.id = id;
        this.pkg = pkg;
        this.name = name;
        this.tagline = tagline;
        this.description = description;
        this.why = why;
        this.tutorial = tutorial;
        this.versionName = versionName;
        this.versionCode = versionCode;
        this.apkSizeBytes = apkSizeBytes;
        this.minAndroid = minAndroid;
        this.downloadUrl = downloadUrl;
        this.whatsNew = whatsNew;
    }

    static CatalogApp fromMap(Map<?, ?> m) {
        return new CatalogApp(
                str(m.get("id")),
                str(m.get("package")),
                str(m.get("name")),
                str(m.get("tagline")),
                str(m.get("description")),
                strList(m.get("why")),
                strList(m.get("tutorial")),
                str(m.get("versionName")),
                num(m.get("versionCode")),
                num(m.get("apkSizeBytes")),
                str(m.get("minAndroid")),
                str(m.get("downloadUrl")),
                str(m.get("whatsNew")));
    }

    private static String str(Object o) {
        return o instanceof String ? (String) o : "";
    }

    private static long num(Object o) {
        return o instanceof Number ? ((Number) o).longValue() : 0L;
    }

    private static List<String> strList(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List) {
            for (Object item : (List<?>) o) {
                if (item instanceof String) out.add((String) item);
            }
        }
        return out;
    }
}

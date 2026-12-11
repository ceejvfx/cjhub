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
    /** Second download link, tried when downloadUrl cannot be
     *  read (for example across the CJVFX account rename).
     *  Optional: empty means no fallback. */
    public final String downloadUrlFallback;
    public final String whatsNew;
    /** SHA-256 of the APK file, lowercase hex. Optional: empty
     *  means "no fingerprint published" and downloads are not
     *  checked (the behaviour before this field existed). */
    public final String sha256;
    /** Picture links for the detail page's screenshot strip.
     *  Optional: an empty list shows no strip. */
    public final List<String> screenshots;
    /** Direct link to the app's ad video (an MP4), played by
     *  streaming it inside the detail page. Optional: empty
     *  (or missing, as in every catalogue written before this
     *  field existed) means the page shows no video block. */
    public final String video;
    /** Direct link to the app's current icon picture. Optional:
     *  empty means the Hub shows its bundled icon for the app.
     *  When present it wins over the bundled copy, so a new icon
     *  published in the catalogue (a new link, e.g. -v2) shows up
     *  without a Hub update. */
    public final String icon;
    /** Optional beta channel entry ("beta" object in the catalogue):
     *  same download fields as stable. Empty/0 means no beta published;
     *  the Hub then falls back to stable even with beta turned on. */
    public final String betaVersionName;
    public final long betaVersionCode;
    public final long betaApkSizeBytes;
    public final String betaDownloadUrl;
    public final String betaDownloadUrlFallback;
    public final String betaWhatsNew;
    public final String betaSha256;

    private CatalogApp(String id, String pkg, String name, String tagline,
                       String description, List<String> why, List<String> tutorial,
                       String versionName, long versionCode, long apkSizeBytes,
                       String minAndroid, String downloadUrl, String downloadUrlFallback,
                       String whatsNew,
                       String sha256, List<String> screenshots, String video,
                       String icon, Map<?, ?> beta) {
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
        this.downloadUrlFallback = downloadUrlFallback;
        this.whatsNew = whatsNew;
        this.sha256 = sha256;
        this.screenshots = screenshots;
        this.video = video;
        this.icon = icon;
        Map<?, ?> b = beta == null ? java.util.Collections.emptyMap() : beta;
        this.betaVersionName = str(b.get("versionName"));
        this.betaVersionCode = num(b.get("versionCode"));
        this.betaApkSizeBytes = num(b.get("apkSizeBytes"));
        this.betaDownloadUrl = str(b.get("downloadUrl"));
        this.betaDownloadUrlFallback = str(b.get("downloadUrlFallback"));
        this.betaWhatsNew = str(b.get("whatsNew"));
        this.betaSha256 = str(b.get("sha256"));
    }

    public boolean hasBeta() {
        return betaVersionCode > 0 && !betaDownloadUrl.trim().isEmpty();
    }
    /** Channel-aware accessors: beta only when asked for AND published. */
    public boolean useBeta(boolean betaOn) { return betaOn && hasBeta(); }
    public long versionCodeFor(boolean betaOn) { return useBeta(betaOn) ? betaVersionCode : versionCode; }
    public String versionNameFor(boolean betaOn) { return useBeta(betaOn) && !betaVersionName.isEmpty() ? betaVersionName : versionName; }
    public long apkSizeFor(boolean betaOn) { return useBeta(betaOn) && betaApkSizeBytes > 0 ? betaApkSizeBytes : apkSizeBytes; }
    public String downloadUrlFor(boolean betaOn) { return useBeta(betaOn) ? betaDownloadUrl : downloadUrl; }
    public String downloadFallbackFor(boolean betaOn) { return useBeta(betaOn) ? betaDownloadUrlFallback : downloadUrlFallback; }
    public String whatsNewFor(boolean betaOn) { return useBeta(betaOn) && !betaWhatsNew.isEmpty() ? betaWhatsNew : whatsNew; }
    public String sha256For(boolean betaOn) { return useBeta(betaOn) ? betaSha256 : sha256; }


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
                str(m.get("downloadUrlFallback")),
                str(m.get("whatsNew")),
                str(m.get("sha256")),
                strList(m.get("screenshots")),
                str(m.get("video")),
                str(m.get("icon")),
                m.get("beta") instanceof Map ? (Map<?, ?>) m.get("beta") : null);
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

package com.cjd.ziijhayhub;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * CJ Hub's modern dialog (v0.22): a custom Dialog with a 24dp
 * rounded card, iOS-style stacked pill buttons and a dimmed
 * background — no stock AlertDialog look anywhere in the Hub.
 * Colors resolve from the app theme attrs, so light, dark and
 * every accent choice work. Modeled on Wake's WakeDialog.
 *
 * The content sits in a scroll capped at 55% of the screen
 * height (less when many buttons need room), so a long Help
 * text scrolls inside the card while the title and buttons
 * stay pinned and visible on every phone size. Back and
 * tapping outside dismiss; dismissing only closes the card —
 * it never cancels work running behind it.
 */
public final class CjDialog {

    public enum Style { PRIMARY, SOFT, DESTRUCTIVE }

    public static final class Button {
        public final String text;
        public final Style style;
        public final Runnable onClick;
        /** True (default): tapping dismisses the dialog. */
        public boolean dismiss = true;

        public Button(String text, Style style, Runnable onClick) {
            this.text = text;
            this.style = style;
            this.onClick = onClick;
        }

        /** The dialog stays open after the tap (form actions). */
        public Button keepOpen() { dismiss = false; return this; }
    }

    private CjDialog() {}

    /** Title, any content view, stacked pill buttons. */
    public static Dialog show(Activity activity, String title,
                              View content, Button... buttons) {
        return show(activity, title, content, null, null, buttons);
    }

    /** Title, plain 15sp body text, stacked pill buttons. */
    public static Dialog showMessage(Activity activity,
            String title, String message, Button... buttons) {
        return showMessage(activity, title, message, null, null,
                buttons);
    }

    /** Plain-text dialog with cancel/dismiss hooks (for example
     *  marking a what's-new note as seen on any way out). */
    public static Dialog showMessage(Activity activity,
            String title, String message,
            Runnable onCancel, Runnable onDismiss,
            Button... buttons) {
        TextView body = new TextView(activity);
        body.setText(message);
        body.setTextSize(15);
        body.setLineSpacing(0, 1.15f);
        body.setTextColor(attr(activity, R.attr.appInk,
                Color.BLACK));
        return show(activity, title, body, onCancel, onDismiss,
                buttons);
    }

    public static Dialog show(Activity activity, String title,
                              View content,
                              Runnable onCancel,
                              Runnable onDismiss,
                              Button... buttons) {
        int ink = attr(activity, R.attr.appInk, Color.BLACK);
        int accentInk = attr(activity, R.attr.appAccentInk,
                Color.WHITE);
        int error = attr(activity, R.attr.appError, 0xFFE5484D);

        Dialog dialog = new Dialog(activity);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        if (onCancel != null) {
            dialog.setOnCancelListener(d -> onCancel.run());
        }
        if (onDismiss != null) {
            dialog.setOnDismissListener(d -> onDismiss.run());
        }

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.card_bg);
        root.setPadding(dp(activity, 22), dp(activity, 20),
                dp(activity, 22), dp(activity, 16));

        if (title != null && !title.isEmpty()) {
            TextView t = new TextView(activity);
            t.setText(title);
            t.setTextSize(19);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setTextColor(ink);
            root.addView(t, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (content != null) {
            CappedScrollView scroll = new CappedScrollView(
                    activity, scrollCap(activity, title, buttons));
            scroll.setFillViewport(true);
            View inner = unwrapScroll(content);
            scroll.addView(inner, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams clp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = dp(activity, 10);
            root.addView(scroll, clp);
        }
        for (Button b : buttons) {
            TextView btn = new TextView(activity);
            btn.setText(b.text);
            btn.setTextSize(16);
            btn.setTypeface(Typeface.DEFAULT_BOLD);
            btn.setGravity(Gravity.CENTER);
            btn.setPadding(dp(activity, 14), dp(activity, 13),
                    dp(activity, 14), dp(activity, 13));
            btn.setClickable(true);
            btn.setFocusable(true);
            switch (b.style) {
                case PRIMARY:
                    btn.setBackgroundResource(
                            R.drawable.btn_primary);
                    btn.setTextColor(accentInk);
                    break;
                case DESTRUCTIVE:
                    btn.setBackgroundResource(R.drawable.btn_soft);
                    btn.setTextColor(error);
                    break;
                default:
                    btn.setBackgroundResource(R.drawable.btn_soft);
                    btn.setTextColor(ink);
                    break;
            }
            btn.setOnClickListener(v -> {
                if (b.dismiss) dialog.dismiss();
                if (b.onClick != null) b.onClick.run();
            });
            UiAnim.pressable(btn);
            LinearLayout.LayoutParams blp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.topMargin = dp(activity, 10);
            root.addView(btn, blp);
        }

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(
                    new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.5f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setSoftInputMode(WindowManager.LayoutParams
                    .SOFT_INPUT_ADJUST_RESIZE);
            int screenW = activity.getResources()
                    .getDisplayMetrics().widthPixels;
            int width = Math.min(dp(activity, 420),
                    (int) (screenW * 0.9f));
            w.setLayout(width,
                    WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setWindowAnimations(
                    android.R.style.Animation_Dialog);
        }
        dialog.show();
        return dialog;
    }

    /** One tappable row for list / choice content inside the
     *  card: full-width soft pill, 15sp ink text. */
    public static TextView row(Activity activity, String text,
                               Runnable onClick) {
        TextView row = new TextView(activity);
        row.setText(text);
        row.setTextSize(15);
        row.setTextColor(attr(activity, R.attr.appInk,
                Color.BLACK));
        row.setBackgroundResource(R.drawable.btn_soft);
        row.setPadding(dp(activity, 14), dp(activity, 12),
                dp(activity, 14), dp(activity, 12));
        row.setClickable(true);
        row.setFocusable(true);
        if (onClick != null) {
            row.setOnClickListener(v -> onClick.run());
        }
        UiAnim.pressable(row);
        return row;
    }

    /** Content taller than the cap scrolls; the cap is 55% of
     *  the screen height, shrunk when the title and buttons
     *  need the room, so every button stays on screen. */
    private static int scrollCap(Activity activity, String title,
                                 Button... buttons) {
        int screenH = activity.getResources()
                .getDisplayMetrics().heightPixels;
        int cap = (int) (screenH * 0.55f);
        int chrome = dp(activity, 20 + 16 + 10)
                + (title == null || title.isEmpty()
                        ? 0 : dp(activity, 30))
                + buttons.length * dp(activity, 58);
        int room = (int) (screenH * 0.92f) - chrome;
        return Math.max(dp(activity, 120), Math.min(cap, room));
    }

    /** A caller that already wrapped its content in a
     *  ScrollView gets that child re-homed into the capped
     *  scroll, so scrolls never nest. */
    private static View unwrapScroll(View content) {
        if (content instanceof ScrollView) {
            ScrollView sv = (ScrollView) content;
            if (sv.getChildCount() == 1) {
                View child = sv.getChildAt(0);
                sv.removeView(child);
                return child;
            }
        }
        return content;
    }

    private static final class CappedScrollView
            extends ScrollView {
        private final int maxHeight;

        CappedScrollView(Activity activity, int maxHeight) {
            super(activity);
            this.maxHeight = maxHeight;
        }

        @Override protected void onMeasure(int w, int h) {
            super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(
                    maxHeight, View.MeasureSpec.AT_MOST));
        }
    }

    private static int attr(Activity a, int attrId, int fallback) {
        TypedValue tv = new TypedValue();
        return a.getTheme().resolveAttribute(attrId, tv, true)
                ? tv.data : fallback;
    }

    private static int dp(Activity a, int v) {
        return Math.round(v * a.getResources()
                .getDisplayMetrics().density);
    }
}

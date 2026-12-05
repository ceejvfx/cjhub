package com.cjd.ziijhayhub;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Bo, the little box mascot, in his welcoming pose for the Hub:
 * lid tipped open, both arms up, waving gently. Drawn with canvas
 * shapes only, like his sister-app selves in ZiiJhayHatch and
 * ZiiJhayPack.
 */
public class HubMascotView extends View {

    private static final int BODY = Color.rgb(0xF7, 0xC5, 0x6B);
    private static final int BODY_DARK = Color.rgb(0xE8, 0xA9, 0x3D);
    private static final int LID = Color.rgb(0x00, 0x7A, 0xFF);
    private static final int LID_DARK = Color.rgb(0x0A, 0x84, 0xFF);
    private static final int INK = Color.rgb(0x2B, 0x21, 0x18);

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();

    private ValueAnimator animator;
    private float t = 0f; // 0..1 loop
    private boolean scrollPaused;
    private boolean lifecyclePaused;

    public HubMascotView(Context context) {
        super(context);
    }

    public HubMascotView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    private void startAnimator() {
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(2400);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
        updateAnimatorRunState();
    }

    /** While the user scrolls, Bo holds still to keep frames smooth. */
    public void setScrollPaused(boolean paused) {
        if (scrollPaused == paused) return;
        scrollPaused = paused;
        updateAnimatorRunState();
    }

    /** While the app is in the background, Bo holds still. */
    public void setLifecyclePaused(boolean paused) {
        if (lifecyclePaused == paused) return;
        lifecyclePaused = paused;
        updateAnimatorRunState();
    }

    private void updateAnimatorRunState() {
        if (animator == null) return;
        if (scrollPaused || lifecyclePaused) {
            animator.pause();
        } else {
            animator.resume();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (animator == null) startAnimator();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        super.onDetachedFromWindow();
    }

    private float wave(float speed) {
        return (float) Math.sin(t * Math.PI * 2 * speed);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float u = Math.min(w, h) / 100f;
        if (u <= 0) return;

        float cx = w / 2f;
        float baseY = h / 2f + 34 * u;
        float bob = 1.5f * u * wave(1);

        float boxW = 62 * u;
        float boxH = 44 * u;
        float boxX = cx - boxW / 2f;
        float boxY = baseY - boxH + bob;

        // Arms, raised and waving.
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(BODY_DARK);
        paint.setStrokeWidth(5.5f * u);
        paint.setStrokeCap(Paint.Cap.ROUND);
        float waveL = wave(2) * 4 * u;
        float waveR = wave(2 + 0.0f) * -4 * u;
        canvas.drawLine(boxX + 2 * u, boxY + 16 * u,
                boxX - 11 * u, boxY - 4 * u + waveL, paint);
        canvas.drawLine(boxX + boxW - 2 * u, boxY + 16 * u,
                boxX + boxW + 11 * u, boxY - 4 * u + waveR, paint);

        // Body.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(BODY);
        rect.set(boxX, boxY, boxX + boxW, baseY + bob);
        canvas.drawRoundRect(rect, 9 * u, 9 * u, paint);
        paint.setColor(BODY_DARK);
        rect.set(boxX, baseY + bob - 10 * u, boxX + boxW, baseY + bob);
        canvas.drawRoundRect(rect, 9 * u, 9 * u, paint);
        paint.setColor(BODY);
        rect.set(boxX, baseY + bob - 14 * u, boxX + boxW, baseY + bob - 9 * u);
        canvas.drawRect(rect, paint);

        // Lid, tipped open to greet you.
        canvas.save();
        canvas.translate(boxX, boxY);
        canvas.rotate(-13);
        paint.setColor(LID);
        rect.set(-3 * u, -10 * u, boxW + 3 * u, 2 * u);
        canvas.drawRoundRect(rect, 6 * u, 6 * u, paint);
        paint.setColor(LID_DARK);
        rect.set(boxW / 2f - 5 * u, -10 * u, boxW / 2f + 5 * u, 2 * u);
        canvas.drawRect(rect, paint);
        canvas.restore();

        // Happy eyes (upward arcs).
        float eyeY = boxY + 23 * u;
        float eyeDX = 13 * u;
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(INK);
        paint.setStrokeWidth(2.6f * u);
        paint.setStrokeCap(Paint.Cap.ROUND);
        rect.set(cx - eyeDX - 4.5f * u, eyeY - 1 * u, cx - eyeDX + 4.5f * u, eyeY + 6 * u);
        canvas.drawArc(rect, 180, 180, false, paint);
        rect.set(cx + eyeDX - 4.5f * u, eyeY - 1 * u, cx + eyeDX + 4.5f * u, eyeY + 6 * u);
        canvas.drawArc(rect, 180, 180, false, paint);

        // Open smile.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(INK);
        float mouthY = boxY + 31 * u;
        path.reset();
        path.moveTo(cx - 7 * u, mouthY);
        path.quadTo(cx, mouthY + 11 * u, cx + 7 * u, mouthY);
        path.quadTo(cx, mouthY + 4.5f * u, cx - 7 * u, mouthY);
        canvas.drawPath(path, paint);
    }
}

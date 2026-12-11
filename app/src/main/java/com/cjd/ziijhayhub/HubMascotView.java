package com.cjd.ziijhayhub;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * The family mini mascot as the Hub's host, drawn from her
 * bundled happy portrait with canvas transforms only.
 *
 * She greets: a gentle bob and sway (her raised hand leads the
 * sway, so it reads as a wave), a small drawn sparkle that pulses
 * beside her hand, and happy little leg kicks now and then. One
 * ValueAnimator loop, transform properties only — cheap enough
 * for the weakest phones, and it holds still while the page
 * scrolls or the app is in the background.
 */
public class HubMascotView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();

    private Bitmap bmpHappy;

    private ValueAnimator animator;
    private float t = 0f; // 0..1 loop
    private boolean scrollPaused;
    private boolean lifecyclePaused;
    private boolean aggregatedVisible = true;

    public HubMascotView(Context context) {
        super(context);
        init();
    }

    public HubMascotView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        bmpHappy = BitmapFactory.decodeResource(getResources(), R.drawable.mini_happy);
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

    /** While the user scrolls, she holds still to keep frames smooth. */
    public void setScrollPaused(boolean paused) {
        if (scrollPaused == paused) return;
        scrollPaused = paused;
        updateAnimatorRunState();
    }

    /** While the app is in the background, she holds still. */
    public void setLifecyclePaused(boolean paused) {
        if (lifecyclePaused == paused) return;
        lifecyclePaused = paused;
        updateAnimatorRunState();
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        aggregatedVisible = isVisible;
        updateAnimatorRunState();
    }

    private void updateAnimatorRunState() {
        if (animator == null) return;
        if (scrollPaused || lifecyclePaused || !aggregatedVisible) {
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
        if (w <= 0 || h <= 0 || bmpHappy == null) return;

        float baseY = h * 0.97f + wave(1) * h * 0.010f;
        float sway = wave(1) * 2.1f; // the greeting sway; her raised hand leads it

        // Soft ground shadow.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x1A000000);
        canvas.drawOval(new RectF(w * 0.18f, h * 0.95f, w * 0.82f, h * 0.995f), paint);

        float charH = h * 0.95f;
        float charW = charH * (bmpHappy.getWidth() / (float) bmpHappy.getHeight());
        if (charW > w * 0.96f) {
            charW = w * 0.96f;
            charH = charW * (bmpHappy.getHeight() / (float) bmpHappy.getWidth());
        }
        RectF dst = new RectF(w / 2f - charW / 2f, baseY - charH, w / 2f + charW / 2f, baseY);

        canvas.save();
        canvas.rotate(sway, dst.centerX(), baseY);
        drawFigure(canvas, dst);
        canvas.restore();

        // A drawn sparkle pulsing beside her raised hand (the hand
        // sits at about 30% across, 33% down her portrait).
        float sx = dst.left + dst.width() * 0.245f;
        float sy = dst.top + dst.height() * 0.315f + wave(1) * dst.height() * 0.008f;
        float pulse = 0.75f + 0.25f * wave(2);
        drawSparkle(canvas, sx, sy, dst.width() * 0.045f * pulse);
        drawSparkle(canvas, sx + dst.width() * 0.10f, sy + dst.height() * 0.07f,
                dst.width() * 0.028f * (1.25f - pulse * 0.5f));
    }

    /** Two clipped slices so her legs can kick: the lower slice
     *  rotates a few degrees around the hip line while the upper
     *  slice, drawn second with a small overlap, hides the seam
     *  under her skirt. */
    private void drawFigure(Canvas canvas, RectF dst) {
        float seam = 0.745f;
        float seamY = dst.top + dst.height() * seam;
        float kick = (float) Math.sin(t * Math.PI * 4) * 2.4f;
        Rect src = new Rect(0, 0, bmpHappy.getWidth(), bmpHappy.getHeight());
        canvas.save();
        canvas.clipRect(dst.left - dst.width() * 0.1f, seamY,
                dst.right + dst.width() * 0.1f, dst.bottom + dst.height() * 0.05f);
        canvas.rotate(kick, dst.centerX(), seamY);
        canvas.drawBitmap(bmpHappy, src, dst, bitmapPaint);
        canvas.restore();
        canvas.save();
        canvas.clipRect(dst.left - dst.width() * 0.1f, dst.top - dst.height() * 0.02f,
                dst.right + dst.width() * 0.1f, seamY + dst.height() * 0.02f);
        canvas.drawBitmap(bmpHappy, src, dst, bitmapPaint);
        canvas.restore();
    }

    /** A small four-point star, drawn — never an emoji. */
    private void drawSparkle(Canvas canvas, float cx, float cy, float r) {
        if (r <= 0) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFD60A);
        path.reset();
        path.moveTo(cx, cy - r);
        path.quadTo(cx + r * 0.18f, cy - r * 0.18f, cx + r, cy);
        path.quadTo(cx + r * 0.18f, cy + r * 0.18f, cx, cy + r);
        path.quadTo(cx - r * 0.18f, cy + r * 0.18f, cx - r, cy);
        path.quadTo(cx - r * 0.18f, cy - r * 0.18f, cx, cy - r);
        canvas.drawPath(path, paint);
    }
}

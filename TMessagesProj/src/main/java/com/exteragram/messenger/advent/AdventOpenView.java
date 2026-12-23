package com.exteragram.messenger.advent;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.animation.OvershootInterpolator;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.Components.CubicBezierInterpolator;

import java.util.Random;

/** The box shakes, the lid flies off and the Grams jump out and land in front of it, counted one by one. */
public class AdventOpenView extends View {

    private static final int OPEN_AT = 1000;
    private static final int FLIGHT = 850;

    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint lightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path rays = new Path();
    private final RectF rect = new RectF();
    private final OvershootInterpolator overshoot = new OvershootInterpolator(1.8f);

    private Bitmap box, lid, gram;
    private int amount;
    private boolean special;
    private long startedAt;
    private boolean opened;
    private int landed;
    private float[] landX = new float[0], landY = new float[0], spin = new float[0];
    private int step;
    private Runnable whenDone;

    public AdventOpenView(Context context) {
        super(context);
        setBackgroundColor(AdventSheet.BACKGROUND);
        titlePaint.setColor(0xFFFFFFFF);
        titlePaint.setTypeface(AndroidUtilities.bold());
        titlePaint.setTextAlign(Paint.Align.CENTER);
        titlePaint.setTextSize(dp(40));
        textPaint.setColor(0xFFA5A5AF);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(dp(16));
    }

    public void start(int amount, boolean special, Runnable whenDone) {
        this.amount = amount;
        this.special = special;
        this.whenDone = whenDone;
        box = BitmapFactory.decodeResource(getResources(), special ? R.drawable.advent_gold_open : R.drawable.advent_box_open);
        lid = BitmapFactory.decodeResource(getResources(), special ? R.drawable.advent_gold_lid : R.drawable.advent_box_lid);
        gram = BitmapFactory.decodeResource(getResources(), R.drawable.advent_gram);
        final int count = Math.max(1, Math.min(amount, 14));
        landX = new float[count];
        landY = new float[count];
        spin = new float[count];
        final Random random = new Random();
        for (int i = 0; i < count; ++i) {
            landX[i] = count == 1 ? 0 : lerp(-1f, 1f, i / (float) (count - 1)) + (random.nextFloat() - .5f) * .08f;
            landY[i] = (i % 2 == 0 ? 0 : .5f) + random.nextFloat() * .3f;
            spin[i] = (random.nextFloat() - .5f) * 50;
        }
        // launch order differs from the left-to-right order of landing
        for (int i = count - 1; i > 0; --i) {
            final int j = random.nextInt(i + 1);
            final float x = landX[i], y = landY[i];
            landX[i] = landX[j]; landY[i] = landY[j];
            landX[j] = x; landY[j] = y;
        }
        step = count > 5 ? 70 : 230;
        opened = false;
        landed = 0;
        startedAt = SystemClock.elapsedRealtime();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // covers the sheet, never stretches it
        final int height = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(heightMeasureSpec) : 0;
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), height);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        final float r = Math.max(1, w * .75f);
        lightPaint.setShader(new RadialGradient(0, 0, r, new int[]{0xE6FFE7A3, 0x73FFC04F, 0x1FF08C2E, 0x00F08C2E}, new float[]{0, .28f, .62f, 1}, Shader.TileMode.CLAMP));
        rayPaint.setShader(new RadialGradient(0, 0, r, 0x50FFEDB5, 0x00FFD27A, Shader.TileMode.CLAMP));
        rays.rewind();
        for (int i = 0; i < 20; ++i) {
            final double a = 2 * Math.PI * i / 20, d = i % 2 == 0 ? .05 : .085;
            rays.moveTo(0, 0);
            rays.lineTo((float) (r * Math.cos(a - d)), (float) (r * Math.sin(a - d)));
            rays.lineTo((float) (r * Math.cos(a + d)), (float) (r * Math.sin(a + d)));
            rays.close();
        }
    }

    private static float part(long t, int from, int duration) {
        return Math.max(0, Math.min(1, (t - from) / (float) duration));
    }

    private void draw(Canvas canvas, Bitmap bitmap, float cx, float cy, float width, float rotation, float alpha) {
        if (bitmap == null || alpha <= 0) return;
        final float h = width * bitmap.getHeight() / bitmap.getWidth();
        rect.set(cx - width / 2, cy - h / 2, cx + width / 2, cy + h / 2);
        bitmapPaint.setAlpha((int) (255 * alpha));
        canvas.save();
        canvas.rotate(rotation, cx, cy);
        canvas.drawBitmap(bitmap, null, rect, bitmapPaint);
        canvas.restore();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (box == null) return;
        final long t = SystemClock.elapsedRealtime() - startedAt;
        final float w = getWidth(), h = getHeight(), cx = w / 2;
        final float size = Math.min(w * .58f, h * .42f);
        final float boxY = h * .54f;
        final float mouthY = boxY - size * .02f;
        final float groundY = boxY + size * .5f;
        final float open = CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation(part(t, OPEN_AT, 700));

        if (!opened && t >= OPEN_AT) {
            opened = true;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }

        if (open > 0) {
            canvas.save();
            canvas.translate(cx, mouthY);
            canvas.scale(open, open);
            lightPaint.setAlpha((int) (255 * open));
            canvas.drawCircle(0, 0, w * .75f, lightPaint);
            canvas.rotate(t / 90f);
            canvas.drawPath(rays, rayPaint);
            canvas.restore();
        }

        final float in = part(t, 0, 350);
        final float scale = lerp(.5f, 1f, overshoot.getInterpolation(in)) * (1 + .05f * (float) Math.sin(Math.PI * part(t, OPEN_AT, 260)));
        final float shake = part(t, 350, 150) * (1 - part(t, OPEN_AT - 60, 60));
        final float angle = (float) Math.sin(t / 32f) * 5f * shake * (.5f + .5f * part(t, 350, 600));
        canvas.save();
        canvas.rotate(angle, cx, groundY);
        canvas.scale(scale, scale, cx, groundY);
        draw(canvas, box, cx, boxY, size, 0, in);
        final float fly = part(t, OPEN_AT, 900);
        if (fly < 1) {
            final float up = CubicBezierInterpolator.EASE_OUT.getInterpolation(fly);
            draw(canvas, lid, cx + size * .55f * fly, boxY - size * .75f * up, size, 38 * fly, in * (1 - part(t, OPEN_AT + 500, 400)));
        }
        canvas.restore();

        int nowLanded = 0;
        final int count = landX.length;
        final float gramSize = count > 5 ? dp(34) : dp(46);
        final float spread = Math.min(w / 2 - gramSize, count > 5 ? w : gramSize * (count - 1) * .72f);
        for (int i = 0; i < count; ++i) {
            final int from = OPEN_AT + 260 + i * step;
            final float p = part(t, from, FLIGHT);
            if (p <= 0) continue;
            final float toX = cx + landX[i] * spread, toY = groundY + dp(6) + landY[i] * dp(26);
            final float peak = size * (.95f + .18f * (i % 3));
            float y = lerp(mouthY, toY, p * p) - peak * 4 * p * (1 - p);
            if (p >= 1) {
                nowLanded++;
                y = toY - dp(12) * (float) Math.abs(Math.sin(Math.PI * part(t, from + FLIGHT, 260))) * (1 - part(t, from + FLIGHT, 260));
            }
            draw(canvas, gram, lerp(cx, toX, p), y, gramSize * lerp(.35f, 1f, Math.min(1, p * 2.2f)), spin[i] * (1 - p) * 6 + spin[i] * .3f, Math.min(1, p * 8));
        }
        if (nowLanded > landed) {
            landed = nowLanded;
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }

        final int firstLanding = OPEN_AT + 260 + FLIGHT, end = firstLanding + (count - 1) * step;
        if (landed > 0) {
            final int shown = landed == count ? amount : Math.round(amount * landed / (float) count);
            final float appear = overshoot.getInterpolation(part(t, firstLanding, 300));
            final float bump = 1 + .1f * (float) Math.sin(Math.PI * part(t, firstLanding + (landed - 1) * step, 200));
            final float titleY = h * .13f;
            canvas.save();
            canvas.scale(appear * bump, appear * bump, cx, titleY);
            canvas.drawText("+" + shown + " Gram", cx, titleY + dp(14), titlePaint);
            canvas.restore();
            textPaint.setAlpha((int) (255 * part(t, end + 150, 300)));
            canvas.drawText(AdventApi.tr("Уже на твоём балансе", "Already on your balance"), cx, titleY + dp(44), textPaint);
        }
        if (t >= end + 300 && whenDone != null) {
            final Runnable done = whenDone;
            whenDone = null;
            post(done);
        }
        if (getVisibility() == VISIBLE) postInvalidateOnAnimation();
    }
}

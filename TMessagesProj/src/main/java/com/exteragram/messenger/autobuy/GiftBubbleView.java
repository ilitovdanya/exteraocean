package com.exteragram.messenger.autobuy;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.ImageReceiver;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.RLottieDrawable;
import org.telegram.ui.Stars.StarsIntroActivity;

/** A gift in a glowing glass bubble. The glow takes the gift's own colour. */
class GiftBubbleView extends View {

    private static final float GLOW = 1.42f;

    private final ImageReceiver image = new ImageReceiver(this);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG), bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG),
            basePaint = new Paint(Paint.ANTI_ALIAS_FLAG), lightPaint = new Paint(Paint.ANTI_ALIAS_FLAG), edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int size;
    private final ObjectAnimator floating;
    private int color = AutoBuyUi.accent();
    private boolean colorReady;
    private int shaderColor;
    private boolean shaderDark;
    private int base = Theme.key_windowBackgroundGray;

    GiftBubbleView(Context context, TLRPC.Document document, int sizeDp, int floatDelay) {
        super(context);
        size = dp(sizeDp);
        StarsIntroActivity.setGiftImage(image, document, Math.round(sizeDp * .72f));
        edgePaint.setStyle(Paint.Style.STROKE);
        floating = ObjectAnimator.ofFloat(this, View.TRANSLATION_Y, -dpf2(3), dpf2(3));
        floating.setDuration(2200 + floatDelay);
        floating.setRepeatMode(ValueAnimator.REVERSE);
        floating.setRepeatCount(ValueAnimator.INFINITE);
        floating.setInterpolator(new AccelerateDecelerateInterpolator());
    }

    /** The view is larger than the bubble: the glow needs room. */
    static int viewSize(int sizeDp) {
        return Math.round(sizeDp * GLOW);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int s = Math.round(size * GLOW);
        setMeasuredDimension(s, s);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        image.onAttachedToWindow();
        floating.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        floating.cancel();
        image.onDetachedFromWindow();
    }

    private void pickColor() {
        if (colorReady || !(image.getDrawable() instanceof RLottieDrawable)) return;
        final Bitmap bitmap = ((RLottieDrawable) image.getDrawable()).getAnimatedBitmap();
        if (bitmap == null || bitmap.isRecycled()) return;
        final int picked = vividColor(bitmap);
        if (picked == 0) return;
        colorReady = true;
        final ValueAnimator animator = ValueAnimator.ofArgb(color, picked);
        animator.setDuration(320);
        animator.addUpdateListener(a -> {
            color = (int) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    /** The average of the saturated pixels, made light enough to glow; 0 while the picture is empty. */
    static int vividColor(Bitmap bitmap) {
        final int w = bitmap.getWidth(), h = bitmap.getHeight(), step = Math.max(1, w / 28);
        double r = 0, g = 0, b = 0, sum = 0, seen = 0;
        final float[] hsv = new float[3];
        for (int y = step / 2; y < h; y += step) {
            for (int x = step / 2; x < w; x += step) {
                final int c = bitmap.getPixel(x, y);
                if (Color.alpha(c) < 128) continue;
                seen++;
                Color.colorToHSV(c, hsv);
                final double weight = hsv[1] * hsv[1] * hsv[2];
                r += Color.red(c) * weight;
                g += Color.green(c) * weight;
                b += Color.blue(c) * weight;
                sum += weight;
            }
        }
        if (seen < 20) return 0;
        if (sum / seen < .02) return AutoBuyUi.accent(); // a gray or white gift
        Color.RGBToHSV((int) (r / sum), (int) (g / sum), (int) (b / sum), hsv);
        hsv[1] = Math.max(.5f, Math.min(.78f, hsv[1]));
        hsv[2] = Math.max(.82f, hsv[2]);
        return Color.HSVToColor(hsv);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        pickColor();
        final boolean dark = AutoBuyUi.dark();
        final float c = getWidth() / 2f, r = size / 2f;
        if (shaderColor != color || shaderDark != dark) {
            shaderColor = color;
            shaderDark = dark;
            final float outer = r * GLOW;
            glowPaint.setShader(new RadialGradient(c, c, outer, new int[]{a(.5f), a(.46f), a(.14f), a(0)},
                    new float[]{0, r * .94f / outer, (r + (outer - r) * .48f) / outer, 1}, Shader.TileMode.CLAMP));
            bodyPaint.setShader(new RadialGradient(c, c, r, new int[]{a(dark ? .14f : .10f), a(dark ? .14f : .10f), a(dark ? .52f : .44f)},
                    new float[]{0, .4f, 1}, Shader.TileMode.CLAMP));
            lightPaint.setShader(new RadialGradient(c - r * .36f, c - r * .52f, r * .95f,
                    new int[]{dark ? 0x73FFFFFF : 0xD9FFFFFF, dark ? 0x1FFFFFFF : 0x40FFFFFF, 0x00FFFFFF}, new float[]{0, .46f, 1}, Shader.TileMode.CLAMP));
            edgePaint.setColor(dark ? 0x59FFFFFF : 0xB0FFFFFF);
            edgePaint.setStrokeWidth(dpf2(dark ? 1.2f : 1.5f));
        }
        canvas.drawCircle(c, c, r * GLOW, glowPaint);
        // the glow stays outside: under the glass is the screen itself
        basePaint.setColor(ColorUtils.blendARGB(Theme.getColor(base), 0xFFFFFFFF, dark ? 0f : .55f));
        canvas.drawCircle(c, c, r, basePaint);
        canvas.drawCircle(c, c, r, bodyPaint);
        canvas.drawCircle(c, c, r, lightPaint);
        final float s = size * .72f;
        image.setImageCoords(c - s / 2, c - s / 2, s, s);
        image.draw(canvas);
        canvas.drawCircle(c, c, r - edgePaint.getStrokeWidth() / 2, edgePaint);
    }

    GiftBubbleView onSheet() {
        base = Theme.key_dialogBackground;
        return this;
    }

    private int a(float alpha) {
        return ColorUtils.setAlphaComponent(color, Math.round(alpha * 255));
    }
}

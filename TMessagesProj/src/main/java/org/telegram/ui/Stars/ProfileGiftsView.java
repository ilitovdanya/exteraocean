package org.telegram.ui.Stars;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;
import static org.telegram.ui.Stars.StarsController.findAttribute;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.ButtonBounce;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.ProfileActivity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

public class ProfileGiftsView extends View implements NotificationCenter.NotificationCenterDelegate {

    private final int currentAccount;
    private final long dialogId;
    private final View avatarContainer;
    private final ProfileActivity.AvatarImageView avatarImage;
    private final Theme.ResourcesProvider resourcesProvider;

    private boolean active = true;
    public void setActive(boolean f) {
        this.active = f;
    }

    public ProfileGiftsView(Context context, int currentAccount, long dialogId, @NonNull View avatarContainer, ProfileActivity.AvatarImageView avatarImage, Theme.ResourcesProvider resourcesProvider) {
        super(context);

        this.currentAccount = currentAccount;
        this.dialogId = dialogId;

        this.avatarContainer = avatarContainer;
        this.avatarImage = avatarImage;

        this.resourcesProvider = resourcesProvider;
    }

    public float expandProgress, collapseProgress;
    public boolean isOpening;

    public void setExpandProgress(float progress) {
        if (this.expandProgress != progress) {
            this.expandProgress = progress;
            invalidate();
        }
    }

    public void setCollapseProgress(float progress, boolean isOpening) {
        this.isOpening = isOpening;
        float newProgress = Utilities.clamp01((progress - 0.3f) / 0.7f);
        if (this.collapseProgress != newProgress) {
            this.collapseProgress = newProgress;
            invalidate();
        }
    }

    private float actionBarProgress;

    public void setActionBarActionMode(float progress) {
//        if (Theme.isCurrentThemeDark()) {
//            return;
//        }
        actionBarProgress = progress;
        invalidate();
    }


    private float left, right, cy;
    private float expandY, maxExpandY;
    private final AnimatedFloat rightAnimated = new AnimatedFloat(this, 0, 350, CubicBezierInterpolator.EASE_OUT_QUINT);

    public void setBounds(float left, float right, float cy, boolean animated, int maxExpandY) {
        boolean changed = Math.abs(left - this.left) > 0.1f || Math.abs(right - this.right) > 0.1f || Math.abs(cy - this.cy) > 0.1f;
        this.left = left;
        this.right = right;
        if (!animated) {
            this.rightAnimated.set(this.right, true);
        }
        this.cy = cy;
        this.maxExpandY = maxExpandY + cy;
        if (changed) {
            invalidate();
        }
    }

    public void setExpandCoords(float y) {
        this.expandY = y;
        invalidate();
    }

    private float progressToInsets = 1f;

    public void setProgressToStoriesInsets(float progressToInsets) {
        if (this.progressToInsets == progressToInsets) {
            return;
        }
        this.progressToInsets = progressToInsets;
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();

        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.starUserGiftsLoaded);
        getViewTreeObserver().addOnPreDrawListener(lensPreDraw);

        for (Gift gift : gifts) {
            gift.emojiDrawable.addView(this);
        }

        update();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();

        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.starUserGiftsLoaded);
        getViewTreeObserver().removeOnPreDrawListener(lensPreDraw);
        lensBitmap = null;
        lensCanvas = null;
        lensWanted = false;

        for (Gift gift : gifts) {
            gift.emojiDrawable.removeView(this);
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.starUserGiftsLoaded) {
            if ((long) args[0] == dialogId) {
                update();
            }
        }
    }

    public final class Gift {

        public final long id;
        public final TLRPC.Document document;
        public final long documentId;
        public final int color;
        public final String slug;
        private StarsReactionsSheet.Particles particles;

        public int position = -1;

        public Gift(TL_stars.TL_starGiftUnique gift) {
            id = gift.id;
            document = gift.getDocument();
            documentId = document == null ? 0 : document.id;
            final TL_stars.starGiftAttributeBackdrop backdrop = findAttribute(gift.attributes, TL_stars.starGiftAttributeBackdrop.class);
            color = backdrop.center_color | 0xFF000000;
            slug = gift.slug;
            initParticles();
        }

        public Gift(TLRPC.TL_emojiStatusCollectible status) {
            id = status.collectible_id;
            document = null;
            documentId = status.document_id;
            color = status.center_color | 0xFF000000;
            slug = status.slug;
            initParticles();
        }

        private void initParticles() {
            particles = new StarsReactionsSheet.Particles(StarsReactionsSheet.Particles.TYPE_RADIAL, 6);
            final float gsz = dp(36);
            particles.bounds.set(-gsz / 2.0f, -gsz / 2.0f, gsz / 2.0f, gsz / 2.0f);
        }

        public boolean equals(Gift b) {
            return b != null && b.id == id;
        }

        public RadialGradient gradient;
        public final Matrix gradientMatrix = new Matrix();
        public Paint gradientPaint;
        public AnimatedEmojiDrawable emojiDrawable;
        public AnimatedFloat animatedFloat;

        public final RectF bounds = new RectF();
        public final ButtonBounce bounce = new ButtonBounce(ProfileGiftsView.this);

        // ExteraOcean "Profile v2": floating water-drop bubble state
        public float bx, by, bvx, bvy;
        public float prevX, prevY;
        public boolean placed, returning;
        public float seed = (float) (Math.random() * 100f);
        public float press;
        public float stretch = 1f, stretchV, angle;
        public float tilt;                                  // gift leans into the drag
        public float dX, dY, dR, dSx = 1f, dSy = 1f, dAlpha; // last drawn drop (for the lens pass)
        public boolean dLens;
        public float depth = 1f;                            // ring depth: -1 behind the avatar .. 1 in front

        public void copy(Gift b) {
            gradient = b.gradient;
            emojiDrawable = b.emojiDrawable;
            gradientPaint = b.gradientPaint;
            animatedFloat = b.animatedFloat;
            particles = b.particles;
            position = b.position;
            bx = b.bx; by = b.by; bvx = b.bvx; bvy = b.bvy; prevX = b.prevX; prevY = b.prevY;
            placed = b.placed; returning = b.returning; seed = b.seed; press = b.press;
            stretch = b.stretch; stretchV = b.stretchV; angle = b.angle; tilt = b.tilt;
        }

        private int smokeColor;
        private Paint smokePuffPaint;

        private int withAlpha(float a) {
            return ((int) (Utilities.clamp(a, 1f, 0f) * 0xFF) << 24) | (smokeColor & 0xFFFFFF);
        }

        /** Coloured smoke inside the drop (same look as ExteraOcean Desktop). Drawn in drop space, radius B. */
        private void drawSmoke(Canvas canvas, float B, float amount, float alpha) {
            if (amount <= 0.01f || alpha <= 0f) return;
            if (smokePuffPaint == null) initSmoke();
            canvas.saveLayerAlpha(-B, -B, B, B, (int) (0xFF * alpha * Math.min(1f, amount * 1.1f)));
            drawSmokeBody(canvas, B, amount);
            canvas.restore();
        }

        private void initSmoke() {
            {
                final float[] hsv = new float[3];
                Color.colorToHSV(color, hsv);
                hsv[1] = Math.min(1f, hsv[1] * 1.1f);
                hsv[2] = Math.max(hsv[2], 170f / 255f);
                smokeColor = Color.HSVToColor(hsv);
                smokePuffPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                smokePuffPaint.setShader(new RadialGradient(0, 0, 100f,
                        new int[]{ withAlpha(1f), withAlpha(0.6f), withAlpha(0f) },
                        new float[]{ 0f, 0.5f, 1f }, Shader.TileMode.CLAMP));
            }
        }

        private void drawSmokeBody(Canvas canvas, float B, float amount) {
            smokeClip.rewind();
            smokeClip.addCircle(0, 0, B, Path.Direction.CW);
            canvas.clipPath(smokeClip);

            // an uneven band of smoke all along the edge...
            final float lo = Math.min(0.9f - 0.3f * amount, 0.89f);
            smokeBandPaint.setShader(new RadialGradient(0, 0, B,
                    new int[]{ withAlpha(0f), withAlpha(0f), withAlpha(0.35f * amount), withAlpha(0.2f * amount) },
                    new float[]{ 0f, lo, 0.93f, 1f }, Shader.TileMode.CLAMP));
            canvas.drawCircle(0, 0, B, smokeBandPaint);

            // ...and soft puffs drifting slowly around it
            final float t = (SystemClock.uptimeMillis() % 3_600_000L) / 1000f;
            long state = ((long) (seed * 1000f) * 9301L + 49297L) & 0xFFFFFFFFL;
            final float[] rnd = new float[8];
            for (int k = 0; k < 12; ++k) {
                for (int j = 0; j < rnd.length; ++j) {
                    state = (state * 1664525L + 1013904223L) & 0xFFFFFFFFL;
                    rnd[j] = (state >> 8) / (float) (1 << 24);
                }
                final float a0 = (float) ((k + (rnd[0] - 0.5f) * 0.9f) / 12f * 2 * Math.PI);
                final float speed = (rnd[1] - 0.5f) * 0.3f;
                final float phase = rnd[2] * 6f;
                final float puffSize = (0.14f + rnd[3] * 0.18f) * (0.8f + 0.7f * amount);
                final float a = 0.55f + rnd[4] * 0.4f;
                final float sx = 1.4f + rnd[5] * 0.9f;
                final float sy = 0.6f + rnd[6] * 0.4f;
                final float tiltR = (rnd[7] - 0.5f) * 0.7f;

                final float ang = (float) (a0 + t * speed + Math.sin(t * 0.5f + phase) * 0.3f);
                final float dist = B * (float) (0.92f - 0.1f * amount + 0.08f * Math.sin(t * 0.7f + phase * 1.7f));
                final float puff = B * puffSize * (float) (0.85f + 0.2f * Math.sin(t * 0.9f + phase)) * 1.6f;
                canvas.save();
                canvas.translate((float) Math.cos(ang) * dist, (float) Math.sin(ang) * dist);
                canvas.rotate((float) Math.toDegrees(ang + Math.PI / 2 + tiltR));
                canvas.scale(sx * puff / 100f, sy * puff / 100f);
                smokePuffPaint.setAlpha((int) (0xFF * a));
                canvas.drawCircle(0, 0, 100f, smokePuffPaint);
                canvas.restore();
            }

            // keep the middle clear: the gift must stay visible
            smokeMaskPaint.setShader(new RadialGradient(0, 0, B,
                    new int[]{ 0xFF000000, 0xFF000000, 0x66000000, 0x00000000 },
                    new float[]{ 0f, 0.62f - 0.3f * amount, 0.86f - 0.12f * amount, 1f }, Shader.TileMode.CLAMP));
            canvas.drawCircle(0, 0, B, smokeMaskPaint);
        }

        /** Plain round bubble like ExteraOcean Desktop: clear, tinted with the backdrop colour, smoke inside, thin coloured rim. */
        public void drawBubble(Canvas canvas, float cx, float cy, float radius, float giftSize, float wobble, float alpha, float smoke) {
            if (alpha <= 0.0f || radius <= 0f) return;
            final float B = radius;
            // jelly as on desktop: a little longer along the motion, a little thinner across
            final float sx = stretch, sy = 1f - 0.6f * (stretch - 1f);
            final float hit = radius * Math.max(sx, sy);
            bounds.set(cx - hit - dp(4), cy - hit - dp(4), cx + hit + dp(4), cy + hit + dp(4));
            if (smokePuffPaint == null) initSmoke();
            final int c = smokeColor;

            canvas.save();
            canvas.translate(cx, cy);
            canvas.save();
            canvas.rotate(angle);
            canvas.scale(sx, sy);

            // clear glass, barely tinted
            bubbleFillPaint.setShader(new RadialGradient(0, 0, B,
                    new int[]{ withAlpha(0.10f), withAlpha(0.06f), withAlpha(0f) },
                    new float[]{ 0f, 0.6f, 1f }, Shader.TileMode.CLAMP));
            bubbleFillPaint.setAlpha((int) (0xFF * alpha));
            canvas.drawCircle(0, 0, B, bubbleFillPaint);

            // coloured smoke inside the edge: a little at rest, a lot when held
            drawSmoke(canvas, B, smoke, alpha);
            canvas.restore();

            // the gift
            if (emojiDrawable != null) {
                final int half = (int) (giftSize / 2f);
                canvas.save();
                smokeClip.rewind(); // the gift never sticks out of its bubble
                smokeClip.addCircle(0, 0, B * Math.min(sx, sy) * 0.98f, Path.Direction.CW);
                canvas.clipPath(smokeClip);
                emojiDrawable.setBounds(-half, -half, half, half);
                emojiDrawable.setAlpha((int) (0xFF * alpha));
                emojiDrawable.draw(canvas);
                canvas.restore();
            }

            canvas.save();
            canvas.rotate(angle);
            canvas.scale(sx, sy);
            // soft glow along the inner edge, in the backdrop colour
            bubbleFillPaint.setShader(new RadialGradient(0, 0, B,
                    new int[]{ withAlpha(0f), withAlpha(0f), withAlpha(0.28f * (1f - 0.7f * smoke)), withAlpha(0.62f * (1f - 0.5f * smoke)), withAlpha(0.75f) },
                    new float[]{ 0f, 0.62f, 0.86f, 0.97f, 1f }, Shader.TileMode.CLAMP));
            bubbleFillPaint.setAlpha((int) (0xFF * alpha));
            canvas.drawCircle(0, 0, B, bubbleFillPaint);
            // thin rim in the colour
            final float w = Math.max(dpf2(1f), B / 24f);
            bubbleRimPaint.setStrokeWidth(w);
            bubbleRimPaint.setColor(c);
            bubbleRimPaint.setAlpha((int) (0xFF * 0.85f * alpha));
            canvas.drawCircle(0, 0, B - w / 2f, bubbleRimPaint);
            canvas.restore();

            canvas.restore();
        }

        public void draw(
                Canvas canvas,
                float cx, float cy,
                float ascale, float rotate,
                float alpha,
                float gradientAlpha
        ) {
            if (alpha <= 0.0f) return;
            final float gsz = dp(45);
            bounds.set(cx - gsz / 2, cy - gsz / 2, cx + gsz / 2, cy + gsz / 2);
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(rotate);
            final float scale = ascale * bounce.getScale(0.1f);
            canvas.scale(scale, scale);
            particles.process();
            particles.draw(canvas, color, alpha);
            if (gradientPaint != null) {
                gradientPaint.setAlpha((int) (0xFF * alpha * gradientAlpha));
                canvas.drawRect(-gsz / 2.0f, -gsz / 2.0f, gsz / 2.0f, gsz / 2.0f, gradientPaint);
            }
            if (emojiDrawable != null) {
                final int sz = dp(24);
                emojiDrawable.setBounds(-sz / 2, -sz / 2, sz / 2, sz / 2);
                emojiDrawable.setAlpha((int) (0xFF * alpha));
                emojiDrawable.draw(canvas);
            }
            canvas.restore();
        }
    }

    // ExteraOcean "Profile v2": pinned gifts float around the avatar in water-drop bubbles and can be dragged
    private static final float BUBBLE_RADIUS_DP = 25f;   // idle drop radius
    private static final float GIFT_SIZE_DP = 30f;       // idle gift size inside the drop
    private static final float PRESS_SCALE = 1.7f;       // drop grows this much while held / dragged
    private static final float POP_SCALE = 2.5f;         // drop that swims onto the avatar
    private float dropBase;
    private final Paint dropBodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dropCausticPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dropShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dropRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dropHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF highlightRect = new RectF();
    private final Path smokeClip = new Path();
    private final Paint bubbleFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    {
        bubbleRimPaint.setStyle(Paint.Style.STROKE);
    }
    private final Paint smokeBandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint smokeMaskPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    {
        smokeMaskPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
    }
    private static final float RING_PERIOD = 14f;      // s for one turn around the avatar (as on desktop)
    private static final float RING_X = 3.0f;          // ring half-width, in avatar radii
    private static final float RING_Y = 0.95f;         // ring half-height, in avatar radii
    private static final float BACK_SCALE = 0.74f;     // a bubble behind the avatar
    private static final float BACK_ALPHA = 0.5f;
    private float ring;
    private boolean ringLaidOut;
    private float ringClipBottom;
    private static final float SMOKE_IDLE = 0.45f;     // smoke at rest; held / popped drops fill up to 1

    private void ensureDropShaders() {
        if (dropBase > 0) return;
        final float B = dropBase = dp(50);
        dropBodyPaint.setShader(new RadialGradient(0, 0, B,
                new int[]{ 0x14FFFFFF, 0x0AFFFFFF, 0x1A000000, 0x55000000, 0x80000000, 0x40FFFFFF },
                new float[]{ 0f, 0.55f, 0.74f, 0.88f, 0.97f, 1f }, Shader.TileMode.CLAMP));
        dropCausticPaint.setShader(new RadialGradient(B * 0.34f, B * 0.44f, B * 0.62f,
                new int[]{ 0x4CFFFFFF, 0x14FFFFFF, 0x00FFFFFF },
                new float[]{ 0f, 0.5f, 1f }, Shader.TileMode.CLAMP));
        dropShadowPaint.setShader(new RadialGradient(0, 0, B * 1.08f,
                new int[]{ 0x33000000, 0x22000000, 0x00000000 },
                new float[]{ 0f, 0.75f, 1f }, Shader.TileMode.CLAMP));
        dropRimPaint.setStyle(Paint.Style.STROKE);
        dropRimPaint.setStrokeWidth(B * 0.03f);
        dropRimPaint.setColor(0xFFFFFFFF);
        dropHighlightPaint.setColor(0xFFFFFFFF);
    }

    // ExteraOcean "Profile v2": real refraction. A small snapshot of what is under the drops is taken in
    // onPreDraw (we draw nothing while it is taken) and drawn inside every drop through a lens mesh:
    // magnified in the middle, squeezed towards the rim, following the drop's stretch and rotation.
    private static final float LENS_SCALE = 0.5f;
    private static final float LENS_K = 0.72f;   // part of the radius the drop "sees" (smaller = stronger lens)
    private static final int MESH_W = 56;
    private Bitmap lensBitmap;
    private Canvas lensCanvas;
    private float lensOffX, lensOffY;
    private long lastLensCapture;
    private boolean capturingLens, lensWanted, lensFast, lensBroken = true; // refraction off: plain bubbles like desktop
    private final int[] lensLocSelf = new int[2], lensLocRoot = new int[2];
    private float[] meshVerts;
    private final Paint lensPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path lensPath = new Path(), lensTmpPath = new Path();
    private final Matrix lensMatrix = new Matrix();
    private final RectF lensRect = new RectF();

    private final ViewTreeObserver.OnPreDrawListener lensPreDraw = () -> {
        if (lensWanted && !lensBroken && bubblesEnabled()) {
            final long now = SystemClock.uptimeMillis();
            if (now - lastLensCapture >= (lensFast ? 40 : 160)) {
                lastLensCapture = now;
                captureLens();
            }
        }
        return true;
    };

    private View lensRoot() {
        final ViewParent p = getParent();
        if (!(p instanceof View)) return null;
        final ViewParent pp = p.getParent();
        return pp instanceof View ? (View) pp : null;
    }

    private void captureLens() {
        final View root = lensRoot();
        if (root == null || root.getWidth() <= 0 || root.getHeight() <= 0) return;
        final int bw = Math.max(1, (int) (root.getWidth() * LENS_SCALE));
        final int bh = Math.max(1, (int) (root.getHeight() * LENS_SCALE));
        try {
            if (lensBitmap == null || lensBitmap.getWidth() != bw || lensBitmap.getHeight() != bh) {
                lensBitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                lensCanvas = new Canvas(lensBitmap);
            }
            getLocationInWindow(lensLocSelf);
            root.getLocationInWindow(lensLocRoot);
            lensOffX = lensLocSelf[0] - lensLocRoot[0];
            lensOffY = lensLocSelf[1] - lensLocRoot[1];
            lensBitmap.eraseColor(Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider));
            lensCanvas.save();
            lensCanvas.scale(LENS_SCALE, LENS_SCALE);
            capturingLens = true;
            try {
                root.draw(lensCanvas);
            } finally {
                capturingLens = false;
                lensCanvas.restore();
            }
        } catch (Throwable e) {
            // e.g. hardware bitmaps can't be drawn in software: keep the drops without refraction
            lensBroken = true;
            lensBitmap = null;
            lensCanvas = null;
        }
    }

    private void drawLens(Canvas canvas, boolean top) {
        if (lensBitmap == null || lensBroken) return;
        lensPath.rewind();
        boolean any = false;
        for (int i = 0; i < gifts.size(); ++i) {
            final Gift g = gifts.get(i);
            if (!g.dLens || isTopDrop(g) != top) continue;
            any = true;
            lensRect.set(-g.dR * g.dSx, -g.dR * g.dSy, g.dR * g.dSx, g.dR * g.dSy);
            lensTmpPath.rewind();
            lensTmpPath.addOval(lensRect, Path.Direction.CW);
            lensMatrix.setRotate(g.angle);
            lensMatrix.postTranslate(g.dX, g.dY);
            lensTmpPath.transform(lensMatrix);
            lensPath.addPath(lensTmpPath);
        }
        if (!any) return;

        final int bw = lensBitmap.getWidth(), bh = lensBitmap.getHeight();
        final int mh = Math.max(8, Math.round(MESH_W * (float) bh / bw));
        final int n = (MESH_W + 1) * (mh + 1) * 2;
        if (meshVerts == null || meshVerts.length != n) meshVerts = new float[n];
        int k = 0;
        for (int yi = 0; yi <= mh; ++yi) {
            final float py = (yi * (float) bh / mh) / LENS_SCALE - lensOffY;
            for (int xi = 0; xi <= MESH_W; ++xi) {
                final float px = (xi * (float) bw / MESH_W) / LENS_SCALE - lensOffX;
                float dx = px, dy = py;
                for (int i = 0; i < gifts.size(); ++i) {
                    final Gift g = gifts.get(i);
                    if (!g.dLens || isTopDrop(g) != top) continue;
                    final float R = g.dR;
                    final float reach = R * Math.max(g.dSx, g.dSy) * 1.3f;
                    final float qx = px - g.dX, qy = py - g.dY;
                    if (Math.abs(qx) > reach || Math.abs(qy) > reach) continue;
                    final double a = Math.toRadians(g.angle);
                    final float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                    float lx = (qx * ca + qy * sa) / g.dSx;
                    float ly = (-qx * sa + qy * ca) / g.dSy;
                    final float rs = (float) Math.hypot(lx, ly);
                    final float Rs = R * LENS_K;
                    if (rs >= Rs * 1.6f) continue;
                    if (rs < 0.001f) { dx = g.dX; dy = g.dY; break; }
                    final float rd = rs <= Rs
                            ? R * (float) Math.pow(rs / Rs, 0.8)
                            : AndroidUtilities.lerp(R, rs, (rs - Rs) / (0.6f * Rs));
                    final float f = rd / rs;
                    lx *= f * g.dSx;
                    ly *= f * g.dSy;
                    dx = g.dX + lx * ca - ly * sa;
                    dy = g.dY + lx * sa + ly * ca;
                    break;
                }
                meshVerts[k++] = dx;
                meshVerts[k++] = dy;
            }
        }
        canvas.save();
        canvas.clipPath(lensPath);
        canvas.drawBitmapMesh(lensBitmap, MESH_W, mh, meshVerts, 0, null, 0, lensPaint);
        canvas.restore();
    }

    /** Layer above the avatar: ProfileActivity adds it to the header after the avatar (with a higher Z). */
    public final View topLayer;
    {
        topLayer = new View(getContext()) {
            @Override
            protected void onDraw(@NonNull Canvas canvas) {
                if (capturingLens || !bubblesEnabled()) return;
                drawTopDrops(canvas);
            }
        };
        topLayer.setWillNotDraw(false);
    }

    private boolean isTopDrop(Gift g) {
        return g == draggingGift || g == popGift || g.returning;
    }

    private void drawTopDrops(Canvas canvas) {
        if (gifts.isEmpty() || expandProgress >= 1.0f || collapseProgress <= 0f) return;
        // same coordinate space: both views fill the header container
        canvas.save();
        canvas.translate(getX() - topLayer.getX(), getY() - topLayer.getY());
        drawLens(canvas, true);
        // ring bubbles in front of the avatar: clipped to the header like the ones behind it,
        // and gone as soon as the header is scrolled away
        if (ringLaidOut) {
            canvas.save();
            canvas.clipRect(0, 0, getWidth(), ringClipBottom);
            for (int i = 0; i < gifts.size(); ++i) {
                final Gift gift = gifts.get(i);
                if (!isTopDrop(gift) && gift.depth >= 0f) drawDrop(canvas, gift);
            }
            canvas.restore();
        }
        for (int order = 1; order < 4; ++order) {
            for (int i = 0; i < gifts.size(); ++i) {
                final Gift gift = gifts.get(i);
                final int o = gift == draggingGift ? 3 : gift == popGift ? 2 : gift.returning ? 1 : 0;
                if (o != order) continue;
                drawDrop(canvas, gift);
            }
        }
        canvas.restore();
    }

    private float lastPop;

    private void drawDrop(Canvas canvas, Gift gift) {
        final float r = dp(BUBBLE_RADIUS_DP);
        final float grow = growOf(gift, lastPop);
        final float giftSize = dp(GIFT_SIZE_DP) * (gift.dR / r); // same share of the bubble at any size
        final float wobble = gift.dSx / Math.max(0.01f, gift.stretch);
        gift.drawBubble(canvas, gift.dX, gift.dY, gift.dR, giftSize, wobble, gift.dAlpha, lerp(SMOKE_IDLE, 1f, grow));
    }

    private long lastFrameTime;
    private Gift draggingGift;
    private boolean dragging;
    private float dragX, dragY, downX, downY, lastTouchX, lastTouchY, touchVx, touchVy;
    private long lastTouchTime;
    private Gift popGift;
    private long popStart, nextPopAt;
    private static final long POP_DURATION = 2600;

    private static boolean bubblesEnabled() {
        return com.exteragram.messenger.ExteraConfig.getOceanProfileV2();
    }

    private static float popAmount(long elapsed) {
        if (elapsed <= 0 || elapsed >= POP_DURATION) return 0f;
        final float t = elapsed / 1000f;
        float v;
        if (t < 0.55f) v = t / 0.55f;
        else if (t < 1.85f) v = 1f;
        else v = 1f - (t - 1.85f) / 0.75f;
        v = Utilities.clamp01(v);
        return CubicBezierInterpolator.EASE_BOTH.getInterpolation(v);
    }

    private StarsController.GiftsList list;

    public final ArrayList<Gift> oldGifts = new ArrayList<>();
    public final ArrayList<Gift> gifts = new ArrayList<>();
    public final HashSet<Long> giftIds = new HashSet<>();
    public int maxCount;

    public void update() {
        if (!MessagesController.getInstance(currentAccount).enableGiftsInProfile) {
            return;
        }

        maxCount = MessagesController.getInstance(currentAccount).stargiftsPinnedToTopLimit;
        oldGifts.clear();
        oldGifts.addAll(gifts);
        gifts.clear();
        giftIds.clear();

        final TLRPC.EmojiStatus emojiStatus;
        if (dialogId >= 0) {
            final TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(dialogId);
            emojiStatus = user == null ? null : user.emoji_status;
        } else {
            final TLRPC.User chat = MessagesController.getInstance(currentAccount).getUser(-dialogId);
            emojiStatus = chat == null ? null : chat.emoji_status;
        }
        if (emojiStatus instanceof TLRPC.TL_emojiStatusCollectible) {
            giftIds.add(((TLRPC.TL_emojiStatusCollectible) emojiStatus).collectible_id);
        }
        list = StarsController.getInstance(currentAccount).getProfileGiftsList(dialogId);
        if (list != null) {
            for (int i = 0; i < list.gifts.size(); i++) {
                final TL_stars.SavedStarGift savedGift = list.gifts.get(i);
                if (!savedGift.unsaved && savedGift.pinned_to_top && savedGift.gift instanceof TL_stars.TL_starGiftUnique) {
                    final Gift gift = new Gift((TL_stars.TL_starGiftUnique) savedGift.gift);
                    if (!giftIds.contains(gift.id)) {
                        gifts.add(gift);
                        giftIds.add(gift.id);
                    }
                }
            }
        }

        boolean changed = false;
        if (gifts.size() != oldGifts.size()) {
            changed = true;
        } else for (int i = 0; i < gifts.size(); i++) {
            if (!gifts.get(i).equals(oldGifts.get(i))) {
                changed = true;
                break;
            }
        }

        for (int i = 0; i < gifts.size(); i++) {
            final Gift g = gifts.get(i);
            Gift oldGift = null;
            for (int j = 0; j < oldGifts.size(); ++j) {
                if (oldGifts.get(j).id == g.id) {
                    oldGift = oldGifts.get(j);
                    break;
                }
            }

            if (oldGift != null) {
                g.copy(oldGift);
            } else {
                g.gradient = new RadialGradient(0, 0, dp(22.5f), new int[]{g.color, Theme.multAlpha(g.color, 0.0f)}, new float[]{0, 1}, Shader.TileMode.CLAMP);
                g.gradientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                g.gradientPaint.setShader(g.gradient);
                // ExteraOcean "Profile v2": 100dp gifts (a held bubble shows them up to ~90dp), loaded and animated as usual
                final int cacheType = bubblesEnabled() ? AnimatedEmojiDrawable.CACHE_TYPE_AVATAR_CONSTRUCTOR_PREVIEW : AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES;
                if (g.document != null) {
                    g.emojiDrawable = AnimatedEmojiDrawable.make(currentAccount, cacheType, g.document);
                } else {
                    g.emojiDrawable = AnimatedEmojiDrawable.make(currentAccount, cacheType, g.documentId);
                }
                g.animatedFloat = new AnimatedFloat(this, 0, 320, null);
                g.animatedFloat.force(0.0f);
                if (isAttachedToWindow()) {
                    g.emojiDrawable.addView(this);
                }
            }
        }

        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < maxCount; i++) {
            positions.add(i);
        }

        for (int i = 0; i < oldGifts.size(); i++) {
            final Gift g = oldGifts.get(i);
            Gift newGift = null;
            for (int j = 0; j < gifts.size(); ++j) {
                if (gifts.get(j).id == g.id) {
                    newGift = gifts.get(j);
                    break;
                }
            }
            if (newGift == null) {
                g.emojiDrawable.removeView(this);
                g.emojiDrawable = null;
                g.gradient = null;
            } else {
                positions.remove((Object) g.position);
            }
        }

        if (!positions.isEmpty()) {
            BagRandomizer<Integer> bagRandomizer = new BagRandomizer<>(positions);
            for (int i = 0; i < gifts.size(); ++i) {
                final Gift g = gifts.get(i);
                if (g.position == -1) {
                    g.position = bagRandomizer.next();
                }
            }
        }

        if (changed)
            invalidate();
    }

    private final TimeInterpolator giftCollapseXInterpolator = new DecelerateInterpolator();
    private final TimeInterpolator giftCollapseYInterpolator = new LinearInterpolator();

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (capturingLens) return; // the refraction snapshot must not contain the drops themselves
        lensWanted = false;
        lensFast = false;
        // ring bubbles in front of the avatar live in the top layer: show them only while this frame laid them out
        final boolean hadRing = ringLaidOut;
        ringLaidOut = false;
        if (gifts.isEmpty() || expandProgress >= 1.0f || collapseProgress <= 0f) {
            if (hadRing) topLayer.invalidate();
            return;
        }

        final float realX = avatarContainer.getX();
        final float realY = avatarContainer.getY();
        final float realW = (avatarContainer.getWidth()) * avatarContainer.getScaleX();
        final float realH = (avatarContainer.getHeight()) * avatarContainer.getScaleY();

        final float sz = dpf2(96);
        final float ax = Math.min(realX, (getWidth() - sz) / 2f);
        final float ay = Math.max(realY, (maxExpandY - sz) / 2f);
        final float aw = Math.max(realW, sz);
        final float ah = Math.max(realH, sz);


        canvas.save();
        canvas.clipRect(0, 0, getWidth(), expandY);

        final float acx = ax + aw / 2.0f;
        final float acy = ay + ah / 2.0f;

        final float realCX = realX + realW / 2.0f;
        final float realCY = realY + realH / 2.0f;

        float expandScale = expandY / maxExpandY;
        float closedAlpha = Utilities.clamp01((expandY - (AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight())) / dp(50));

        if (bubblesEnabled()) {
            ringClipBottom = expandY;
            ringLaidOut = true;
            drawBubbles(canvas, ax, ay, aw, ah, acx, acy, realCX, realCY, realW, expandScale, closedAlpha);
            canvas.restore();
            return;
        }
        draggingGift = null;
        dragging = false;

        for (int i = 0; i < gifts.size(); ++i) {
            final Gift gift = gifts.get(i);
            final float enter = gift.animatedFloat.set(1.0f);
            float scale = lerp(0.5f, 1.0f, enter);
            final float alpha = enter * (1.0f - expandProgress) * (1.0f - actionBarProgress) * (closedAlpha);

            float gx, gy;
            float delayValue;

            switch (gift.position) {
                case 0: // left
                    gx = acx / 2f - (dp(20) * expandScale);
                    gy = acy - dp(13);
                    delayValue = 1.6f;
                    break;
                case 1: // top left
                    gx = acx * 2f / 3f - (dp(6) * expandScale);
                    gy = ay - dp(4);
                    delayValue = 0;
                    break;
                case 2: // bottom left
                    gx = acx * 2f / 3f - (dp(12) * expandScale);
                    gy = ay + ah - dp(16);
                    delayValue = 0.9f;
                    break;
                case 3: // right
                    gx = acx * 1.5f + (dp(20) * expandScale);
                    gy = acy - dp(13);
                    delayValue = 1.6f;
                    break;
                case 4: // top right
                    gx = acx * 4f / 3f + (dp(12) * expandScale);
                    gy = ay - dp(4);
                    delayValue = 0.9f;
                    break;
                default: // bottom right
                    gx = acx * 4f / 3f + (dp(12) * expandScale);
                    gy = ay + ah - dp(16);
                    delayValue = 0;
                    break;
            }

            final float collapseProgressWithEnter;
            if (isOpening || enter >= 1f) {
                collapseProgressWithEnter = collapseProgress;
            } else {
                collapseProgressWithEnter = Math.min(enter, collapseProgress);
            }

            final float delayFraction = 0.2f;
            final float maxDelayFraction = 1.6f * delayFraction;
            final float intervalFraction = 1f - maxDelayFraction;

            float delay = delayValue * delayFraction;
            float collapse = collapseProgressWithEnter >= 1f - delay ? 1f
                    : Utilities.clamp01((collapseProgressWithEnter - maxDelayFraction + delay) / intervalFraction);
            if (collapse < 1f) {
                gx = AndroidUtilities.lerp(realCX, gx, giftCollapseXInterpolator.getInterpolation(collapse));
                gy = AndroidUtilities.lerp(realCY, gy, giftCollapseYInterpolator.getInterpolation(collapse));
                scale = AndroidUtilities.lerp(scale / 2f, scale, collapse);
            }

            gift.draw(canvas, gx, gy, scale, 0, alpha, 1f);
        }

        canvas.restore();
    }

    private float anchorX, anchorY, anchorDelay;

    private void computeAnchor(Gift gift, float ax, float ay, float ah, float acx, float acy, float expandScale) {
        switch (gift.position) {
            case 0: anchorX = acx / 2f - (dp(20) * expandScale); anchorY = acy - dp(13); anchorDelay = 1.6f; break;
            case 1: anchorX = acx * 2f / 3f - (dp(6) * expandScale); anchorY = ay - dp(4); anchorDelay = 0; break;
            case 2: anchorX = acx * 2f / 3f - (dp(12) * expandScale); anchorY = ay + ah - dp(16); anchorDelay = 0.9f; break;
            case 3: anchorX = acx * 1.5f + (dp(20) * expandScale); anchorY = acy - dp(13); anchorDelay = 1.6f; break;
            case 4: anchorX = acx * 4f / 3f + (dp(12) * expandScale); anchorY = ay - dp(4); anchorDelay = 0.9f; break;
            default: anchorX = acx * 4f / 3f + (dp(12) * expandScale); anchorY = ay + ah - dp(16); anchorDelay = 0; break;
        }
    }

    // ExteraOcean "Profile v2": physics + drawing of the floating gift drops
    private void drawBubbles(Canvas canvas, float ax, float ay, float aw, float ah, float acx, float acy,
                             float realCX, float realCY, float realW, float expandScale, float closedAlpha) {
        final long now = SystemClock.uptimeMillis();
        float dt = lastFrameTime == 0 ? 0.016f : (now - lastFrameTime) / 1000f;
        if (dt > 0.1f || dt <= 0f) dt = 0.016f;
        lastFrameTime = now;
        final float t = now / 1000f;

        final float r = dp(BUBBLE_RADIUS_DP);
        final float avatarR = realW / 2f;
        final boolean settled = collapseProgress >= 1f && expandProgress <= 0f && actionBarProgress <= 0f;

        // every few seconds one drop swims onto the avatar, grows, and goes back
        if (popGift != null && (now - popStart >= POP_DURATION || !gifts.contains(popGift) || popGift == draggingGift || !settled)) {
            popGift = null;
        }
        if (nextPopAt == 0) nextPopAt = now + 4000;
        if (false && popGift == null && settled && draggingGift == null && now >= nextPopAt && !gifts.isEmpty()) {
            popGift = gifts.get((int) (Math.random() * gifts.size()));
            popStart = now;
            nextPopAt = now + POP_DURATION + 5000 + (long) (Math.random() * 4000);
        }
        final float pop = popGift != null ? popAmount(now - popStart) : 0f;

        final float minY = AndroidUtilities.statusBarHeight + r * 0.5f;
        final float maxDragY = Math.max(minY, getHeight() - r);

        // 1. targets and integration: bubbles go round the avatar on a flat ring, like on desktop
        ring = (float) ((ring + 2 * Math.PI / RING_PERIOD * dt) % (2 * Math.PI));
        final float ringRx = Math.max(Math.min(avatarR * RING_X, getWidth() / 2f - r * 1.25f), avatarR + r);
        final float ringRy = avatarR * RING_Y;
        final int ringCount = Math.max(1, gifts.size());
        for (int i = 0; i < gifts.size(); ++i) {
            final Gift g = gifts.get(i);
            computeAnchor(g, ax, ay, ah, acx, acy, expandScale);
            final double slot = ring + i * 2 * Math.PI / ringCount;
            float tx = realCX + ringRx * (float) Math.cos(slot);
            float ty = realCY + ringRy * (float) Math.sin(slot);
            final boolean home = g != draggingGift && g != popGift && !g.returning;
            g.depth = home ? (float) Math.sin(slot) : 1f;
            if (g == popGift) {
                tx = AndroidUtilities.lerp(tx, realCX, pop);
                ty = AndroidUtilities.lerp(ty, realCY + avatarR * 0.25f, pop);
            }
            if (!g.placed) {
                g.bx = g.prevX = tx; g.by = g.prevY = ty; g.bvx = 0; g.bvy = 0;
                g.placed = true;
            }
            g.prevX = g.bx; g.prevY = g.by;
            g.press += ((g == draggingGift ? 1f : 0f) - g.press) * Math.min(1f, dt * 12f);
            if (g == draggingGift && dragging) {
                final float kf = Math.min(1f, dt * 24f);
                final float rr = r * lerp(1f, PRESS_SCALE, g.press);
                final float fx = Utilities.clamp(dragX, getWidth() - rr * 0.6f, rr * 0.6f);
                final float fy = Utilities.clamp(dragY, maxDragY, minY);
                g.bx += (fx - g.bx) * kf;
                g.by += (fy - g.by) * kf;
                g.bvx = 0; g.bvy = 0;
                g.returning = true;
            } else if (home && g.placed) {
                g.bx = tx; g.by = ty; g.bvx = 0; g.bvy = 0;
            } else {
                g.bvx += (tx - g.bx) * 30f * dt;
                g.bvy += (ty - g.by) * 30f * dt;
                final float damp = (float) Math.pow(0.03, dt);
                g.bvx *= damp;
                g.bvy *= damp;
                g.bx += g.bvx * dt;
                g.by += g.bvy * dt;
                if (g.returning && Math.hypot(tx - g.bx, ty - g.by) < r * 0.6f && g.press < 0.1f) {
                    g.returning = false;
                }
            }
        }

        // 2. drops push each other (the held one pushes the rest) and mostly stay off the avatar
        for (int pass = 0; pass < 2; ++pass) {
            for (int i = 0; i < gifts.size(); ++i) {
                final Gift a = gifts.get(i);
                final float ra = dropRadius(a, r, pop);
                for (int j = i + 1; j < gifts.size(); ++j) {
                    final Gift b = gifts.get(j);
                    final float rb = dropRadius(b, r, pop);
                    float dx = b.bx - a.bx, dy = b.by - a.by;
                    float d = (float) Math.hypot(dx, dy);
                    final float minD = (ra + rb) * 0.92f;
                    if (d >= minD) continue;
                    if (d < 0.01f) { dx = 1; dy = 0; d = 1; }
                    final float overlap = (minD - d) / d;
                    if (!isTopDrop(a) && !isTopDrop(b)) continue;
                    final boolean aFixed = a == draggingGift || a == popGift || !isTopDrop(a);
                    final boolean bFixed = b == draggingGift || b == popGift || !isTopDrop(b);
                    if (aFixed && bFixed) continue;
                    final float wa = aFixed ? 0f : bFixed ? 1f : 0.5f;
                    final float wb = 1f - wa;
                    a.bx -= dx * overlap * wa; a.by -= dy * overlap * wa;
                    b.bx += dx * overlap * wb; b.by += dy * overlap * wb;
                }
            }
            for (int i = 0; i < gifts.size(); ++i) {
                final Gift g = gifts.get(i);
                if (true) continue; // ring bubbles go behind / in front of the avatar on their own
                final float rg = dropRadius(g, r, pop);
                float dx = g.bx - realCX, dy = g.by - realCY;
                float d = (float) Math.hypot(dx, dy);
                final float minD = avatarR + rg * 0.45f;
                if (d < minD) {
                    if (d < 0.01f) { dx = 0; dy = -1; d = 1; }
                    g.bx = realCX + dx / d * minD;
                    g.by = realCY + dy / d * minD;
                }
                g.bx = Utilities.clamp(g.bx, getWidth() - rg * 0.7f, rg * 0.7f);
                if (g.by < minY) g.by = minY;
            }
        }

        // 3. jelly: drops stretch along their motion and wobble back
        for (int i = 0; i < gifts.size(); ++i) {
            final Gift g = gifts.get(i);
            final float vx = (g.bx - g.prevX) / dt, vy = (g.by - g.prevY) / dt;
            final float speed = (float) Math.hypot(vx, vy);
            final float target = 1f + Math.min(speed / dp(1600), 0.22f) * (g == draggingGift ? 0.25f : 1f);
            if (speed > dp(40)) {
                float a = (float) Math.toDegrees(Math.atan2(vy, vx));
                float diff = a - g.angle;
                while (diff > 90) diff -= 180;
                while (diff < -90) diff += 180;
                g.angle += diff * Math.min(1f, dt * 14f);
            }
            g.stretch += (target - g.stretch) * Math.min(1f, dt * 12f);
            g.stretchV = 0f;
            // the gift leans into horizontal motion while the drop is held, straightens up after
            final float tiltTarget = 0f;
            g.tilt += (tiltTarget - g.tilt) * Math.min(1f, dt * 10f);
        }

        // 4. layout of every drop for this frame
        boolean visible = false;
        boolean fast = draggingGift != null || popGift != null;
        for (int i = 0; i < gifts.size(); ++i) {
            final Gift gift = gifts.get(i);
            final float enter = gift.animatedFloat.set(1.0f);
            float scale = lerp(0.5f, 1.0f, enter);
            final float alpha = enter * (1.0f - expandProgress) * (1.0f - actionBarProgress) * closedAlpha;

            computeAnchor(gift, ax, ay, ah, acx, acy, expandScale);
            final float collapseProgressWithEnter = (isOpening || enter >= 1f) ? collapseProgress : Math.min(enter, collapseProgress);
            final float delayFraction = 0.2f;
            final float maxDelayFraction = 1.6f * delayFraction;
            final float intervalFraction = 1f - maxDelayFraction;
            final float delay = anchorDelay * delayFraction;
            final float collapse = collapseProgressWithEnter >= 1f - delay ? 1f
                    : Utilities.clamp01((collapseProgressWithEnter - maxDelayFraction + delay) / intervalFraction);
            float gx = gift.bx, gy = gift.by;
            if (collapse < 1f) {
                gx = AndroidUtilities.lerp(realCX, gx, giftCollapseXInterpolator.getInterpolation(collapse));
                gy = AndroidUtilities.lerp(realCY, gy, giftCollapseYInterpolator.getInterpolation(collapse));
                scale = AndroidUtilities.lerp(scale / 2f, scale, collapse);
            }
            final float wobble = 1f;
            final float front = (gift.depth + 1f) / 2f;
            gift.dX = gx;
            gift.dY = gy;
            gift.dR = dropRadius(gift, r, pop) * scale * lerp(BACK_SCALE, 1f, front);
            gift.dSx = gift.stretch * wobble;
            gift.dSy = 1f / (gift.stretch * wobble);
            gift.dAlpha = alpha * lerp(BACK_ALPHA, 1f, front);
            gift.dLens = alpha >= 0.99f && collapse >= 1f && enter >= 1f;
            if (alpha > 0f) visible = true;
            if (gift.returning) fast = true;
        }

        // 5. drops at home: refraction + drops, clipped to the header, under the avatar
        lastPop = pop;
        drawLens(canvas, false);
        for (int i = 0; i < gifts.size(); ++i) {
            final Gift gift = gifts.get(i);
            if (!isTopDrop(gift) && gift.depth < 0f) drawDrop(canvas, gift);
        }
        // 6. held / popped / returning drops: above the avatar, over the whole screen
        topLayer.invalidate();

        lensWanted = visible && !lensBroken;
        lensFast = fast;

        if (visible && isAttachedToWindow()) {
            postInvalidateOnAnimation();
        } else {
            lastFrameTime = 0;
        }
    }

    private float growOf(Gift g, float pop) {
        return Math.max(g.press, g == popGift ? pop : 0f);
    }

    private float dropRadius(Gift g, float r, float pop) {
        float s = lerp(1f, PRESS_SCALE, g.press);
        if (g == popGift) s = Math.max(s, lerp(1f, POP_SCALE, pop));
        return r * s;
    }

    public Gift getGiftUnder(float x, float y) {
        if (bubblesEnabled()) {
            // topmost first: dragged / popped bubbles are drawn last
            if (draggingGift != null && gifts.contains(draggingGift) && draggingGift.bounds.contains(x, y)) return draggingGift;
            if (popGift != null && gifts.contains(popGift) && popGift.bounds.contains(x, y)) return popGift;
            for (int i = gifts.size() - 1; i >= 0; --i) {
                final Gift g = gifts.get(i);
                if (g.depth >= -0.3f && g.bounds.contains(x, y)) return g;
            }
            return null;
        }
        for (int i = 0; i < gifts.size(); ++i) {
            if (gifts.get(i).bounds.contains(x, y))
                return gifts.get(i);
        }
        return null;
    }

    private Gift pressedGift;

    // ExteraOcean "Profile v2": tap opens the gift, press-and-move drags the bubble around the header
    private boolean onBubbleTouchEvent(MotionEvent event) {
        final float x = event.getX(), y = event.getY();
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (gifts.isEmpty() || expandProgress >= 1f || collapseProgress < 1f || actionBarProgress > 0f) return false;
            final Gift hit = getGiftUnder(x, y);
            if (hit == null) return false;
            draggingGift = hit;
            dragging = false;
            downX = lastTouchX = dragX = x;
            downY = lastTouchY = dragY = y;
            touchVx = touchVy = 0;
            lastTouchTime = SystemClock.uptimeMillis();
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            invalidate();
            return true;
        }
        if (draggingGift == null) return false;
        if (action == MotionEvent.ACTION_MOVE) {
            if (!dragging && Math.hypot(x - downX, y - downY) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                dragging = true;
                if (popGift == draggingGift) popGift = null;
                try { performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); } catch (Exception ignore) {}
            }
            final long now = SystemClock.uptimeMillis();
            final float tdt = Math.max(1, now - lastTouchTime) / 1000f;
            touchVx = touchVx * 0.4f + (x - lastTouchX) / tdt * 0.6f;
            touchVy = touchVy * 0.4f + (y - lastTouchY) / tdt * 0.6f;
            lastTouchX = x; lastTouchY = y; lastTouchTime = now;
            dragX = x; dragY = y;
            invalidate();
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            final Gift g = draggingGift;
            if (action == MotionEvent.ACTION_UP && !dragging) {
                onGiftClick(g);
            } else if (dragging) {
                // fling: keep some of the finger speed, the spring brings it back home
                final float max = dp(1800);
                g.bvx = Utilities.clamp(touchVx, max, -max);
                g.bvy = Utilities.clamp(touchVy, max, -max);
            }
            draggingGift = null;
            dragging = false;
            invalidate();
            return true;
        }
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!active) return false;
        if (bubblesEnabled()) return onBubbleTouchEvent(event);
        final Gift hit = getGiftUnder(event.getX(), event.getY());
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            pressedGift = hit;
            if (pressedGift != null) {
                pressedGift.bounce.setPressed(true);
            }
        } else if (event.getAction() == MotionEvent.ACTION_MOVE) {
            if (pressedGift != hit && pressedGift != null) {
                pressedGift.bounce.setPressed(false);
                pressedGift = null;
            }
        } else if (event.getAction() == MotionEvent.ACTION_UP) {
            if (pressedGift != null) {
                onGiftClick(pressedGift);
                pressedGift.bounce.setPressed(false);
                pressedGift = null;
            }
        } else if (event.getAction() == MotionEvent.ACTION_CANCEL) {
            if (pressedGift != null) {
                pressedGift.bounce.setPressed(false);
                pressedGift = null;
            }
        }
        return pressedGift != null;
    }

    public void onGiftClick(Gift gift) {
        Browser.openUrl(getContext(), "https://t.me/nft/" + gift.slug);
    }
}

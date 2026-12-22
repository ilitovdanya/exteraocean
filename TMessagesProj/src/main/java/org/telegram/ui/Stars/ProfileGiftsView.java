package org.telegram.ui.Stars;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;
import static org.telegram.ui.Stars.StarsController.findAttribute;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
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
    private final GiftsBeat beat;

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
        this.beat = new GiftsBeat(currentAccount, dialogId);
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

        for (Gift gift : gifts) {
            gift.emojiDrawable.addView(this);
        }

        update();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        beat.stop();

        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.starUserGiftsLoaded);

        for (Gift gift : gifts) {
            gift.emojiDrawable.removeView(this);
        }
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        if (!isVisible) {
            beat.stop(); // no analysis in the background, the next frame starts it again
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

        // ExteraOcean "Profile v2": floating bubble state
        public float seed = (float) (Math.random() * 100f);
        public float dX, dY, dR, dAlpha;                    // bubble of the current frame
        final GiftsBeat.Jump jump = new GiftsBeat.Jump();
        public float depth = 1f;                            // ring depth: -1 behind the avatar .. 1 in front

        public void copy(Gift b) {
            gradient = b.gradient;
            emojiDrawable = b.emojiDrawable;
            gradientPaint = b.gradientPaint;
            animatedFloat = b.animatedFloat;
            particles = b.particles;
            position = b.position;
            seed = b.seed;
            jump.copy(b.jump);
        }

        private Paint bubbleGlowPaint, bubbleFillPaint, bubbleRimPaint;

        private void initBubblePaints() {
            final float[] hsv = new float[3];
            Color.colorToHSV(color, hsv);
            hsv[1] = Math.min(1f, hsv[1] * 1.15f);
            hsv[2] = Math.max(hsv[2], 0.92f);
            final int c = Color.HSVToColor(hsv);
            // all in a 100px-radius space, the canvas is scaled to the real size
            bubbleGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            bubbleGlowPaint.setShader(new RadialGradient(0, 0, 128f,
                    new int[]{ Theme.multAlpha(c, 0f), Theme.multAlpha(c, 0f), Theme.multAlpha(c, 0.5f), Theme.multAlpha(c, 0f) },
                    new float[]{ 0f, 0.74f, 0.78f, 1f }, Shader.TileMode.CLAMP));
            bubbleFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            bubbleFillPaint.setShader(new RadialGradient(0, 0, 100f,
                    new int[]{ Theme.multAlpha(c, 0.34f), Theme.multAlpha(c, 0.42f), Theme.multAlpha(c, 0.72f) },
                    new float[]{ 0f, 0.7f, 1f }, Shader.TileMode.CLAMP));
            bubbleRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            bubbleRimPaint.setStyle(Paint.Style.STROKE);
            bubbleRimPaint.setStrokeWidth(6f);
            bubbleRimPaint.setColor(c);
        }

        /** Glowing bubble in the backdrop colour: glow, tinted glass, highlight, gift, rim and twinkling sparkles. */
        public void drawBubble(Canvas canvas, float alpha) {
            final float R = dR * bounce.getScale(0.08f);
            if (alpha <= 0f || R <= 0f) return;
            bounds.set(dX - R - dp(4), dY - R - dp(4), dX + R + dp(4), dY + R + dp(4));
            if (bubbleRimPaint == null) initBubblePaints();
            final int a = (int) (0xFF * alpha);

            canvas.save();
            canvas.translate(dX, dY);
            // music: the ball stretches in flight and flattens on landing
            final float stretch = 0.05f * jump.height() - 0.10f * jump.squash();
            canvas.scale(R / 100f * (1f - stretch), R / 100f * (1f + stretch));
            bubbleGlowPaint.setAlpha(a);
            canvas.drawCircle(0, 0, 128f, bubbleGlowPaint);
            if (jump.punch() > 0.02f) {
                // a wave of light leaves the bubble on every hit
                final float wave = 1.04f + 0.22f * (1f - jump.punch());
                canvas.save();
                canvas.scale(wave, wave);
                bubbleGlowPaint.setAlpha((int) (a * Math.min(1f, jump.punch())));
                canvas.drawCircle(0, 0, 128f, bubbleGlowPaint);
                canvas.restore();
            }
            bubbleFillPaint.setAlpha(a);
            canvas.drawCircle(0, 0, 100f, bubbleFillPaint);
            canvas.save();
            canvas.translate(-26f, -38f);
            highlightPaint.setAlpha(a);
            canvas.drawCircle(0, 0, 30f, highlightPaint);
            canvas.restore();
            bubbleRimPaint.setAlpha(a);
            canvas.drawCircle(0, 0, 97f, bubbleRimPaint);
            canvas.restore();

            if (emojiDrawable != null) {
                final int half = (int) (R * GIFT_SHARE);
                canvas.save();
                canvas.translate(dX, dY);
                canvas.rotate(9f * jump.lean());
                emojiDrawable.setBounds(-half, -half, half, half);
                emojiDrawable.setAlpha(a);
                emojiDrawable.draw(canvas);
                canvas.restore();
            }

            final float t = (SystemClock.uptimeMillis() % 3_600_000L) / 1000f;
            for (int i = 0; i < SPARKLES; ++i) {
                final float k = seed + i * 1.618f;
                final float blink = (float) Math.sin(t * (0.9f + (k * 7.3f) % 0.8f) + k * 5f);
                if (blink <= 0f) continue;
                final double ang = i * 2 * Math.PI / SPARKLES + Math.sin(k * 3f) * 0.5f;
                final float dist = R * (0.82f + (k * 3.7f) % 0.45f);
                final float size = R * (0.07f + (k * 5.1f) % 0.09f) * (0.6f + 0.4f * blink) * (1f + 0.6f * beat.shimmer);
                canvas.save();
                canvas.translate(dX + (float) Math.cos(ang) * dist, dY + (float) Math.sin(ang) * dist);
                canvas.scale(size, size);
                sparklePaint.setAlpha((int) (a * Math.min(1f, (0.75f + 0.5f * beat.shimmer) * blink)));
                canvas.drawPath(sparklePath, sparklePaint);
                canvas.restore();
            }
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

    // ExteraOcean "Profile v2": pinned gifts go round the avatar in glowing bubbles, a tap opens the gift
    // two crossed orbits measured from the owner's reference recording; lengths are in avatar radii
    // flattened and raised against the recording, so that bubbles always stay above the name (1.43 below the avatar centre)
    private static final float BUBBLE_R = 0.44f;       // bubble radius half way round
    private static final float BUBBLE_R_DEPTH = 0.05f; // + in front, - behind
    private static final float GIFT_SHARE = 0.62f;     // half of the gift size, in bubble radii
    private static final int SPARKLES = 7;
    private static final float RING_PERIOD = 30f;      // s for one turn around the avatar
    private static final float RING_X = 2.96f;         // long half-axis
    private static final float RING_Y = 0.76f;         // short half-axis
    private static final float RING_CENTER_X = -0.20f; // orbit centre from the avatar centre
    private static final float RING_CENTER_Y = -0.12f;
    private static final float[] RING_TILT = {6.8f, -11f}; // degrees; gifts take the two orbits in turn
    private static final float RING_RUSH = 0.15f;      // a little faster in front than behind
    private static final float BACK_ALPHA = 0.85f;
    private static final float JUMP_HEIGHT = 0.32f;    // jump on a strong beat of the profile music
    private static final float JUMP_GROW = 0.10f, BASS_GROW = 0.05f;
    private float ring;
    private boolean ringLaidOut;
    private float ringClipBottom;
    private long lastFrameTime;
    private final Paint highlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sparklePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path sparklePath = new Path();
    {
        highlightPaint.setShader(new RadialGradient(0, 0, 30f,
                new int[]{ 0xF0FFFFFF, 0x80FFFFFF, 0x00FFFFFF },
                new float[]{ 0f, 0.35f, 1f }, Shader.TileMode.CLAMP));
        sparklePaint.setColor(0xFFFFFFFF);
        sparklePath.moveTo(0, -1f);
        sparklePath.quadTo(0.12f, -0.12f, 1f, 0);
        sparklePath.quadTo(0.12f, 0.12f, 0, 1f);
        sparklePath.quadTo(-0.12f, 0.12f, -1f, 0);
        sparklePath.quadTo(-0.12f, -0.12f, 0, -1f);
        sparklePath.close();
    }

    /** Bubbles in front of the avatar: ProfileActivity puts this layer above the avatar and below the name. */
    public final View topLayer;
    {
        topLayer = new View(getContext()) {
            @Override
            protected void onDraw(@NonNull Canvas canvas) {
                if (!bubblesEnabled() || !ringLaidOut || gifts.isEmpty() || expandProgress >= 1.0f || collapseProgress <= 0f) return;
                canvas.save();
                // same coordinate space: both views fill the header container
                canvas.translate(ProfileGiftsView.this.getX() - getX(), ProfileGiftsView.this.getY() - getY());
                canvas.clipRect(0, 0, getWidth(), ringClipBottom);
                for (int i = 0; i < gifts.size(); ++i) {
                    final Gift gift = gifts.get(i);
                    if (gift.depth >= 0f) gift.drawBubble(canvas, gift.dAlpha);
                }
                canvas.restore();
            }
        };
        topLayer.setWillNotDraw(false);
    }

    private static boolean bubblesEnabled() {
        return com.exteragram.messenger.ExteraConfig.getOceanProfileV2();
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
                // ExteraOcean "Profile v2": 100dp gifts, loaded and animated as usual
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
        // ring bubbles in front of the avatar live in the top layer: show them only while this frame laid them out
        final boolean hadRing = ringLaidOut;
        ringLaidOut = false;
        if (gifts.isEmpty() || expandProgress >= 1.0f || collapseProgress <= 0f) {
            if (hadRing) topLayer.invalidate();
            beat.stop();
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
            drawBubbles(canvas, realCX, realCY, realW, closedAlpha);
            canvas.restore();
            return;
        }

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

    // ExteraOcean "Profile v2": bubbles go round the avatar on a flat ring, half of them behind it
    private void drawBubbles(Canvas canvas, float realCX, float realCY, float realW, float closedAlpha) {
        final long now = SystemClock.uptimeMillis();
        float dt = lastFrameTime == 0 ? 0.016f : (now - lastFrameTime) / 1000f;
        if (dt > 0.1f || dt <= 0f) dt = 0.016f;
        lastFrameTime = now;
        final float t = (now % 3_600_000L) / 1000f;

        final float avatarR = realW / 2f;
        ring = (float) ((ring + 2 * Math.PI / RING_PERIOD * dt) % (2 * Math.PI));
        final float centerX = realCX + avatarR * RING_CENTER_X, centerY = realCY + avatarR * RING_CENTER_Y;
        // narrow screens: never wider than the header
        final float fit = Math.min(1f, (Math.min(centerX, getWidth() - centerX) - avatarR * BUBBLE_R) / (avatarR * RING_X));
        final float ringRx = avatarR * RING_X * fit, ringRy = avatarR * RING_Y;

        beat.step(gifts, dt);
        boolean visible = false;
        for (int i = 0; i < gifts.size(); ++i) {
            final Gift gift = gifts.get(i);
            final double u = ring + i * 2 * Math.PI / gifts.size();
            final double slot = u - RING_RUSH * Math.cos(u);
            gift.depth = (float) Math.sin(slot);
            final double tilt = Math.toRadians(RING_TILT[i % RING_TILT.length]);
            final float cos = (float) Math.cos(tilt), sin = (float) Math.sin(tilt);
            final float front = (gift.depth + 1f) / 2f;
            final float ex = ringRx * (float) Math.cos(slot), ey = ringRy * gift.depth;
            final float tx = centerX + ex * cos - ey * sin;
            final float ty = centerY + ex * sin + ey * cos + dp(2) * (float) Math.sin(t * 1.1f + gift.seed);

            final float enter = gift.animatedFloat.set(1.0f);
            final float collapse = (isOpening || enter >= 1f) ? collapseProgress : Math.min(enter, collapseProgress);
            gift.dX = lerp(realCX, tx, giftCollapseXInterpolator.getInterpolation(collapse));
            gift.dY = lerp(realCY, ty, giftCollapseYInterpolator.getInterpolation(collapse));
            gift.dR = avatarR * (BUBBLE_R + BUBBLE_R_DEPTH * gift.depth) * lerp(0.5f, 1f, enter) * lerp(0.5f, 1f, collapse);
            // music: it grows from its lowest point and only jumps up, so it never comes down on the name
            final float restR = gift.dR;
            gift.dR *= 1f + JUMP_GROW * gift.jump.punch() + BASS_GROW * beat.bass;
            gift.dY -= gift.dR - restR + avatarR * JUMP_HEIGHT * lerp(0.7f, 1f, front) * gift.jump.height() * collapse;
            gift.dAlpha = enter * (1.0f - expandProgress) * (1.0f - actionBarProgress) * closedAlpha * lerp(BACK_ALPHA, 1f, front);
            if (gift.dAlpha > 0f) visible = true;
            if (gift.depth < 0f) gift.drawBubble(canvas, gift.dAlpha);
        }
        topLayer.invalidate(); // the front half

        if (visible && isAttachedToWindow()) {
            postInvalidateOnAnimation();
        } else {
            beat.stop();
            lastFrameTime = 0;
        }
    }

    public Gift getGiftUnder(float x, float y) {
        if (bubblesEnabled()) {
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

    private float downX, downY;

    // ExteraOcean "Profile v2": a tap opens the gift, bubbles cannot be held or dragged
    private boolean onBubbleTouchEvent(MotionEvent event) {
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (gifts.isEmpty() || expandProgress >= 1f || collapseProgress < 1f || actionBarProgress > 0f) return false;
            pressedGift = getGiftUnder(event.getX(), event.getY());
            if (pressedGift == null) return false;
            downX = event.getX();
            downY = event.getY();
            pressedGift.bounce.setPressed(true);
            return true;
        }
        if (pressedGift == null) return false;
        final boolean moved = Math.hypot(event.getX() - downX, event.getY() - downY) > ViewConfiguration.get(getContext()).getScaledTouchSlop();
        final boolean longPress = event.getEventTime() - event.getDownTime() >= ViewConfiguration.getLongPressTimeout();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL || moved) {
            final Gift gift = pressedGift;
            pressedGift = null;
            gift.bounce.setPressed(false);
            if (action == MotionEvent.ACTION_UP && !moved && !longPress) {
                onGiftClick(gift);
            }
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

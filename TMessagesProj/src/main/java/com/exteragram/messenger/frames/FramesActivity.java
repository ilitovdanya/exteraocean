package com.exteragram.messenger.frames;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Stars.StarsReactionsSheet;

import java.util.ArrayList;
import java.util.HashSet;

/** ExteraOcean shop: avatar frames and GRAM card skins, bought with GRAM from the TON balance. */
public class FramesActivity extends BaseFragment {

    private static final int TAB_FRAMES = 0, TAB_CARDS = 1;

    private final ArrayList<JSONObject> frames = new ArrayList<>();
    private final ArrayList<JSONObject> cards = new ArrayList<>();
    private final HashSet<Integer> owned = new HashSet<>();
    private Integer equippedId;
    private Integer equippedCardId;
    private int tab = TAB_FRAMES;
    private TextView hintView;
    private TextView[] tabViews;
    private GridLayoutManager layoutManager;
    private String balance;
    private boolean loaded;

    private TextView balanceView;
    private TextView statusView;
    private RecyclerView listView;
    private Adapter adapter;

    static String t(String ru, String en) {
        try {
            String lang = LocaleController.getInstance().getCurrentLocale().getLanguage();
            return lang != null && lang.startsWith("ru") ? ru : en;
        } catch (Throwable e) {
            return en;
        }
    }

    private static boolean dark() {
        return Theme.isCurrentThemeDark();
    }

    static int pillBg() {
        return dark() ? 0xFF1E3550 : 0xFFE3F0FF;
    }

    static int pillText() {
        return dark() ? 0xFF6CB8FF : 0xFF2A8DF0;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(t("Магазин", "Shop"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        balanceView = new TextView(context);
        balanceView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        balanceView.setTypeface(AndroidUtilities.bold());
        balanceView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        balanceView.setGravity(Gravity.CENTER_VERTICAL);
        balanceView.setCompoundDrawablePadding(dp(6));
        root.addView(balanceView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 14, 16, 0));

        // tabs: Frames / Cards
        LinearLayout tabsRow = new LinearLayout(context);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        tabViews = new TextView[2];
        String[] titles = {t("Рамки", "Frames"), t("Карточки", "Cards")};
        for (int i = 0; i < 2; i++) {
            final int index = i;
            TextView tv = new TextView(context);
            tv.setText(titles[i]);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            tv.setTypeface(AndroidUtilities.bold());
            tv.setGravity(Gravity.CENTER);
            tv.setOnClickListener(v -> setTab(index));
            tabViews[i] = tv;
            tabsRow.addView(tv, LayoutHelper.createLinear(0, 36, 1f, i == 0 ? 0 : 8, 0, 0, 0));
        }
        root.addView(tabsRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 12, 16, 0));

        hintView = new TextView(context);
        hintView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        hintView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        root.addView(hintView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 8, 16, 8));

        FrameLayout content = new FrameLayout(context);
        listView = new RecyclerView(context);
        layoutManager = new GridLayoutManager(context, 3);
        listView.setLayoutManager(layoutManager);
        listView.setPadding(dp(10), dp(4), dp(10), dp(16));
        listView.setClipToPadding(false);
        adapter = new Adapter();
        listView.setAdapter(adapter);
        content.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        statusView = new TextView(context);
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        statusView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(dp(24), 0, dp(24), 0);
        statusView.setText(t("Загрузка…", "Loading…"));
        content.addView(statusView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        root.addView(content, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));
        fragmentView = root;
        updateBalance();
        setTab(tab);
        load();
        return fragmentView;
    }

    private ArrayList<JSONObject> items() {
        return tab == TAB_CARDS ? cards : frames;
    }

    private void setTab(int newTab) {
        tab = newTab;
        for (int i = 0; i < tabViews.length; i++) {
            boolean sel = i == tab;
            GradientDrawable d = new GradientDrawable();
            d.setCornerRadius(dp(18));
            d.setColor(sel ? 0xFF2A8DF0 : pillBg());
            tabViews[i].setBackground(d);
            tabViews[i].setTextColor(sel ? 0xFFFFFFFF : pillText());
        }
        hintView.setText(tab == TAB_CARDS
                ? t("Карточку GRAM в профиле и кошельке увидят все пользователи ExteraOcean. Оплата — GRAM с баланса TON.",
                    "Everyone using ExteraOcean sees your GRAM card in your profile and wallet. Paid with GRAM from your TON balance.")
                : t("Рамку вокруг аватарки увидят все пользователи ExteraOcean. Оплата — GRAM с баланса TON.",
                    "Everyone using ExteraOcean sees your avatar frame. Paid with GRAM from your TON balance."));
        if (layoutManager != null) {
            layoutManager.setSpanCount(tab == TAB_CARDS ? 2 : 3);
        }
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        updateEmpty();
    }

    private boolean catalogLoaded;

    private void updateEmpty() {
        if (statusView == null || !catalogLoaded) {
            return;
        }
        if (items().isEmpty()) {
            showStatus(tab == TAB_CARDS ? t("Карточек пока нет — загляните позже", "No cards yet — check back later")
                    : t("Рамок пока нет — загляните позже", "No frames yet — check back later"));
        } else {
            statusView.setVisibility(View.GONE);
        }
    }

    private void load() {
        AvatarFrames.catalogAll((j, error) -> {
            if (j == null) {
                showStatus(t("Нет связи с сервером магазина", "Can't reach the shop server"));
                return;
            }
            frames.clear();
            cards.clear();
            JSONArray fa = j.optJSONArray("frames"), ca = j.optJSONArray("cards");
            for (int i = 0; fa != null && i < fa.length(); i++) {
                JSONObject f = fa.optJSONObject(i);
                if (f != null) {
                    frames.add(f);
                }
            }
            for (int i = 0; ca != null && i < ca.length(); i++) {
                JSONObject f = ca.optJSONObject(i);
                if (f != null) {
                    cards.add(f);
                }
            }
            catalogLoaded = true;
            adapter.notifyDataSetChanged();
            updateEmpty();
            loadMe();
        });
    }

    private void loadMe() {
        balanceView.setText(t("Подтверждаем аккаунт…", "Verifying your account…"));
        AvatarFrames.call(currentAccount, "GET", "api/me", null, (res, error) -> {
            if (res == null) {
                balanceView.setText(errorText(error));
                return;
            }
            balance = res.optString("balance", "0");
            owned.clear();
            JSONArray o = res.optJSONArray("owned");
            if (o != null) {
                for (int i = 0; i < o.length(); i++) {
                    owned.add(o.optInt(i));
                }
            }
            equippedId = res.isNull("equipped") ? null : res.optInt("equipped");
            equippedCardId = !res.has("equipped_card") || res.isNull("equipped_card") ? null : res.optInt("equipped_card");
            loaded = true;
            updateBalance();
            adapter.notifyDataSetChanged();
        });
    }

    private void showStatus(String text) {
        statusView.setText(text);
        statusView.setVisibility(View.VISIBLE);
    }

    private void updateBalance() {
        if (balanceView == null) {
            return;
        }
        Drawable icon = gramIcon(getContext(), 20);
        balanceView.setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null);
        balanceView.setText(balance == null ? t("Баланс: …", "Balance: …") : t("Баланс: ", "Balance: ") + balance + " GRAM");
    }

    static Drawable gramIcon(Context context, int sizeDp) {
        Drawable d = context.getResources().getDrawable(R.drawable.ocean_gram).mutate();
        d.setBounds(0, 0, dp(sizeDp), dp(sizeDp));
        return d;
    }

    static String errorText(String error) {
        if (error == null) {
            return t("Ошибка", "Error");
        }
        switch (error) {
            case "NOT_ENOUGH_GRAM":
                return t("Недостаточно GRAM на балансе TON", "Not enough GRAM on your TON balance");
            case "SOLD_OUT":
                return t("Эти рамки закончились", "This frame is sold out");
            case "ALREADY_OWNED":
                return t("Эта рамка у вас уже есть", "You already own this frame");
            case "TIMEOUT":
                return t("Не удалось подтвердить аккаунт. Откройте магазин ещё раз", "Couldn't verify your account. Open the shop again");
            case "TOO_MANY_REQUESTS":
                return t("Слишком часто. Подождите минуту", "Too many requests. Wait a minute");
            case "NETWORK":
                return t("Нет связи с сервером рамок", "Can't reach the frames server");
            default:
                return t("Ошибка: ", "Error: ") + error;
        }
    }

    // ---------- grid ----------

    private class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            FrameCardView v = new FrameCardView(parent.getContext());
            v.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerView.ViewHolder(v) {
            };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            FrameCardView v = (FrameCardView) holder.itemView;
            JSONObject f = items().get(position);
            v.bind(f);
            v.setOnClickListener(view -> openFrame(f));
        }

        @Override
        public int getItemCount() {
            return items().size();
        }
    }

    private class FrameCardView extends View {
        private final ImageReceiver avatar = new ImageReceiver(this);
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        // twinkling stars inside the price pill, like the price pill in the gifts shop
        private final StarsReactionsSheet.Particles particles = new StarsReactionsSheet.Particles(StarsReactionsSheet.Particles.TYPE_RADIAL, 25);
        private final RectF particlesBounds = new RectF();
        private final Path pillPath = new Path();
        private final RectF cardRect = new RectF();
        private final Path cardPath = new Path();
        private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private JSONObject frame;

        FrameCardView(Context context) {
            super(context);
            text.setTextSize(dp(15));
            text.setTypeface(AndroidUtilities.bold());
            small.setTextSize(dp(11));
            TLRPC.User self = UserConfig.getInstance(currentAccount).getCurrentUser();
            avatar.setForUserOrChat(self, new AvatarDrawable(self));
        }

        void bind(JSONObject f) {
            frame = f;
            requestLayout();
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            boolean card = frame != null && "card".equals(frame.optString("kind"));
            setMeasuredDimension(w, card ? (int) ((w - dp(10)) * 205f / 336f + dp(70)) : (int) (w * 1.12f));
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            avatar.onAttachedToWindow();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            avatar.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (frame == null) {
                return;
            }
            float w = getWidth(), h = getHeight(), m = dp(5);
            r.set(m, m, w - m, h - m);
            bg.setColor(Theme.getColor(Theme.key_windowBackgroundWhite));
            canvas.drawRoundRect(r, dp(16), dp(16), bg);

            int id = frame.optInt("id");
            final boolean card = "card".equals(frame.optString("kind"));
            float cx = w / 2f;
            if (card) {
                // the card skin itself, rounded like the wallet card
                float cw = w - 2 * m - dp(16), chh = cw * 205f / 336f;
                cardRect.set(cx - cw / 2f, m + dp(8), cx + cw / 2f, m + dp(8) + chh);
                Bitmap skin = AvatarFrames.getCardSkinById(id, this);
                canvas.save();
                cardPath.rewind();
                cardPath.addRoundRect(cardRect, cw * 25.2f / 336f, cw * 25.2f / 336f, Path.Direction.CW);
                canvas.clipPath(cardPath);
                if (skin != null) {
                    canvas.drawBitmap(skin, null, cardRect, bitmapPaint);
                } else {
                    bitmapPaint.setColor(pillBg());
                    canvas.drawRect(cardRect, bitmapPaint);
                }
                canvas.restore();
                small.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
                String title = frame.optString("title");
                canvas.drawText(title, cx - small.measureText(title) / 2f, cardRect.bottom + dp(15), small);
            } else {
                float size = (w - 2 * m) * 0.40f, cy = m + (h - 2 * m) * 0.42f;
                avatar.setImageCoords(cx - size / 2f, cy - size / 2f, size, size);
                avatar.setRoundRadius((int) (size / 2f));
                avatar.draw(canvas);
                AvatarFrames.drawFrame(canvas, id, cx, cy, size, 1f, this);
            }

            // price pill: light blue with the GRAM icon (like the gift price pill, but blue)
            boolean isOwned = owned.contains(id);
            boolean isEquipped = card ? equippedCardId != null && equippedCardId == id : equippedId != null && equippedId == id;
            String label = isEquipped ? t("Надета", "Worn") : isOwned ? t("Надеть", "Wear") : frame.optString("price");
            boolean withIcon = !isOwned;
            float iconSize = dp(17);
            float tw = text.measureText(label);
            float pw = tw + dp(20) + (withIcon ? iconSize + dp(5) : 0), ph = dp(28);
            float py = h - m - dp(12) - ph;
            r.set(cx - pw / 2f, py, cx + pw / 2f, py + ph);
            pill.setColor(pillBg());
            canvas.drawRoundRect(r, ph / 2f, ph / 2f, pill);
            if (withIcon && LiteMode.isEnabled(LiteMode.FLAG_PARTICLES)) {
                if (!particlesBounds.equals(r)) {
                    particlesBounds.set(r);
                    particles.setBounds(r);
                    pillPath.rewind();
                    pillPath.addRoundRect(r, ph / 2f, ph / 2f, Path.Direction.CW);
                }
                particles.process();
                canvas.save();
                canvas.clipPath(pillPath);
                particles.draw(canvas, Theme.multAlpha(pillText(), .55f));
                canvas.restore();
                postInvalidateOnAnimation();
            }
            float x = r.left + dp(10);
            if (withIcon) {
                Drawable icon = gramIcon(getContext(), 17);
                icon.setBounds((int) x, (int) (py + (ph - iconSize) / 2f), (int) (x + iconSize), (int) (py + (ph + iconSize) / 2f));
                icon.draw(canvas);
                x += iconSize + dp(5);
            }
            text.setColor(pillText());
            canvas.drawText(label, x, py + ph / 2f - (text.descent() + text.ascent()) / 2f, text);

            if (!frame.isNull("left")) {
                String left = t("осталось ", "left ") + frame.optInt("left");
                small.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
                canvas.drawText(left, cx - small.measureText(left) / 2f, m + dp(16), small);
            }
        }
    }

    // ---------- purchase sheet ----------

    private void openFrame(JSONObject f) {
        Context context = getContext();
        if (context == null) {
            return;
        }
        final int id = f.optInt("id");
        final boolean card = "card".equals(f.optString("kind"));
        final boolean isOwned = owned.contains(id);
        final boolean isEquipped = card ? equippedCardId != null && equippedCardId == id : equippedId != null && equippedId == id;

        BottomSheet sheet = new BottomSheet(context, false);
        LinearLayout ll = new LinearLayout(context);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding(dp(20), dp(16), dp(20), dp(16));

        if (card) {
            ll.addView(new CardPreview(context, id), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 210));
        } else {
            BigPreview preview = new BigPreview(context, id);
            ll.addView(preview, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 230));
        }

        TextView title = new TextView(context);
        title.setText(f.optString("title"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        title.setTypeface(AndroidUtilities.bold());
        title.setGravity(Gravity.CENTER);
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        ll.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 8, 0, 0));

        TextView info = new TextView(context);
        info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        info.setGravity(Gravity.CENTER);
        info.setTextColor(Theme.getColor(Theme.key_dialogTextGray3));
        String left = f.isNull("left") ? "" : "  ·  " + t("осталось ", "left ") + f.optInt("left");
        info.setText((balance != null ? t("Ваш баланс: ", "Your balance: ") + balance + " GRAM" : "") + left);
        ll.addView(info, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));

        TextView error = new TextView(context);
        error.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        error.setGravity(Gravity.CENTER);
        error.setTextColor(Theme.getColor(Theme.key_text_RedRegular));
        error.setVisibility(View.GONE);
        ll.addView(error, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 8, 0, 0));

        TextView button = new TextView(context);
        button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        button.setTypeface(AndroidUtilities.bold());
        button.setTextColor(0xFFFFFFFF);
        button.setGravity(Gravity.CENTER);
        button.setCompoundDrawablePadding(dp(6));
        GradientDrawable bgd = new GradientDrawable();
        bgd.setCornerRadius(dp(12));
        bgd.setColor(0xFF2A8DF0);
        button.setBackground(bgd);
        if (isEquipped) {
            button.setText(card ? t("Снять карточку", "Remove card") : t("Снять рамку", "Remove frame"));
        } else if (isOwned) {
            button.setText(t("Надеть", "Wear"));
        } else {
            button.setText(t("Купить за ", "Buy for ") + f.optString("price") + " GRAM");
        }
        ll.addView(button, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 50, 0, 14, 0, 0));

        button.setOnClickListener(v -> {
            if (!loaded) {
                error.setText(t("Подождите, подтверждаем аккаунт…", "Please wait, verifying your account…"));
                error.setVisibility(View.VISIBLE);
                return;
            }
            button.setEnabled(false);
            button.setAlpha(0.6f);
            error.setVisibility(View.GONE);
            final long self = UserConfig.getInstance(currentAccount).getClientUserId();
            try {
                if (isOwned) {
                    JSONObject body = new JSONObject().put(card ? "card_id" : "frame_id", isEquipped ? JSONObject.NULL : id);
                    AvatarFrames.call(currentAccount, "POST", "api/equip", body, (res, err) -> {
                        if (res == null) {
                            fail(button, error, err);
                            return;
                        }
                        if (card) {
                            equippedCardId = isEquipped ? null : id;
                            AvatarFrames.setLocalCardEquipped(self, equippedCardId);
                        } else {
                            equippedId = isEquipped ? null : id;
                            AvatarFrames.setLocalEquipped(self, equippedId);
                        }
                        adapter.notifyDataSetChanged();
                        sheet.dismiss();
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.done, card
                                ? (isEquipped ? t("Карточка снята", "Card removed") : t("Карточка установлена", "Card is on"))
                                : (isEquipped ? t("Рамка снята", "Frame removed") : t("Рамка надета", "Frame is on"))).show();
                    });
                } else {
                    AvatarFrames.call(currentAccount, "POST", "api/buy", new JSONObject().put("frame_id", id), (res, err) -> {
                        if (res == null) {
                            fail(button, error, err);
                            return;
                        }
                        owned.add(id);
                        balance = res.optString("balance", balance);
                        if (card) {
                            equippedCardId = id;
                            AvatarFrames.setLocalCardEquipped(self, id);
                        } else {
                            equippedId = id;
                            AvatarFrames.setLocalEquipped(self, id);
                        }
                        updateBalance();
                        adapter.notifyDataSetChanged();
                        sheet.dismiss();
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.done, card
                                ? t("Карточка куплена и установлена", "Card bought and set")
                                : t("Рамка куплена и надета", "Frame bought and put on")).show();
                    });
                }
            } catch (Throwable e) {
                fail(button, error, "ERROR");
            }
        });

        sheet.setCustomView(ll);
        showDialog(sheet);
    }

    private void fail(TextView button, TextView error, String err) {
        button.setEnabled(true);
        button.setAlpha(1f);
        error.setText(errorText(err));
        error.setVisibility(View.VISIBLE);
    }

    /** Big card preview in the purchase sheet: the skin with the wallet card's rounded corners. */
    private static class CardPreview extends View {
        private final int cardId;
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        CardPreview(Context context, int cardId) {
            super(context);
            this.cardId = cardId;
            textPaint.setTypeface(AndroidUtilities.bold());
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float ch = getHeight() - dp(8), cw = ch * 336f / 205f;
            if (cw > getWidth()) {
                cw = getWidth();
                ch = cw * 205f / 336f;
            }
            rect.set((getWidth() - cw) / 2f, (getHeight() - ch) / 2f, (getWidth() + cw) / 2f, (getHeight() + ch) / 2f);
            Bitmap skin = AvatarFrames.getCardSkinById(cardId, this);
            canvas.save();
            path.rewind();
            path.addRoundRect(rect, cw * 25.2f / 336f, cw * 25.2f / 336f, Path.Direction.CW);
            canvas.clipPath(path);
            if (skin != null) {
                canvas.drawBitmap(skin, null, rect, paint);
            } else {
                paint.setColor(pillBg());
                canvas.drawRect(rect, paint);
            }
            canvas.restore();
            // balance mock in the card's own layout
            float s = cw / 336f;
            Drawable icon = gramIcon(getContext(), 20);
            icon.setBounds((int) (rect.left + 18 * s), (int) (rect.top + 80 * s), (int) (rect.left + 44 * s), (int) (rect.top + 106 * s));
            icon.draw(canvas);
            textPaint.setTextSize(24 * s);
            textPaint.setColor(0xFFFFFFFF);
            canvas.drawText("GRAM", rect.left + 52 * s, rect.top + 102 * s, textPaint);
        }
    }

    private class BigPreview extends View {
        private final ImageReceiver avatar = new ImageReceiver(this);
        private final int frameId;

        BigPreview(Context context, int frameId) {
            super(context);
            this.frameId = frameId;
            TLRPC.User self = UserConfig.getInstance(currentAccount).getCurrentUser();
            avatar.setForUserOrChat(self, new AvatarDrawable(self));
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            avatar.onAttachedToWindow();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            avatar.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float size = getHeight() * AvatarFrames.AVATAR_RATIO * 0.98f;
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            avatar.setImageCoords(cx - size / 2f, cy - size / 2f, size, size);
            avatar.setRoundRadius((int) (size / 2f));
            avatar.draw(canvas);
            AvatarFrames.drawFrame(canvas, frameId, cx, cy, size, 1f, this);
        }
    }
}

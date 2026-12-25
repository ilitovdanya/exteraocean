package com.exteragram.messenger.autobuy;

import static com.exteragram.messenger.autobuy.AutoBuyApi.tr;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RadialProgressView;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.ProfileActivity;
import org.telegram.ui.Stars.StarsController;
import org.telegram.ui.Stars.StarsIntroActivity;

import java.util.ArrayList;
import java.util.UUID;

/** Auto-buy of new shop gifts: the switch, the rules in plain words and what was bought. */
public class AutoBuyActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {

    private AutoBuyApi.State state;
    private String error;
    private boolean loading, saving, buying;
    private int selectedPlan;
    private final String[] planNonce = new String[8];

    private FrameLayout root;
    private int builtLook;
    private final Runnable rebuild = this::rebuild;
    private NestedScrollView scroll;
    private FrameLayout bar;
    private View barBackground;
    private TextView barTitle, lead;
    private HeroView hero;
    private ToggleView toggle;
    private LinearLayout content;

    /** The row on the Premium screen. */
    public static String rowTitle() {
        return tr("Автопокупка подарков", "Gift auto-buy");
    }

    public static String rowText() {
        return tr("Новые подарки купятся сами, даже если приложение закрыто.", "New gifts buy themselves, even while the app is closed.");
    }

    @Override
    public boolean onFragmentCreate() {
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.starBalanceUpdated);
        state = AutoBuyApi.cached(currentAccount, getUserConfig().getClientUserId());
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.starBalanceUpdated);
        AndroidUtilities.cancelRunOnUIThread(rebuild);
        super.onFragmentDestroy();
    }

    @Override
    public void onResume() {
        super.onResume();
        rebuild();
        load();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        final StarsController stars = StarsController.getInstance(currentAccount);
        if (id == NotificationCenter.starBalanceUpdated && state != null && stars.balanceAvailable() && stars.getBalance().amount != state.balance) {
            state.balance = stars.getBalance().amount;
            update();
        }
    }

    @Override
    public ActionBar createActionBar(Context context) {
        final ActionBar actionBar = super.createActionBar(context);
        actionBar.setAddToContainer(false);
        return actionBar;
    }

    @Override
    public boolean isLightStatusBar() {
        return !AutoBuyUi.dark();
    }

    @Override
    public View createView(Context context) {
        root = new FrameLayout(context);
        fragmentView = root;
        build();
        return fragmentView;
    }

    @Override
    public ArrayList<ThemeDescription> getThemeDescriptions() {
        final ArrayList<ThemeDescription> list = new ArrayList<>();
        // called on every frame of the theme change animation
        list.add(new ThemeDescription(null, 0, null, null, null, () -> {
            if (root == null || builtLook == AutoBuyUi.look()) return;
            AndroidUtilities.cancelRunOnUIThread(rebuild);
            AndroidUtilities.runOnUIThread(rebuild, 80);
        }, Theme.key_windowBackgroundGray));
        return list;
    }

    /** Takes the colours of another theme or accent. */
    private void rebuild() {
        if (root == null || builtLook == AutoBuyUi.look()) return;
        final int y = scroll.getScrollY();
        build();
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void build() {
        final Context context = root.getContext();
        builtLook = AutoBuyUi.look();
        root.removeAllViews();
        root.setBackgroundColor(AutoBuyUi.back());

        final LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setClipChildren(false);
        hero = new HeroView(context);
        column.addView(hero, new LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, AndroidUtilities.statusBarHeight + dp(216)));
        column.addView(AutoBuyUi.title(context, 25, tr("Автопокупка подарков", "Gift auto-buy")), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 0, 16, 0));
        lead = AutoBuyUi.text(context, 15.5f, AutoBuyUi.gray(), false);
        lead.setGravity(Gravity.CENTER);
        lead.setLineSpacing(dp(2), 1f);
        column.addView(lead, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 32, 7, 32, 0));
        toggle = new ToggleView(context);
        toggle.setOnClickListener(v -> onToggle());
        column.addView(toggle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 66, 12, 16, 12, 0));
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        column.addView(content, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 24));

        scroll = new NestedScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(column);
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        bar = new FrameLayout(context);
        barBackground = new View(context);
        barBackground.setBackgroundColor(AutoBuyUi.back());
        bar.addView(barBackground, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        barTitle = AutoBuyUi.text(context, 18, AutoBuyUi.ink(), true);
        barTitle.setText(tr("Автопокупка подарков", "Gift auto-buy"));
        barTitle.setSingleLine();
        barTitle.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(barTitle, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 44, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 64, 0, 64, 4));
        barTitle.setGravity(Gravity.CENTER_VERTICAL);
        final ImageView back = round(R.drawable.ic_ab_back, tr("Назад", "Back"));
        back.setOnClickListener(v -> finishFragment());
        bar.addView(back, LayoutHelper.createFrame(42, 42, Gravity.BOTTOM | Gravity.LEFT, 14, 0, 0, 5));
        final ImageView help = round(R.drawable.settings_faq, tr("Как это работает", "How it works"));
        help.setOnClickListener(v -> showHelp());
        bar.addView(help, LayoutHelper.createFrame(42, 42, Gravity.BOTTOM | Gravity.RIGHT, 0, 0, 14, 5));
        final FrameLayout.LayoutParams barParams = LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 0, Gravity.TOP);
        barParams.height = AndroidUtilities.statusBarHeight + dp(52);
        root.addView(bar, barParams);
        scroll.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener) (v, x, y, oldX, oldY) -> updateBar(y));
        updateBar(0);
        update();
    }

    private void updateBar(int y) {
        // the background covers the big title before the small one appears
        barBackground.setAlpha(Math.max(0, Math.min(1, (y - dp(136)) / (float) dp(24))));
        barTitle.setAlpha(Math.max(0, Math.min(1, (y - dp(186)) / (float) dp(20))));
    }

    private ImageView round(int icon, String description) {
        final ImageView view = new ImageView(getContext());
        view.setImageResource(icon);
        view.setColorFilter(AutoBuyUi.ink());
        view.setScaleType(ImageView.ScaleType.CENTER);
        view.setBackground(AutoBuyUi.round(ColorUtils.setAlphaComponent(AutoBuyUi.card(), 215), 21));
        view.setContentDescription(description);
        ScaleStateListAnimator.apply(view);
        return view;
    }

    // ---- data

    private void load() {
        if (loading || saving || buying) return;
        loading = true;
        error = null;
        if (state == null) update();
        AutoBuyApi.load(currentAccount, getUserConfig().getClientUserId(), (result, code) -> {
            loading = false;
            if (saving || buying) return; // a newer answer is on its way
            if (result != null) state = result;
            else if (state == null) error = AutoBuyApi.errorText(code);
            update();
        });
    }

    private void save(AutoBuyApi.Settings settings) {
        if (state == null || saving) return;
        final AutoBuyApi.Settings before = state.settings;
        state.settings = settings;
        saving = true;
        update();
        AutoBuyApi.save(currentAccount, getUserConfig().getClientUserId(), settings, (result, code) -> {
            saving = false;
            if (result != null) state = result;
            else {
                state.settings = before;
                toast(AutoBuyApi.errorText(code));
            }
            update();
        });
    }

    private void toast(String text) {
        if (getParentActivity() != null && root != null) BulletinFactory.of(this).createErrorBulletin(text).show();
    }

    private void onToggle() {
        if (state == null || saving) return;
        final AutoBuyApi.Settings s = state.settings.copy();
        s.enabled = !s.enabled;
        save(s);
    }

    private void topUp() {
        new StarsIntroActivity.StarsOptionsSheet(getContext(), getResourceProvider()).show();
    }

    private void buyPremium() {
        if (buying || state == null || state.plans.isEmpty()) return;
        final int index = Math.min(selectedPlan, state.plans.size() - 1);
        final AutoBuyApi.Plan plan = state.plans.get(index);
        if (state.balance < plan.stars) {
            topUp();
            return;
        }
        final int slot = Math.min(index, planNonce.length - 1);
        if (planNonce[slot] == null) planNonce[slot] = UUID.randomUUID().toString();
        buying = true;
        update();
        AutoBuyApi.buyPremium(currentAccount, getUserConfig().getClientUserId(), plan.months, planNonce[slot], (result, code) -> {
            buying = false;
            if (result != null) {
                planNonce[slot] = null;
                state = result;
                StarsController.getInstance(currentAccount).invalidateBalance();
                if (getParentActivity() != null) {
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.stars_topup, tr("Premium подключён", "Premium is active"),
                            tr("Теперь включите автопокупку", "Now turn on auto-buy")).show();
                }
            } else {
                // the server refused: the next try is a new purchase. After a lost connection it stays the same one.
                if (code.contains("EXPIRED") || code.contains("MISMATCH") || code.contains("BALANCE_TOO_LOW")) planNonce[slot] = null;
                toast(AutoBuyApi.errorText(code));
            }
            update();
        });
    }

    private void showHelp() {
        new AlertDialog.Builder(getContext(), getResourceProvider())
                .setTitle(tr("Как это работает", "How it works"))
                .setMessage(tr("Когда в магазине появляется новый подарок, сервер сам покупает его по вашим правилам. Приложение может быть закрыто.\n\n"
                                + "Если желающих много, сначала каждому достаётся по одному подарку в случайном порядке. Часть тиража всегда остаётся для обычной покупки.\n\n"
                                + "Звёзды списываются только за купленные подарки. Больше вашего лимита на день и ниже остатка на балансе автопокупка не потратит.\n\n"
                                + "Работает, пока у вас есть Premium. Аккаунту должно быть не меньше 7 дней.",
                        "When a new gift appears in the shop, the server buys it for you by your rules. The app may be closed.\n\n"
                                + "When there are many buyers, everyone first gets one copy in random order. Part of every run is always left for regular purchases.\n\n"
                                + "Stars are only charged for gifts you got. Auto-buy never goes over your daily limit or below the balance you keep.\n\n"
                                + "It works while you have Premium. The account must be at least 7 days old."))
                .setPositiveButton(tr("Понятно", "Got it"), null)
                .show();
    }

    // ---- content

    private void update() {
        if (content == null) return;
        final Context context = content.getContext();
        content.removeAllViews();
        hero.set(state);
        final boolean premium = state != null && state.premiumUntil > 0;
        lead.setText(state != null && !premium ? tr("Доступна с OceanGram Premium", "Available with OceanGram Premium")
                : tr("Выйдет новый подарок, и он купится сам, даже если приложение закрыто", "A new gift comes out and buys itself, even while the app is closed"));
        toggle.setVisibility(premium ? View.VISIBLE : View.GONE);
        if (state == null) {
            if (error == null) {
                final RadialProgressView progress = new RadialProgressView(context);
                progress.setSize(dp(34));
                progress.setProgressColor(AutoBuyUi.accent());
                content.addView(progress, LayoutHelper.createLinear(60, 60, Gravity.CENTER_HORIZONTAL, 0, 40, 0, 0));
            } else {
                final TextView text = AutoBuyUi.text(context, 16, AutoBuyUi.ink(), false);
                text.setGravity(Gravity.CENTER);
                text.setText(error);
                content.addView(text, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 36, 36, 36, 0));
                final TextView retry = AutoBuyUi.button(context, tr("Повторить", "Try again"), true, AutoBuyUi.card());
                retry.setOnClickListener(v -> load());
                content.addView(retry, LayoutHelper.createLinear(220, 50, Gravity.CENTER_HORIZONTAL, 0, 20, 0, 0));
            }
            return;
        }
        if (!premium) {
            addPremium(context);
            return;
        }
        toggle.set(state.settings.enabled, status());
        addRules(context);
        addBalance(context);
        addResults(context);
    }

    private String status() {
        final AutoBuyApi.Settings s = state.settings;
        if (!s.enabled) return tr("Нажмите, чтобы включить", "Tap to turn on");
        if (state.activeFrom > 0) return tr("Начнёт " + AutoBuyUi.date(state.activeFrom) + ", аккаунту нужно 7 дней", "Starts " + AutoBuyUi.date(state.activeFrom) + ", 7 days of account age needed");
        if (state.spentToday >= s.dailyLimit) return tr("Лимит на сегодня потрачен", "Today's limit is spent");
        if (state.balance <= s.reserve) return tr("Не хватает звёзд на балансе", "Not enough Stars on the balance");
        return tr("Ждём следующий подарок", "Waiting for the next gift");
    }

    private LinearLayout card(Context context) {
        final LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(AutoBuyUi.round(AutoBuyUi.card(), 22));
        content.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12, 12, 12, 0));
        return card;
    }

    private void addRules(Context context) {
        final LinearLayout card = card(context);
        final FrameLayout head = new FrameLayout(context);
        final TextView title = AutoBuyUi.text(context, 15, AutoBuyUi.accent(), true), hint = AutoBuyUi.text(context, 13.5f, AutoBuyUi.gray(), false);
        title.setText(tr("Правила", "Rules"));
        hint.setText(tr("Нажмите, чтобы изменить", "Tap to change"));
        head.addView(title, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.BOTTOM));
        head.addView(hint, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.RIGHT | Gravity.BOTTOM));
        card.addView(head, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 18, 14, 18, 6));

        final AutoBuyApi.Settings s = state.settings;
        rule(card, tr("Покупать", "Buy"), s.limitedOnly ? tr("лимитированные", "limited gifts") : tr("все новые подарки", "all new gifts"), "", v ->
                AutoBuySheet.choice(context, tr("Какие подарки покупать", "Which gifts to buy"),
                        new String[]{tr("Все новые подарки", "All new gifts"), tr("Только лимитированные", "Only limited gifts")},
                        new String[]{tr("И редкие, и те, что продаются без лимита", "Both limited and unlimited ones"), tr("У которых есть тираж", "The ones with a fixed number of copies")},
                        s.limitedOnly ? 1 : 0, i -> {
                            final AutoBuyApi.Settings next = s.copy();
                            next.limitedOnly = i == 1;
                            save(next);
                        }));
        rule(card, s.maxPrice == 0 ? tr("По", "At") : tr("Не дороже", "Up to"), s.maxPrice == 0 ? tr("любой цене", "any price") : AutoBuyUi.stars(s.maxPrice),
                s.maxPrice == 0 ? "" : tr("за штуку", "each"), v -> AutoBuySheet.price(context, state, value -> {
                    final AutoBuyApi.Settings next = s.copy();
                    next.maxPrice = value;
                    save(next);
                }));
        rule(card, tr("Не больше", "At most"), s.maxCount + " " + tr(AutoBuyUi.plural(s.maxCount, "штуки", "штук", "штук"), s.maxCount == 1 ? "copy" : "copies"), tr("каждого", "of each"), v ->
                AutoBuySheet.count(context, state, value -> {
                    final AutoBuyApi.Settings next = s.copy();
                    next.maxCount = value;
                    save(next);
                }));
        rule(card, tr("Тратить до", "Spend up to"), AutoBuyUi.stars(s.dailyLimit), tr("в день", "a day"), v -> AutoBuySheet.daily(context, state, value -> {
            final AutoBuyApi.Settings next = s.copy();
            next.dailyLimit = value;
            save(next);
        }));
        rule(card, tr("Оставлять", "Keep"), AutoBuyUi.stars(s.reserve), tr("на балансе", "on the balance"), v -> AutoBuySheet.reserve(context, state, value -> {
            final AutoBuyApi.Settings next = s.copy();
            next.reserve = value;
            save(next);
        }));
        String target = tr("в мой профиль", "my profile");
        int selected = 0;
        final String[] names = new String[state.channels.size() + 1], infos = new String[names.length];
        names[0] = tr("В мой профиль", "To my profile");
        for (int i = 0; i < state.channels.size(); i++) {
            names[i + 1] = state.channels.get(i).title;
            infos[i + 1] = tr("Ваш канал", "Your channel");
            if (state.channels.get(i).id == s.channelId) {
                selected = i + 1;
                target = tr("в ", "") + state.channels.get(i).title;
            }
        }
        final int current = selected;
        rule(card, tr("Присылать", "Send to"), target, "", v -> AutoBuySheet.choice(context, tr("Куда присылать подарки", "Where to send gifts"), names, infos, current, i -> {
            final AutoBuyApi.Settings next = s.copy();
            next.channelId = i == 0 ? 0 : state.channels.get(i - 1).id;
            save(next);
        }));
        card.addView(new View(context), LayoutHelper.createLinear(1, 10));
    }

    /** "Not above [500 ⭐] each": the middle part is the button. */
    private void rule(LinearLayout card, String before, CharSequence value, String after, View.OnClickListener click) {
        final Context context = card.getContext();
        final float size = AndroidUtilities.displaySize.x < dp(350) ? 16 : 18;
        final LinearLayout line = new LinearLayout(context);
        line.setGravity(Gravity.CENTER_VERTICAL);
        final TextView left = AutoBuyUi.text(context, size, AutoBuyUi.ink(), false);
        left.setText(before);
        line.addView(left);
        final TextView pill = AutoBuyUi.text(context, size, AutoBuyUi.accent(), true);
        pill.setText(value);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(11), 0, dp(11), 0);
        pill.setSingleLine();
        pill.setEllipsize(TextUtils.TruncateAt.END);
        pill.setBackground(AutoBuyUi.round(AutoBuyUi.soft(AutoBuyUi.card()), 12));
        pill.setOnClickListener(click);
        ScaleStateListAnimator.apply(pill, .05f, 1.5f);
        line.addView(pill, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 33, 7, 0, 7, 0));
        if (!after.isEmpty()) {
            final TextView right = AutoBuyUi.text(context, size, AutoBuyUi.ink(), false);
            right.setText(after);
            right.setSingleLine();
            line.addView(right);
        }
        card.addView(line, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 18, 0, 12, 0));
    }

    private void addBalance(Context context) {
        final LinearLayout card = card(context);
        final LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        final ImageView star = new ImageView(context);
        star.setImageResource(R.drawable.star_small_inner);
        row.addView(star, LayoutHelper.createLinear(38, 38));
        final AutoBuyApi.Settings s = state.settings;
        final long free = Math.max(0, state.balance - s.reserve), gifts = s.maxPrice == 0 ? 0 : free / s.maxPrice;
        final String info = s.maxPrice == 0 ? tr("Можно потратить " + AutoBuyUi.number(free), AutoBuyUi.number(free) + " can be spent")
                : gifts == 0 ? tr("Не хватит на подарок по вашей цене", "Not enough for a gift at your price")
                : tr("Хватит на " + AutoBuyUi.number(gifts) + " " + AutoBuyUi.plural(gifts, "подарок", "подарка", "подарков"), "Enough for " + AutoBuyUi.number(gifts) + (gifts == 1 ? " gift" : " gifts"));
        row.addView(texts(context, AutoBuyUi.number(state.balance) + tr(" на балансе", " on the balance"), info, AutoBuyUi.ink()), LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 11, 0, 6, 0));
        final TextView add = AutoBuyUi.text(context, 14.5f, AutoBuyUi.accent(), true);
        add.setText(tr("Пополнить", "Top up"));
        add.setGravity(Gravity.CENTER);
        add.setPadding(dp(13), 0, dp(13), 0);
        add.setBackground(AutoBuyUi.round(AutoBuyUi.soft(AutoBuyUi.card()), 17));
        add.setOnClickListener(v -> topUp());
        ScaleStateListAnimator.apply(add);
        row.addView(add, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 35));
        card.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 66, 16, 0, 14, 0));
    }

    private LinearLayout texts(Context context, CharSequence title, CharSequence info, int color) {
        final LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        final TextView a = AutoBuyUi.text(context, 16.5f, color, true), b = AutoBuyUi.text(context, 14, AutoBuyUi.gray(), false);
        a.setText(title);
        a.setSingleLine();
        a.setEllipsize(TextUtils.TruncateAt.END);
        b.setText(info);
        b.setMaxLines(2);
        texts.addView(a);
        texts.addView(b, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        return texts;
    }

    private void addResults(Context context) {
        if (state.results.isEmpty()) return;
        final LinearLayout card = card(context);
        final TextView title = AutoBuyUi.text(context, 15, AutoBuyUi.accent(), true);
        title.setText(tr("Последние подарки", "Recent gifts"));
        card.addView(title, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 18, 14, 18, 2));
        for (int i = 0; i < Math.min(10, state.results.size()); i++) {
            final AutoBuyApi.Result result = state.results.get(i);
            final boolean bought = result.count > 0;
            if (i > 0) {
                final View line = new View(context);
                line.setBackgroundColor(AutoBuyUi.shade(AutoBuyUi.card(), .09f));
                final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, 1);
                params.leftMargin = dp(77);
                card.addView(line, params);
            }
            final LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(18), 0, dp(18), 0);
            final BackupImageView image = AutoBuyUi.gift(context, result.gift.document, 46);
            AutoBuyUi.setSkipped(image, !bought);
            row.addView(image, LayoutHelper.createLinear(46, 46));
            row.addView(texts(context, result.gift.title, bought ? AutoBuyUi.pieces(result.count) + ", " + AutoBuyUi.date(result.date) : AutoBuyUi.reason(result.reason),
                    bought ? AutoBuyUi.ink() : AutoBuyUi.gray()), LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 13, 0, 8, 0));
            final TextView price = AutoBuyUi.text(context, bought ? 16 : 14, bought ? AutoBuyUi.ink() : AutoBuyUi.gray(), bought);
            price.setText(bought ? AutoBuyUi.stars(-result.stars) : tr("Не куплен", "Skipped"));
            row.addView(price);
            if (bought) {
                row.setBackground(Theme.createSelectorDrawable(AutoBuyUi.shade(AutoBuyUi.card(), .06f), Theme.RIPPLE_MASK_ALL));
                row.setOnClickListener(v -> AutoBuySheet.bought(context, result, state.balance, this::openGifts));
            }
            card.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 66));
        }
        card.setClipToOutline(true);
    }

    private void openGifts() {
        final Bundle args = new Bundle();
        args.putLong("user_id", getUserConfig().getClientUserId());
        args.putBoolean("my_profile", true);
        args.putBoolean("open_gifts", true);
        presentFragment(new ProfileActivity(args));
    }

    // ---- without Premium

    private void addPremium(Context context) {
        final LinearLayout card = card(context);
        card.setPadding(0, dp(8), 0, dp(8));
        benefit(card, R.drawable.outline_message_time_24, tr("Ловит новинки днём и ночью", "Watches for new gifts day and night"));
        benefit(card, R.drawable.settings_policy, tr("Не потратит больше разрешённого", "Never spends more than you allow"));
        benefit(card, R.drawable.settings_premium, tr("И всё остальное в Premium", "Plus everything else in Premium"));
        if (state.plans.isEmpty()) return;
        selectedPlan = Math.min(selectedPlan, state.plans.size() - 1);
        final AutoBuyApi.Plan shortest = state.plans.get(state.plans.size() - 1);
        for (int i = 0; i < state.plans.size(); i++) {
            final int index = i;
            final AutoBuyApi.Plan plan = state.plans.get(i);
            final int off = (int) Math.round(100 - 100.0 * plan.stars * shortest.months / (plan.months * (double) shortest.stars));
            final AutoBuySheet.OptionView option = new AutoBuySheet.OptionView(context, AutoBuyUi.card());
            option.set(plan.months + " " + tr(AutoBuyUi.plural(plan.months, "месяц", "месяца", "месяцев"), plan.months == 1 ? "month" : "months"), off > 0 ? "−" + off + "%" : null,
                    AutoBuyUi.stars(AutoBuyUi.number(Math.round(plan.stars / (double) plan.months)) + "⭐" + tr(" в месяц", " a month")), AutoBuyUi.stars(plan.stars), i == selectedPlan);
            option.setOnClickListener(v -> {
                if (buying || selectedPlan == index) return;
                selectedPlan = index;
                update();
            });
            content.addView(option, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, i == 0 ? 16 : 10, 14, 0));
        }
        final AutoBuyApi.Plan plan = state.plans.get(selectedPlan);
        final TextView buy = AutoBuyUi.button(context, buying ? tr("Подключаем…", "One moment…") : AutoBuyUi.stars(tr("Купить за ", "Buy for ") + AutoBuyUi.number(plan.stars) + "⭐"), true, AutoBuyUi.card());
        buy.setOnClickListener(v -> buyPremium());
        buy.setEnabled(!buying);
        content.addView(buy, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 52, 16, 18, 16, 0));
        final TextView have = AutoBuyUi.text(context, 14, AutoBuyUi.gray(), false);
        have.setGravity(Gravity.CENTER);
        final long missing = plan.stars - state.balance;
        have.setText(AutoBuyUi.stars(tr("У вас ", "You have ") + AutoBuyUi.number(state.balance) + "⭐" + (missing > 0 ? tr(", не хватает ", ", you need ") + AutoBuyUi.number(missing) + "⭐" + tr("", " more") : "")));
        content.addView(have, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 20, 11, 20, 0));
    }

    private void benefit(LinearLayout card, int icon, String text) {
        final LinearLayout row = new LinearLayout(card.getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        final ImageView image = new ImageView(card.getContext());
        image.setImageResource(icon);
        image.setColorFilter(AutoBuyUi.accent());
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        row.addView(image, LayoutHelper.createLinear(27, 27));
        final TextView view = AutoBuyUi.text(card.getContext(), 16, AutoBuyUi.ink(), false);
        view.setText(text);
        row.addView(view, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 13, 0, 0, 0));
        card.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 45, 18, 0, 8, 0));
    }

    // ---- parts

    /** The newest gifts in glowing bubbles. */
    private static class HeroView extends FrameLayout {
        // centre x from the middle, centre y, size; the newest gift is the big one
        private static final int[][] PLACES = {{0, 111, 134}, {-130, 122, 82}, {130, 122, 82}, {-86, 54, 48}, {86, 50, 48}};
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private ArrayList<AutoBuyApi.Gift> shown;

        HeroView(Context context) {
            super(context);
            setWillNotDraw(false);
            setClipChildren(false);
        }

        void set(AutoBuyApi.State state) {
            if (state == null || same(state.recent)) return;
            shown = new ArrayList<>(state.recent);
            removeAllViews();
            int place = 0;
            for (AutoBuyApi.Gift gift : shown) {
                if (gift.document == null || place == PLACES.length) continue;
                final int[] p = PLACES[place];
                final GiftBubbleView bubble = new GiftBubbleView(getContext(), gift.document, p[2], place * 260);
                bubble.setTag(p);
                bubble.setAlpha(0);
                bubble.setScaleX(.6f);
                bubble.setScaleY(.6f);
                bubble.animate().alpha(1).scaleX(1).scaleY(1).setStartDelay(place * 45L).setDuration(380).setInterpolator(CubicBezierInterpolator.EASE_OUT_BACK).start();
                addView(bubble);
                place++;
            }
        }

        private boolean same(ArrayList<AutoBuyApi.Gift> gifts) {
            if (shown == null || shown.size() != gifts.size()) return false;
            for (int i = 0; i < gifts.size(); i++) {
                final TLRPC.Document a = shown.get(i).document, b = gifts.get(i).document;
                if ((a == null ? 0 : a.id) != (b == null ? 0 : b.id)) return false;
            }
            return true;
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            final float k = Math.min(1f, (right - left) / (float) dp(372));
            for (int i = 0; i < getChildCount(); i++) {
                final View child = getChildAt(i);
                final int[] p = (int[]) child.getTag();
                final int w = child.getMeasuredWidth(), x = Math.round((right - left) / 2f + dp(p[0]) * k), y = AndroidUtilities.statusBarHeight + dp(p[1]);
                child.layout(x - w / 2, y - w / 2, x - w / 2 + w, y - w / 2 + w);
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            final int tint = ColorUtils.blendARGB(AutoBuyUi.back(), AutoBuyUi.accent(), AutoBuyUi.dark() ? .3f : .17f);
            paint.setShader(new RadialGradient(w / 2f, h * .06f, Math.max(1, Math.max(w * .72f, h)), new int[]{tint, tint & 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawRect(0, 0, getWidth(), getHeight() * 1.6f, paint);
        }
    }

    /** The main switch: filled while auto-buy is on. */
    private static class ToggleView extends FrameLayout {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.drawable.GradientDrawable filled = AutoBuyUi.filled(22), off = AutoBuyUi.round(AutoBuyUi.card(), 22);
        private final TextView title, info;
        private Boolean on;
        private float progress;
        private ValueAnimator animator;

        ToggleView(Context context) {
            super(context);
            setWillNotDraw(false);
            final LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(LinearLayout.VERTICAL);
            title = AutoBuyUi.text(context, 18, 0, true);
            info = AutoBuyUi.text(context, 14, 0, false);
            info.setMaxLines(2);
            texts.addView(title);
            texts.addView(info);
            addView(texts, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 18, 0, 82, 0));
            ScaleStateListAnimator.apply(this, .02f, 1.5f);
        }

        void set(boolean enabled, String status) {
            title.setText(enabled ? tr("Включена", "On") : tr("Выключена", "Off"));
            info.setText(status);
            setContentDescription(tr("Автопокупка, ", "Auto-buy, ") + title.getText() + ", " + status);
            if (on != null && on == enabled) return;
            final boolean animate = on != null;
            on = enabled;
            if (animator != null) animator.cancel();
            if (!animate) {
                progress = enabled ? 1 : 0;
                apply();
                return;
            }
            animator = ValueAnimator.ofFloat(progress, enabled ? 1 : 0);
            animator.setDuration(240);
            animator.setInterpolator(CubicBezierInterpolator.DEFAULT);
            animator.addUpdateListener(a -> {
                progress = (float) a.getAnimatedValue();
                apply();
            });
            animator.start();
        }

        private void apply() {
            title.setTextColor(ColorUtils.blendARGB(AutoBuyUi.ink(), AutoBuyUi.onFill(), progress));
            info.setTextColor(ColorUtils.blendARGB(AutoBuyUi.gray(), ColorUtils.setAlphaComponent(AutoBuyUi.onFill(), 242), progress));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            off.setBounds(0, 0, getWidth(), getHeight());
            off.draw(canvas);
            filled.setBounds(0, 0, getWidth(), getHeight());
            filled.setAlpha(Math.round(progress * 255));
            filled.draw(canvas);
            final float w = dpf2(50), h = dpf2(30), x = getWidth() - dpf2(18) - w, y = (getHeight() - h) / 2f;
            paint.setColor(ColorUtils.blendARGB(AutoBuyUi.shade(AutoBuyUi.card(), .18f), AutoBuyUi.onFill(), progress));
            canvas.drawRoundRect(x, y, x + w, y + h, h / 2, h / 2, paint);
            paint.setColor(ColorUtils.blendARGB(0xFFFFFFFF, AutoBuyUi.fill(), progress));
            canvas.drawCircle(x + h / 2 + (w - h) * progress, y + h / 2, dpf2(11), paint);
        }
    }
}

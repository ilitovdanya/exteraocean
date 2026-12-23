package com.exteragram.messenger.advent;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.Animation;
import android.view.animation.ScaleAnimation;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.Stars.StarsController;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;

/** Advent calendar: ten days, one gift a day. Always dark, as in the design. */
public class AdventSheet extends BottomSheet {

    static final int BACKGROUND = 0xFF1C1C1E;
    private static final int BLUE = 0xFF228FE5;
    private static final int GRAY = 0xFFA5A5AF;

    private static final String[] MONTHS_RU = {"янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек"};
    private static final String[] MONTHS_EN = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};

    private final int account;
    private final LinearLayout grid;
    private final TextView countView;
    private final ButtonWithCounterView button;
    private final AdventOpenView openView;
    private final NestedScrollView scrollView;

    private AdventApi.State state;
    private long stateAt;
    private boolean opening;
    private boolean closed;
    private final Runnable tick = this::updateButton;

    public AdventSheet(Context context, int account) {
        super(context, false);
        this.account = account;
        setBackgroundColor(BACKGROUND);
        fixNavigationBar(BACKGROUND);

        final FrameLayout root = new FrameLayout(context);

        final LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(16), 0, dp(16), dp(82));

        final ImageView seal = new ImageView(context);
        seal.setImageResource(R.drawable.advent_seal);
        column.addView(seal, LayoutHelper.createLinear(172, 126, Gravity.CENTER_HORIZONTAL, 0, 26, 0, 0));

        final TextView title = text(26, 0xFFFFFFFF, true);
        title.setTypeface(AndroidUtilities.getTypeface("fonts/rextrabold.ttf"));
        title.setGravity(Gravity.CENTER);
        title.setText(AdventApi.tr("Адвент-календарь", "Advent calendar"));
        column.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));

        final TextView subtitle = text(15, GRAY, false);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setLineSpacing(dp(2), 1f);
        subtitle.setText(AdventApi.tr("Открывай по подарку в день\nи получай Gram от OceanGram", "Open one gift a day\nand get Grams from OceanGram"));
        column.addView(subtitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 5, 0, 0));

        final FrameLayout header = new FrameLayout(context);
        final TextView period = text(15, 0xFFFFFFFF, true);
        period.setText(AdventApi.tr("25 декабря — 3 января", "December 25 — January 3"));
        header.addView(period, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL));
        countView = text(14, GRAY, false);
        header.addView(countView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.RIGHT | Gravity.CENTER_VERTICAL));
        column.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 25, 0, 9));

        grid = new LinearLayout(context);
        grid.setOrientation(LinearLayout.VERTICAL);
        column.addView(grid, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 24));

        scrollView = new NestedScrollView(context);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.addView(column);
        root.addView(scrollView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final View handle = new View(context);
        final GradientDrawable handleBackground = new GradientDrawable();
        handleBackground.setColor(0xFF515156);
        handleBackground.setCornerRadius(dp(2));
        handle.setBackground(handleBackground);
        root.addView(handle, LayoutHelper.createFrame(36, 4, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 8, 0, 0));

        final ImageView help = round(R.drawable.msg_help, 0, AdventApi.tr("Правила", "Rules"));
        help.setOnClickListener(v -> showRules());
        root.addView(help, LayoutHelper.createFrame(40, 40, Gravity.TOP | Gravity.LEFT, 11, 14, 0, 0));
        final ImageView close = round(R.drawable.msg_close, 0xFF36363B, AdventApi.tr("Закрыть", "Close"));
        close.setPadding(dp(3), dp(3), dp(3), dp(3));
        close.setOnClickListener(v -> dismiss());
        root.addView(close, LayoutHelper.createFrame(26, 26, Gravity.TOP | Gravity.RIGHT, 0, 20, 19, 0));

        openView = new AdventOpenView(context);
        openView.setVisibility(View.GONE);
        openView.setClickable(true);
        root.addView(openView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        button = new ButtonWithCounterView(context, null);
        button.setRoundRadius(14);
        button.setColor(BLUE);
        button.setTextColor(0xFFFFFFFF);
        button.setOnClickListener(v -> onButton());
        root.addView(button, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 50, Gravity.BOTTOM, 16, 0, 16, 16));

        setCustomView(root);
        showDays(null);
        load();
    }

    private TextView text(int size, int color, boolean bold) {
        final TextView view = new TextView(getContext());
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        view.setTextColor(color);
        if (bold) view.setTypeface(AndroidUtilities.bold());
        return view;
    }

    private ImageView round(int icon, int background, String description) {
        final ImageView view = new ImageView(getContext());
        view.setImageResource(icon);
        view.setColorFilter(0xFFC3C3C9);
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        if (background != 0) view.setBackground(Theme.createCircleDrawable(dp(26), background));
        view.setContentDescription(description);
        ScaleStateListAnimator.apply(view);
        return view;
    }

    private void load() {
        button.setLoading(true);
        AdventApi.load(account, (result, error) -> {
            if (closed) return;
            button.setLoading(false);
            if (result != null) setState(result);
            else {
                state = null;
                updateButton();
                toast(error);
            }
        });
    }

    private void setState(AdventApi.State state) {
        this.state = state;
        stateAt = System.currentTimeMillis();
        showDays(state);
        updateButton();
    }

    private void toast(String error) {
        android.widget.Toast.makeText(getContext(), AdventApi.errorText(error), android.widget.Toast.LENGTH_LONG).show();
    }

    private void onButton() {
        if (button.isLoading()) return;
        if (opening) {
            if (openView.getAlpha() < 1) return;
            opening = false;
            updateButton();
            openView.animate().alpha(0).setDuration(220).withEndAction(() -> openView.setVisibility(View.GONE)).start();
            return;
        }
        if (state == null) {
            load();
            return;
        }
        if (!state.canClaim) return;
        button.setLoading(true);
        AdventApi.claim(account, (result, error) -> {
            if (result != null) {
                StarsController.getTonInstance(account).invalidateBalance();
                StarsController.getTonInstance(account).invalidateTransactions(true);
            }
            if (closed) return;
            button.setLoading(false);
            if (result == null) {
                toast(error);
                load();
                return;
            }
            boolean special = false;
            for (AdventApi.Day day : result.days) {
                if (result.today.endsWith(String.format(java.util.Locale.US, "-%02d-%02d", day.month, day.day))) special = day.special;
            }
            state = result;
            stateAt = System.currentTimeMillis();
            opening = true;
            button.setVisibility(View.INVISIBLE);
            openView.setAlpha(0);
            openView.setVisibility(View.VISIBLE);
            openView.animate().alpha(1).setDuration(180).start();
            openView.start(result.amount, special, () -> {
                if (closed) return;
                showDays(state);
                button.setText(AdventApi.tr("Отлично", "Great"), false);
                button.setEnabled(true);
                button.setAlpha(0);
                button.setVisibility(View.VISIBLE);
                button.animate().alpha(1).setDuration(200).start();
            });
        });
    }

    private void updateButton() {
        AndroidUtilities.cancelRunOnUIThread(tick);
        if (closed || opening) return;
        if (state == null) {
            button.setEnabled(true);
            button.setText(AdventApi.tr("Повторить", "Try again"), true);
            return;
        }
        button.setEnabled(state.canClaim);
        if (state.canClaim) {
            button.setText(AdventApi.tr("Забрать", "Claim"), true);
        } else if (!TextUtils.isEmpty(state.refused)) {
            button.setText(AdventApi.tr("Подарки недоступны", "Gifts unavailable"), true);
        } else if (!state.enabled) {
            button.setText(AdventApi.tr("Подарки на паузе", "Gifts are paused"), true);
        } else if (state.nextAt == 0) {
            button.setText(AdventApi.tr("С Новым годом!", "Happy New Year!"), true);
        } else {
            final long left = state.nextAt - state.now - (System.currentTimeMillis() - stateAt) / 1000;
            if (left <= 0) {
                load();
                return;
            }
            final boolean before = "locked".equals(state.days[0].state);
            final long minutes = (left + 59) / 60;
            final String time = minutes >= 60
                    ? AdventApi.tr(minutes / 60 + " ч " + minutes % 60 + " мин", minutes / 60 + "h " + minutes % 60 + "m")
                    : AdventApi.tr(minutes + " мин", minutes + "m");
            button.setText((before ? AdventApi.tr("Первый подарок через ", "First gift in ") : AdventApi.tr("Следующий подарок через ", "Next gift in ")) + time, false);
            AndroidUtilities.runOnUIThread(tick, Math.min(left, (left - 1) % 60 + 1) * 1000);
        }
    }

    private void showDays(AdventApi.State state) {
        final int total = state == null ? 10 : state.days.length;
        countView.setText((state == null ? 0 : state.claimed) + AdventApi.tr(" из ", " of ") + total);
        grid.removeAllViews();
        LinearLayout row = null;
        for (int i = 0; i < total; ++i) {
            if (i % 5 == 0) {
                row = new LinearLayout(getContext());
                grid.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 75, 0, i == 0 ? 0 : 7, 0, 0));
            }
            AdventApi.Day day;
            if (state != null) day = state.days[i];
            else {
                day = new AdventApi.Day();
                day.day = i < 7 ? 25 + i : i - 6;
                day.month = i < 7 ? 12 : 1;
                day.special = i == 7;
                day.state = "locked";
            }
            row.addView(createDay(day), LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f, i % 5 == 0 ? 0 : 7, 0, 0, 0));
        }
    }

    private View createDay(AdventApi.Day day) {
        final boolean today = "today".equals(day.state), opened = "opened".equals(day.state), missed = "missed".equals(day.state);
        final FrameLayout cell = new FrameLayout(getContext());
        final GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                day.special && !missed ? new int[]{0xFF4F3E27, 0xFF3A2C1F} : today ? new int[]{0xFF1B4161, 0xFF1D3A51} : new int[]{0xFF2C2C2F, 0xFF2C2C2F});
        background.setCornerRadius(dp(13));
        if (day.special && !missed) background.setStroke(dp(1.33f), 0xFFE6A439);
        else if (today) background.setStroke(dp(1.66f), 0xFF43ACFF);
        cell.setBackground(background);

        final ImageView icon = new ImageView(getContext());
        final int size;
        if (opened) {
            icon.setImageResource(R.drawable.advent_gram);
            size = 26;
        } else if (day.special && !missed) {
            icon.setImageResource(R.drawable.advent_star);
            final ScaleAnimation pulse = new ScaleAnimation(.92f, 1.12f, .92f, 1.12f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, .5f);
            pulse.setDuration(900);
            pulse.setInterpolator(new AccelerateDecelerateInterpolator());
            pulse.setRepeatMode(Animation.REVERSE);
            pulse.setRepeatCount(Animation.INFINITE);
            icon.startAnimation(pulse);
            size = 42;
        } else if (today) {
            icon.setImageResource(R.drawable.advent_gift);
            size = 46;
        } else {
            icon.setImageResource(R.drawable.msg_mini_lock3);
            icon.setColorFilter(0xFF85858C);
            size = 24;
        }
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        cell.addView(icon, LayoutHelper.createFrame(size, size, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, opened ? 7 : 29 - size / 2f, 0, 0));

        if (opened) {
            final TextView amount = text(14, 0xFFFFFFFF, true);
            amount.setText("+" + day.amount);
            cell.addView(amount, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 32, 0, 0));
        }
        final TextView date = text(12, day.special && !missed ? 0xFFF5B94E : today ? 0xFF8CCBFF : opened ? GRAY : 0xFFE6E6EA, true);
        date.setSingleLine();
        date.setText(day.day + " " + AdventApi.tr(MONTHS_RU[day.month - 1], MONTHS_EN[day.month - 1]));
        cell.addView(date, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 9));
        if (missed) cell.setAlpha(.45f);
        if (today && !opened) {
            cell.setOnClickListener(v -> onButton());
            ScaleStateListAnimator.apply(cell);
        }
        return cell;
    }

    private void showRules() {
        new AlertDialog.Builder(getContext())
                .setTitle(AdventApi.tr("Как это работает", "How it works"))
                .setMessage(AdventApi.tr(
                        "С 25 декабря по 3 января каждый день открывается новый подарок. Внутри 2–5 Gram, а 1 января — особый подарок.\n\nНовый день начинается в 00:00 по Москве. Пропущенный подарок забрать нельзя.\n\nУчаствуют аккаунты, созданные до 25 декабря.",
                        "From December 25 to January 3 a new gift opens every day. There are 2–5 Grams inside, and a special gift on January 1.\n\nA new day starts at 00:00 Moscow time. A missed gift can't be claimed later.\n\nAccounts created before December 25 take part."))
                .setPositiveButton(AdventApi.tr("Понятно", "OK"), null)
                .show();
    }

    @Override
    public void dismiss() {
        closed = true;
        AndroidUtilities.cancelRunOnUIThread(tick);
        super.dismiss();
    }
}

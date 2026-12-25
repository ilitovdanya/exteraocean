package com.exteragram.messenger.autobuy;

import static com.exteragram.messenger.autobuy.AutoBuyApi.tr;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;

import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ScaleStateListAnimator;

import java.util.ArrayList;

/** The bottom sheets of the auto-buy screen: one per rule, plus the summary of a purchase. */
class AutoBuySheet extends BottomSheet {

    private final LinearLayout column;

    private AutoBuySheet(Context context) {
        super(context, false);
        fixNavigationBar();
        final FrameLayout root = new FrameLayout(context);
        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(0, dp(22), 0, dp(14));
        final NestedScrollView scroll = new NestedScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(column);
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        final View handle = new View(context);
        handle.setBackground(AutoBuyUi.round(AutoBuyUi.shade(AutoBuyUi.sheet(), .16f), 2.5f));
        root.addView(handle, LayoutHelper.createFrame(38, 5, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 9, 0, 0));
        setCustomView(root);
    }

    private void header(String title) {
        column.addView(AutoBuyUi.title(getContext(), 22, title), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 20, 8, 20, 0));
    }

    private TextView note(CharSequence text, int top) {
        final TextView view = AutoBuyUi.text(getContext(), 14, AutoBuyUi.gray(), false);
        view.setGravity(Gravity.CENTER);
        view.setLineSpacing(dp(2), 1f);
        view.setText(text);
        column.addView(view, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 28, top, 28, 0));
        return view;
    }

    private void button(String title, boolean main, Runnable click) {
        final TextView view = AutoBuyUi.button(getContext(), title, main, AutoBuyUi.sheet());
        view.setOnClickListener(v -> {
            dismiss();
            click.run();
        });
        column.addView(view, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 52, 16, main ? 18 : 10, 16, 0));
    }

    private LinearLayout box() {
        final LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(AutoBuyUi.round(AutoBuyUi.shade(AutoBuyUi.sheet(), .055f), 22));
        box.setPadding(dp(10), dp(15), dp(10), dp(12));
        column.addView(box, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 16, 16, 0));
        return box;
    }

    private TextView boxTitle(LinearLayout box, String title) {
        final TextView view = AutoBuyUi.text(getContext(), 16, AutoBuyUi.ink(), true);
        view.setGravity(Gravity.CENTER);
        view.setText(title);
        box.addView(view, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 8, 0, 8, 4));
        return view;
    }

    /** A row of quick values; the chosen one is filled. */
    private Utilities.Callback<Long> chips(long[] values, String zero, Utilities.Callback<Long> click) {
        final LinearLayout row = new LinearLayout(getContext());
        final TextView[] chips = new TextView[values.length];
        for (int i = 0; i < values.length; i++) {
            final long value = values[i];
            final TextView chip = chips[i] = AutoBuyUi.text(getContext(), 16, AutoBuyUi.ink(), true);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine();
            chip.setText(value == 0 && zero != null ? zero : AutoBuyUi.number(value));
            ScaleStateListAnimator.apply(chip);
            chip.setOnClickListener(v -> click.run(value));
            row.addView(chip, LayoutHelper.createLinear(0, 42, 1f, i == 0 ? 0 : 7, 0, 0, 0));
        }
        column.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 42, 16, 14, 16, 0));
        return selected -> {
            for (int i = 0; i < chips.length; i++) {
                final boolean on = values[i] == selected;
                chips[i].setTextColor(on ? AutoBuyUi.onFill() : AutoBuyUi.ink());
                chips[i].setBackground(AutoBuyUi.round(on ? AutoBuyUi.fill() : AutoBuyUi.shade(AutoBuyUi.sheet(), .055f), 14));
            }
        };
    }

    private TextView big() {
        final TextView view = AutoBuyUi.title(getContext(), 56, "");
        view.setSingleLine();
        view.setIncludeFontPadding(false);
        return view;
    }

    // ---- an amount of Stars: a slider and quick values

    private static class Amount {
        long value;
        TextView big;
        Slider slider;
        Utilities.Callback<Long> chips;
        Runnable changed;
    }

    /** zero names the value 0; it sits at the right end when zeroIsAny, otherwise at the left. */
    private Amount amount(String unit, long value, long min, long max, long[] quick, String zero, boolean zeroIsAny) {
        final Amount amount = new Amount();
        amount.big = big();
        column.addView(amount.big, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 10, 16, 10, 0));
        note(unit, 4);
        amount.slider = new Slider(getContext());
        column.addView(amount.slider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44, 10, 12, 10, 0));

        final FrameLayout ends = new FrameLayout(getContext());
        final TextView left = AutoBuyUi.text(getContext(), 13.5f, AutoBuyUi.gray(), false), right = AutoBuyUi.text(getContext(), 13.5f, AutoBuyUi.gray(), false);
        left.setText(AutoBuyUi.number(zero != null && !zeroIsAny ? 0 : min));
        right.setText(AutoBuyUi.number(max));
        ends.addView(left, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT));
        ends.addView(right, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.RIGHT));
        column.addView(ends, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 26, 0, 26, 0));

        final double span = Math.log((double) max / min);
        final Utilities.Callback<Long> set = v -> {
            amount.value = v;
            amount.big.setText(v == 0 && zeroIsAny ? zero : AutoBuyUi.stars(v));
            amount.chips.run(v);
            if (amount.changed != null) amount.changed.run();
        };
        final Utilities.Callback<Long> move = v -> {
            amount.slider.set(v == 0 ? zeroIsAny ? 1f : 0f : (float) (Math.log((double) Math.max(min, Math.min(max, v)) / min) / span));
            set.run(v);
        };
        amount.chips = chips(quick, zero, move);
        amount.slider.changed = p -> {
            if (zero != null && !zeroIsAny && p < .015f) set.run(0L);
            else set.run(Math.max(min, Math.min(max, nice(min * Math.exp(span * p)))));
        };
        move.run(value);
        return amount;
    }

    /** 1234 becomes 1200: a slider should stop at readable numbers. */
    private static long nice(double v) {
        final long step = v < 100 ? 5 : v < 500 ? 10 : v < 1000 ? 50 : v < 5000 ? 100 : 500;
        return Math.round(v / step) * step;
    }

    static void price(Context context, AutoBuyApi.State state, Utilities.Callback<Long> done) {
        final AutoBuySheet sheet = new AutoBuySheet(context);
        sheet.header(tr("Максимальная цена", "Maximum price"));
        final Amount amount = sheet.amount(tr("за один подарок", "for one gift"), state.settings.maxPrice, 15, 10_000,
                new long[]{100, 250, 500, 2500, 0}, tr("Любая", "Any"), true);
        final ArrayList<AutoBuyApi.Gift> gifts = new ArrayList<>(state.recent.subList(0, Math.min(8, state.recent.size())));
        if (!gifts.isEmpty()) {
            final LinearLayout box = sheet.box();
            final TextView title = sheet.boxTitle(box, "");
            final ArrayList<GiftPrice> cells = new ArrayList<>();
            LinearLayout row = null;
            for (int i = 0; i < gifts.size(); i++) {
                if (i % 4 == 0) box.addView(row = new LinearLayout(context), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 86, 0, 6, 0, 0));
                final GiftPrice cell = new GiftPrice(context, gifts.get(i));
                cells.add(cell);
                row.addView(cell, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f));
            }
            for (int i = gifts.size(); i % 4 != 0; i++) row.addView(new View(context), LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f));
            amount.changed = () -> {
                int count = 0;
                for (GiftPrice cell : cells) {
                    final boolean ok = (amount.value == 0 || cell.gift.stars <= amount.value) && (!state.settings.limitedOnly || cell.gift.limited);
                    if (ok) count++;
                    cell.set(ok);
                }
                title.setText(tr("Купилось бы " + count + " из последних " + cells.size(),
                        count + " of the last " + cells.size() + " gifts would be bought"));
            };
            amount.changed.run();
        }
        sheet.button(tr("Сохранить", "Save"), true, () -> done.run(amount.value));
        sheet.show();
    }

    static void daily(Context context, AutoBuyApi.State state, Utilities.Callback<Long> done) {
        final AutoBuySheet sheet = new AutoBuySheet(context);
        sheet.header(tr("Сколько тратить в день", "Daily limit"));
        final Amount amount = sheet.amount(tr("на все новые подарки вместе", "for all new gifts together"), state.settings.dailyLimit, 50, state.dailyMax,
                new long[]{500, 1000, 2500, 5000, state.dailyMax}, null, false);
        sheet.note(tr("Больше этой суммы автопокупка за день не потратит. Счёт начинается заново в полночь по Москве",
                "Auto-buy never spends more than this in a day. The count restarts at midnight, Moscow time"), 16);
        sheet.button(tr("Сохранить", "Save"), true, () -> done.run(amount.value));
        sheet.show();
    }

    static void reserve(Context context, AutoBuyApi.State state, Utilities.Callback<Long> done) {
        final AutoBuySheet sheet = new AutoBuySheet(context);
        sheet.header(tr("Сколько звёзд не трогать", "Stars to keep"));
        final Amount amount = sheet.amount(tr("всегда останется на балансе", "always stay on your balance"), state.settings.reserve, 10, 10_000,
                new long[]{0, 100, 500, 1000, 5000}, "0", false);
        sheet.button(tr("Сохранить", "Save"), true, () -> done.run(amount.value));
        sheet.show();
    }

    // ---- how many copies

    static void count(Context context, AutoBuyApi.State state, Utilities.Callback<Integer> done) {
        final AutoBuySheet sheet = new AutoBuySheet(context);
        sheet.header(tr("Сколько штук брать", "How many copies"));
        final int max = state.countMax;
        final int[] value = {Math.max(1, Math.min(max, state.settings.maxCount))};

        final LinearLayout stepper = new LinearLayout(context);
        stepper.setGravity(Gravity.CENTER);
        final StepButton minus = new StepButton(context, false), plus = new StepButton(context, true);
        final TextView number = sheet.big();
        stepper.addView(minus, LayoutHelper.createLinear(56, 56));
        stepper.addView(number, LayoutHelper.createLinear(136, LayoutHelper.WRAP_CONTENT, 8, 0, 8, 0));
        stepper.addView(plus, LayoutHelper.createLinear(56, 56));
        sheet.column.addView(stepper, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 66, 0, 12, 0, 0));

        final Runnable[] update = new Runnable[1];
        final Utilities.Callback<Long> chips = sheet.chips(new long[]{1, 3, 5, 15, 30}, null, v -> {
            value[0] = (int) Math.min(max, v);
            update[0].run();
        });

        final LinearLayout box = sheet.box();
        sheet.boxTitle(box, tr("Чем реже подарок,\nтем меньше в одни руки", "The rarer the gift,\nthe fewer per person"));
        final int[] caps = {5, 15, 30};
        final String[] names = {tr("Редкий", "Rare"), tr("Обычный", "Regular"), tr("Массовый", "Mass")};
        final String[] infos = {tr("до 300 штук", "up to 300 copies"), tr("от 301 до 1000 штук", "301 to 1,000 copies"), tr("больше 1000 или без лимита", "over 1,000 or unlimited")};
        final TextView[] tiers = new TextView[3];
        for (int i = 0; i < 3; i++) {
            AutoBuyApi.Gift example = null;
            for (AutoBuyApi.Gift gift : state.recent) {
                final int tier = gift.limited && gift.total <= 300 ? 0 : gift.limited && gift.total <= 1000 ? 1 : 2;
                if (tier == i && example == null) example = gift;
            }
            final LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            if (example != null) {
                row.addView(AutoBuyUi.gift(context, example.document, 50), LayoutHelper.createLinear(50, 50));
            } else {
                final ImageView icon = new ImageView(context);
                icon.setImageResource(R.drawable.filled_gift_simple);
                icon.setColorFilter(AutoBuyUi.accent());
                icon.setScaleType(ImageView.ScaleType.CENTER);
                row.addView(icon, LayoutHelper.createLinear(50, 50));
            }
            final LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(LinearLayout.VERTICAL);
            final TextView name = AutoBuyUi.text(context, 16, AutoBuyUi.ink(), true), info = AutoBuyUi.text(context, 13.5f, AutoBuyUi.gray(), false);
            name.setText(names[i]);
            info.setText(infos[i]);
            texts.addView(name);
            texts.addView(info);
            row.addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 12, 0, 8, 0));
            tiers[i] = AutoBuyUi.text(context, 17, AutoBuyUi.accent(), true);
            row.addView(tiers[i], LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            box.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 58, 6, 2, 8, 0));
        }
        update[0] = () -> {
            number.setText(String.valueOf(value[0]));
            chips.run((long) value[0]);
            minus.setAvailable(value[0] > 1);
            plus.setAvailable(value[0] < max);
            for (int i = 0; i < 3; i++) tiers[i].setText(tr("до ", "up to ") + Math.min(caps[i], value[0]));
        };
        minus.setOnClickListener(v -> {
            value[0] = Math.max(1, value[0] - 1);
            update[0].run();
        });
        plus.setOnClickListener(v -> {
            value[0] = Math.min(max, value[0] + 1);
            update[0].run();
        });
        update[0].run();
        sheet.note(tr("Если желающих больше, чем подарков, сначала каждому достаётся по одному в случайном порядке",
                "When there are more buyers than gifts, everyone first gets one copy in random order"), 13);
        sheet.button(tr("Сохранить", "Save"), true, () -> done.run(value[0]));
        sheet.show();
    }

    // ---- a choice of a few options

    static void choice(Context context, String title, String[] names, String[] infos, int selected, Utilities.Callback<Integer> done) {
        final AutoBuySheet sheet = new AutoBuySheet(context);
        sheet.header(title);
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            final OptionView option = new OptionView(context, AutoBuyUi.sheet());
            option.set(names[i], null, infos[i], null, i == selected);
            option.setOnClickListener(v -> {
                sheet.dismiss();
                if (index != selected) done.run(index);
            });
            sheet.column.addView(option, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, i == 0 ? 16 : 10, 14, 0));
        }
        sheet.show();
    }

    // ---- what was bought

    static void bought(Context context, AutoBuyApi.Result result, long balance, Runnable openGifts) {
        final AutoBuySheet sheet = new AutoBuySheet(context);
        final FrameLayout top = new FrameLayout(context);
        top.setClipChildren(false);
        top.addView(new GiftBubbleView(context, result.gift.document, 150, 0).onSheet(), LayoutHelper.createFrame(GiftBubbleView.viewSize(150), GiftBubbleView.viewSize(150), Gravity.CENTER));
        if (result.count > 1) {
            final TextView badge = AutoBuyUi.text(context, 17, AutoBuyUi.onFill(), true);
            badge.setText("×" + result.count);
            badge.setPadding(dp(11), dp(4), dp(11), dp(5));
            final GradientDrawable background = AutoBuyUi.round(AutoBuyUi.fill(), 16);
            background.setStroke(dp(3), AutoBuyUi.sheet());
            badge.setBackground(background);
            top.addView(badge, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 58, 60, 0, 0));
        }
        sheet.column.addView(top, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 200));
        sheet.header(tr(result.gift.title + " теперь ваш", result.gift.title + " is yours"));
        sheet.note(tr("Вышел " + AutoBuyUi.date(result.date) + " и купился сам", "Released on " + AutoBuyUi.date(result.date) + " and bought itself"), 6).setTextSize(15.5f);

        final LinearLayout box = sheet.box();
        box.setPadding(dp(16), dp(3), dp(16), dp(3));
        final CharSequence[][] rows = {
                {tr("Куплено", "Bought"), AutoBuyUi.pieces(result.count)},
                {tr("Цена", "Price"), AutoBuyUi.stars(AutoBuyUi.number(result.stars / result.count) + "⭐" + tr(" за штуку", " each"))},
                {tr("Списано", "Paid"), AutoBuyUi.stars(result.stars)},
                {tr("Сейчас на балансе", "Balance now"), AutoBuyUi.stars(balance)}};
        for (int i = 0; i < rows.length; i++) {
            final FrameLayout row = new FrameLayout(context);
            final TextView name = AutoBuyUi.text(context, 16, AutoBuyUi.gray(), false), value = AutoBuyUi.text(context, 16, AutoBuyUi.ink(), true);
            name.setText(rows[i][0]);
            value.setText(rows[i][1]);
            row.addView(name, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL));
            row.addView(value, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.RIGHT | Gravity.CENTER_VERTICAL));
            if (i > 0) {
                final View line = new View(context);
                line.setBackgroundColor(AutoBuyUi.shade(AutoBuyUi.sheet(), .11f));
                box.addView(line, new LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, 1));
            }
            box.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 43));
        }
        sheet.button(tr("Посмотреть подарки", "View gifts"), true, openGifts);
        sheet.button(tr("Закрыть", "Close"), false, () -> {});
        sheet.show();
    }

    // ---- parts

    /** One option with a radio mark: a rule's variant or a Premium plan. */
    static class OptionView extends LinearLayout {
        private final View radio;
        private final TextView name, badge, info, price;
        private final int on;

        OptionView(Context context, int on) {
            super(context);
            this.on = on;
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(16), dp(12), dp(16), dp(12));
            setMinimumHeight(dp(64));
            radio = new View(context);
            addView(radio, LayoutHelper.createLinear(22, 22));
            final LinearLayout texts = new LinearLayout(context), line = new LinearLayout(context);
            texts.setOrientation(VERTICAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            name = AutoBuyUi.text(context, 17, AutoBuyUi.ink(), true);
            name.setSingleLine();
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            badge = AutoBuyUi.text(context, 13, AutoBuyUi.onFill(), true);
            badge.setPadding(dp(7), dp(1.5f), dp(7), dp(2));
            badge.setBackground(AutoBuyUi.round(AutoBuyUi.fill(), 8));
            line.addView(name);
            line.addView(badge, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 8, 0, 0, 0));
            info = AutoBuyUi.text(context, 14, AutoBuyUi.gray(), false);
            texts.addView(line);
            texts.addView(info, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
            addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 14, 0, 10, 0));
            price = AutoBuyUi.text(context, 18, AutoBuyUi.ink(), true);
            addView(price);
            ScaleStateListAnimator.apply(this, .02f, 1.5f);
        }

        void set(CharSequence nameText, String badgeText, CharSequence infoText, CharSequence priceText, boolean selected) {
            name.setText(nameText);
            badge.setText(badgeText);
            badge.setVisibility(badgeText == null ? GONE : VISIBLE);
            info.setText(infoText);
            info.setVisibility(infoText == null ? GONE : VISIBLE);
            price.setText(priceText);
            price.setVisibility(priceText == null ? GONE : VISIBLE);
            setSelected(selected);
            final GradientDrawable background = AutoBuyUi.round(on, 20), mark = new GradientDrawable();
            background.setStroke(selected ? dp(2.5f) : dp(1.5f), selected ? AutoBuyUi.accent() : AutoBuyUi.shade(on, .10f));
            setBackground(background);
            mark.setShape(GradientDrawable.OVAL);
            mark.setColor(0);
            mark.setStroke(selected ? dp(7) : dp(2), selected ? AutoBuyUi.accent() : AutoBuyUi.shade(on, .2f));
            radio.setBackground(mark);
        }
    }

    private static class GiftPrice extends FrameLayout {
        final AutoBuyApi.Gift gift;
        private final BackupImageView image;
        private final TextView price;
        private final View check;

        GiftPrice(Context context, AutoBuyApi.Gift gift) {
            super(context);
            this.gift = gift;
            image = AutoBuyUi.gift(context, gift.document, 60);
            addView(image, LayoutHelper.createFrame(60, 60, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            price = AutoBuyUi.text(context, 14, AutoBuyUi.ink(), true);
            price.setSingleLine();
            price.setText(AutoBuyUi.stars(gift.stars));
            addView(price, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 63, 0, 0));
            check = new CheckMark(context);
            addView(check, LayoutHelper.createFrame(24, 24, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 24, 40, 0, 0));
        }

        void set(boolean ok) {
            AutoBuyUi.setSkipped(image, !ok);
            price.setAlpha(ok ? 1f : .55f);
            check.setVisibility(ok ? VISIBLE : GONE);
            setContentDescription(gift.title + ", " + gift.stars + (ok ? tr(", купится", ", would be bought") : tr(", не купится", ", would be skipped")));
        }
    }

    private static class CheckMark extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        CheckMark(Context context) {
            super(context);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float c = getWidth() / 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(AutoBuyUi.shade(AutoBuyUi.sheet(), .055f));
            canvas.drawCircle(c, c, c, paint);
            paint.setColor(AutoBuyUi.fill());
            canvas.drawCircle(c, c, c - dpf2(2.5f), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(AutoBuyUi.onFill());
            paint.setStrokeWidth(dpf2(2.1f));
            canvas.drawLines(new float[]{c - dpf2(4), c + dpf2(.3f), c - dpf2(1.1f), c + dpf2(3.1f), c - dpf2(1.1f), c + dpf2(3.1f), c + dpf2(4.2f), c - dpf2(2.8f)}, paint);
        }
    }

    private static class StepButton extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean plus;

        StepButton(Context context, boolean plus) {
            super(context);
            this.plus = plus;
            setContentDescription(plus ? tr("Больше", "More") : tr("Меньше", "Less"));
            ScaleStateListAnimator.apply(this);
        }

        void setAvailable(boolean available) {
            setEnabled(available);
            setAlpha(available ? 1f : .4f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float c = getWidth() / 2f, l = dpf2(9);
            paint.setColor(AutoBuyUi.soft(AutoBuyUi.sheet()));
            canvas.drawCircle(c, c, c, paint);
            paint.setColor(AutoBuyUi.accent());
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(dpf2(3));
            canvas.drawLine(c - l, c, c + l, c, paint);
            if (plus) canvas.drawLine(c, c - l, c, c + l, paint);
        }
    }

    private static class Slider extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float progress;
        Utilities.Callback<Float> changed;

        Slider(Context context) {
            super(context);
        }

        void set(float progress) {
            this.progress = Math.max(0, Math.min(1, progress));
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getAction() == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
            if (event.getAction() == MotionEvent.ACTION_DOWN || event.getAction() == MotionEvent.ACTION_MOVE) {
                final float pad = dpf2(16);
                set((event.getX() - pad) / (getWidth() - pad * 2));
                changed.run(progress);
            }
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float pad = dpf2(16), y = getHeight() / 2f, x = pad + (getWidth() - pad * 2) * progress, h = dpf2(3.5f);
            paint.setColor(AutoBuyUi.shade(AutoBuyUi.sheet(), .13f));
            canvas.drawRoundRect(pad, y - h, getWidth() - pad, y + h, h, h, paint);
            paint.setColor(AutoBuyUi.fill());
            canvas.drawRoundRect(pad, y - h, x, y + h, h, h, paint);
            canvas.drawCircle(x, y, dpf2(16), paint);
            paint.setColor(AutoBuyUi.onFill());
            canvas.drawCircle(x, y, dpf2(10), paint);
        }
    }
}

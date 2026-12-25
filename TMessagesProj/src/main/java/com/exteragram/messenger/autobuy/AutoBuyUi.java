package com.exteragram.messenger.autobuy;

import static com.exteragram.messenger.autobuy.AutoBuyApi.tr;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.Stars.StarsIntroActivity;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/** Shared look of the auto-buy screens: colours of the current theme, texts, the star, buttons. */
final class AutoBuyUi {

    static boolean dark() {
        return Theme.isCurrentThemeDark();
    }

    static int accent() {
        return Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader);
    }

    /** Buttons and other filled parts, the same as the app's own buttons. */
    static int fill() {
        return Theme.getColor(Theme.key_featuredStickers_addButton);
    }

    static int onFill() {
        return Theme.getColor(Theme.key_featuredStickers_buttonText);
    }

    static int back() {
        return Theme.getColor(Theme.key_windowBackgroundGray);
    }

    /** Changes with any of the theme's colours used here. */
    static int look() {
        return Arrays.hashCode(new int[]{dark() ? 1 : 0, accent(), fill(), onFill(), back(), ink(), gray(), card(), sheet()});
    }

    static int ink() {
        return Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
    }

    static int gray() {
        return Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2);
    }

    static int card() {
        return Theme.getColor(Theme.key_windowBackgroundWhite);
    }

    static int sheet() {
        return Theme.getColor(Theme.key_dialogBackground);
    }

    static int soft(int on) {
        return ColorUtils.blendARGB(on, accent(), dark() ? .24f : .13f);
    }

    static int shade(int on, float amount) {
        return ColorUtils.blendARGB(on, ink(), amount);
    }

    static GradientDrawable round(int color, float radius) {
        final GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dpf2(radius));
        return d;
    }

    static GradientDrawable filled(float radius) {
        final int from = Theme.isCurrentThemeMonet() ? fill() : ColorUtils.blendARGB(fill(), 0xFF000000, .12f);
        final GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{from, fill()});
        d.setCornerRadius(dpf2(radius));
        return d;
    }

    static TextView text(Context context, float size, int color, boolean bold) {
        final TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        view.setTextColor(color);
        if (bold) view.setTypeface(AndroidUtilities.bold());
        return view;
    }

    static TextView title(Context context, float size, String title) {
        final TextView view = text(context, size, ink(), true);
        view.setTypeface(AndroidUtilities.getTypeface("fonts/rextrabold.ttf"));
        view.setGravity(Gravity.CENTER);
        view.setText(title);
        return view;
    }

    static TextView button(Context context, CharSequence title, boolean main, int on) {
        final TextView view = text(context, 17, main ? onFill() : accent(), true);
        view.setGravity(Gravity.CENTER);
        view.setSingleLine();
        view.setText(title);
        view.setBackground(main ? filled(26) : round(soft(on), 26));
        ScaleStateListAnimator.apply(view, .02f, 1.5f);
        return view;
    }

    static BackupImageView gift(Context context, TLRPC.Document document, int size) {
        final BackupImageView view = new BackupImageView(context);
        // loaded at the exact size it is drawn at
        StarsIntroActivity.setGiftImage(view.getImageReceiver(), document, size);
        return view;
    }

    static void setSkipped(View view, boolean skipped) {
        view.setAlpha(skipped ? .5f : 1f);
        if (skipped) {
            final ColorMatrix matrix = new ColorMatrix();
            matrix.setSaturation(0);
            final Paint paint = new Paint();
            paint.setColorFilter(new ColorMatrixColorFilter(matrix));
            view.setLayerType(View.LAYER_TYPE_HARDWARE, paint);
        } else {
            view.setLayerType(View.LAYER_TYPE_NONE, null);
        }
    }

    /** 12500 as "12 500" */
    static String number(long n) {
        final String s = String.valueOf(Math.abs(n));
        final StringBuilder b = new StringBuilder(n < 0 ? "−" : "");
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (s.length() - i) % 3 == 0) b.append('\u00A0');
            b.append(s.charAt(i));
        }
        return b.toString();
    }

    static CharSequence stars(long n) {
        return stars(number(n) + "⭐");
    }

    /** Draws every ⭐ as the app's Stars icon, centered on the digits. */
    static CharSequence stars(CharSequence text) {
        final SpannableStringBuilder b = new SpannableStringBuilder(text);
        for (int i = 0; i < b.length(); i++) {
            if (b.charAt(i) == '⭐') b.setSpan(new StarSpan(), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return b;
    }

    private static final class StarSpan extends ReplacementSpan {
        private final Drawable star = ContextCompat.getDrawable(ApplicationLoader.applicationContext, R.drawable.star_small_inner).mutate();

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            return Math.round(paint.getTextSize() * 1.13f);
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint paint) {
            final int size = Math.round(paint.getTextSize() * .98f);
            final int left = Math.round(x + paint.getTextSize() * .13f);
            final int cy = Math.round(y - paint.getTextSize() * .355f); // the middle of the digits
            star.setBounds(left, cy - size / 2, left + size, cy - size / 2 + size);
            star.draw(canvas);
        }
    }

    static String plural(long n, String one, String few, String many) {
        final long a = n % 10, b = n % 100;
        return a == 1 && b != 11 ? one : a >= 2 && a <= 4 && (b < 12 || b > 14) ? few : many;
    }

    static String date(long time) {
        final Locale locale = "ru".equals(tr("ru", "en")) ? new Locale("ru") : Locale.ENGLISH;
        return new SimpleDateFormat("d MMMM", locale).format(new Date(time * 1000));
    }

    static String pieces(int n) {
        return n + " " + tr(plural(n, "штука", "штуки", "штук"), n == 1 ? "copy" : "copies");
    }

    static String reason(String code) {
        switch (code) {
            case "price": return tr("Дороже вашей цены", "Above your price");
            case "scope": return tr("Не лимитированный", "Not a limited gift");
            case "balance": return tr("Не хватило звёзд", "Not enough Stars");
            case "daily": return tr("Лимит на день потрачен", "Daily limit reached");
            case "sold_out": return tr("Быстро разобрали", "Sold out too fast");
            case "share": return tr("Желающих было больше", "Too many buyers");
            case "premium": return tr("Закончился Premium", "Premium expired");
            case "age": return tr("Аккаунту меньше 7 дней", "Account is under 7 days old");
            case "account": return tr("Аккаунт ограничен", "Account is restricted");
            default: return tr("Не получилось купить", "Purchase failed");
        }
    }
}

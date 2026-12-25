package com.exteragram.messenger.autobuy;

import static com.exteragram.messenger.autobuy.AutoBuyApi.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.LayoutHelper;

/** Entry to gift auto-buy: the first row of the Premium screen, larger than the rest, with a NEW badge. */
public class AutoBuyCell extends FrameLayout {

    public AutoBuyCell(Context context) {
        super(context);
        setWillNotDraw(false);

        final ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.filled_gift_simple);
        icon.setColorFilter(0xFFFFFFFF);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setPadding(dp(8), dp(8), dp(8), dp(8));
        icon.setBackground(AutoBuyUi.blue(13));
        addView(icon, LayoutHelper.createFrame(44, 44, Gravity.LEFT | Gravity.CENTER_VERTICAL, 10, 0, 0, 0));

        final LinearLayout texts = new LinearLayout(context), line = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        final TextView title = AutoBuyUi.text(context, 17, AutoBuyUi.ink(), true);
        ThemeBind.textColor(title, Theme.key_windowBackgroundWhiteBlackText, null);
        title.setText(tr("Автопокупка подарков", "Gift auto-buy"));
        title.setSingleLine();
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(title, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0f));
        final TextView badge = AutoBuyUi.text(context, 11, 0xFFFFFFFF, true);
        badge.setText("NEW");
        badge.setLetterSpacing(.05f);
        badge.setGravity(Gravity.CENTER);
        badge.setIncludeFontPadding(false);
        badge.setPadding(dp(7), 0, dp(6.5f), 0);
        badge.setBackground(AutoBuyUi.round(AutoBuyUi.BLUE_1, 9));
        line.addView(badge, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 18, 7, 1, 0, 0));
        texts.addView(line);
        final TextView info = AutoBuyUi.text(context, 14, 0, false);
        ThemeBind.textColor(info, Theme.key_windowBackgroundWhiteGrayText, null);
        info.setText(tr("Новый подарок купится сам", "New gifts buy themselves the moment they are out"));
        info.setLineSpacing(dp(2), 1f);
        texts.addView(info, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));
        addView(texts, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 68, 16, 46, 17));

        final ImageView next = new ImageView(context);
        next.setImageResource(R.drawable.msg_arrowright);
        ThemeBind.colorFilter(next, Theme.key_switchTrack, null, PorterDuff.Mode.SRC_ATOP);
        next.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        addView(next, LayoutHelper.createFrame(24, 24, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 18, 0));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawRect(dp(68), getHeight() - 1, getWidth(), getHeight(), Theme.dividerPaint);
    }
}

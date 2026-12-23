package com.exteragram.messenger.advent;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

/** Entry to the advent calendar above the chat list. Always dark, as in the design. */
public class AdventBannerView extends FrameLayout {

    public AdventBannerView(Context context) {
        super(context);
        setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF16283F, 0xFF191C25, 0xFF1B191D}));
        setForeground(Theme.createSelectorDrawable(0x18FFFFFF, Theme.RIPPLE_MASK_ALL));

        final ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.advent_calendar);
        addView(icon, LayoutHelper.createFrame(42, 37, Gravity.LEFT | Gravity.CENTER_VERTICAL, 7, 0, 0, 0));

        final TextView title = new TextView(context);
        title.setText(AdventApi.tr("Адвент-календарь", "Advent calendar"));
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        title.setTypeface(AndroidUtilities.bold());
        title.setSingleLine();
        addView(title, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 59, 10, 36, 0));

        final TextView subtitle = new TextView(context);
        subtitle.setText(AdventApi.tr("от OceanGram", "from OceanGram"));
        subtitle.setTextColor(0xFFA9AFBC);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        subtitle.setSingleLine();
        addView(subtitle, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 59, 30, 36, 0));

        final ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.arrow_newchat);
        chevron.setColorFilter(0xFFB4B7C0);
        addView(chevron, LayoutHelper.createFrame(18, 18, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 11, 0));
        setContentDescription(title.getText() + ", " + subtitle.getText());
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(dp(57), MeasureSpec.EXACTLY));
    }
}

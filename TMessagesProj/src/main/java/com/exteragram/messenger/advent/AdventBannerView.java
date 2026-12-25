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

/** Entry to the advent calendar above the chat list. Follows the theme: light on light themes, dark on dark ones. */
public class AdventBannerView extends FrameLayout {

    private final GradientDrawable background = new GradientDrawable();
    private final TextView title;
    private final TextView subtitle;
    private final ImageView chevron;
    private Boolean dark;

    public AdventBannerView(Context context) {
        super(context);
        background.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
        setBackground(background);

        final ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.advent_calendar);
        addView(icon, LayoutHelper.createFrame(42, 37, Gravity.LEFT | Gravity.CENTER_VERTICAL, 7, 0, 0, 0));

        title = new TextView(context);
        title.setText(AdventApi.tr("Адвент-календарь", "Advent calendar"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        title.setTypeface(AndroidUtilities.bold());
        title.setSingleLine();
        addView(title, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 59, 10, 36, 0));

        subtitle = new TextView(context);
        subtitle.setText(AdventApi.tr("от OceanGram", "from OceanGram"));
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        subtitle.setSingleLine();
        addView(subtitle, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 59, 30, 36, 0));

        chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.arrow_newchat);
        addView(chevron, LayoutHelper.createFrame(18, 18, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 11, 0));
        setContentDescription(title.getText() + ", " + subtitle.getText());
        updateColors();
    }

    public void updateColors() {
        // called on every frame of the theme change animation
        if (dark != null && dark == Theme.isCurrentThemeDark()) return;
        dark = Theme.isCurrentThemeDark();
        background.setColors(dark ? new int[]{0xFF16283F, 0xFF191C25, 0xFF1B191D} : new int[]{0xFFD6EBFF, 0xFFE9F3FD, 0xFFF3F6FA});
        setForeground(Theme.createSelectorDrawable(dark ? 0x18FFFFFF : 0x12000000, Theme.RIPPLE_MASK_ALL));
        title.setTextColor(dark ? 0xFFFFFFFF : 0xFF17212B);
        subtitle.setTextColor(dark ? 0xFFA9AFBC : 0xFF66727F);
        chevron.setColorFilter(dark ? 0xFFB4B7C0 : 0xFF8A96A3);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(dp(57), MeasureSpec.EXACTLY));
    }
}

package com.local.evconnect.notifier;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

final class AppUi {
    static final int INK = Color.rgb(29, 35, 38);
    static final int MUTED = Color.rgb(91, 102, 108);
    static final int GREEN = Color.rgb(0, 112, 80);
    static final int BACKGROUND = Color.rgb(246, 248, 249);
    static final int LINE = Color.rgb(221, 227, 230);
    static final int MINT = Color.rgb(226, 244, 235);
    static final int AMBER = Color.rgb(137, 84, 17);
    static final int BLUE = Color.rgb(24, 103, 148);

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context context, String value, int size, int color, boolean bold) {
        TextView text = new TextView(context);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        text.setIncludeFontPadding(false);
        return text;
    }

    static GradientDrawable surface(Context context, int color, int border) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(context, 8));
        if (border != Color.TRANSPARENT) background.setStroke(dp(context, 1), border);
        return background;
    }

    static void button(Button button, boolean primary) {
        Context context = button.getContext();
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{MUTED, primary ? Color.WHITE : INK}));
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled}, surface(context, LINE, Color.TRANSPARENT));
        states.addState(new int[]{}, surface(context, primary ? GREEN : Color.WHITE, primary ? Color.TRANSPARENT : LINE));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.argb(35, 50, 100, 85)), states, null));
        button.setMinHeight(dp(context, 48));
        button.setMinimumHeight(dp(context, 48));
        button.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(context, 10);
        button.setLayoutParams(params);
    }

    static void input(EditText input) {
        Context context = input.getContext();
        input.setTextSize(16);
        input.setTextColor(INK);
        input.setHintTextColor(MUTED);
        input.setBackground(surface(context, Color.WHITE, LINE));
        input.setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12));
        input.setMinHeight(dp(context, 48));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(context, 8);
        input.setLayoutParams(params);
    }

    static ImageButton icon(Context context, int resource, String description) {
        ImageButton button = new ImageButton(context);
        button.setImageResource(resource);
        button.setImageTintList(ColorStateList.valueOf(INK));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(LINE),
                surface(context, Color.WHITE, LINE), null));
        button.setContentDescription(description);
        button.setTooltipText(description);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(context, 48), dp(context, 48));
        params.setMarginStart(dp(context, 8));
        button.setLayoutParams(params);
        return button;
    }

    static LinearLayout section(Context context, LinearLayout parent, String title, String detail) {
        LinearLayout section = new LinearLayout(context);
        section.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(context, 24);
        section.setLayoutParams(params);
        TextView heading = text(context, title, 18, INK, true);
        section.addView(heading);
        if (!detail.isEmpty()) {
            TextView subtitle = text(context, detail, 13, MUTED, false);
            subtitle.setPadding(0, dp(context, 6), 0, dp(context, 6));
            section.addView(subtitle);
        }
        parent.addView(section);
        return section;
    }

    static TextView badge(Context context, String value, boolean available) {
        TextView badge = text(context, value, 12, available ? GREEN : MUTED, true);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(dp(context, 8), dp(context, 5), dp(context, 8), dp(context, 5));
        badge.setBackground(surface(context, available ? MINT : BACKGROUND, Color.TRANSPARENT));
        return badge;
    }

    private AppUi() { }
}
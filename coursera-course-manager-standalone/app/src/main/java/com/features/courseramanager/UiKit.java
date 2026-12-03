package com.features.courseramanager;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class UiKit {
    public static final int BG = Color.rgb(245,245,247);
    public static final int CARD = Color.WHITE;
    public static final int TEXT = Color.rgb(29,29,31);
    public static final int SECONDARY = Color.rgb(110,110,115);
    public static final int ACCENT = Color.rgb(0,122,255);
    public static final int BORDER = Color.rgb(224,224,229);
    public static final int SOFT = Color.rgb(232,232,237);

    private UiKit() {}

    public static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable rounded(Context c, int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radius));
        return g;
    }

    public static GradientDrawable roundedStroke(Context c, int color, int radius, int strokeColor) {
        GradientDrawable g = rounded(c, color, radius);
        g.setStroke(dp(c, 1), strokeColor);
        return g;
    }

    public static TextView title(Context c, String text, float size) {
        TextView v = new TextView(c);
        v.setText(text);
        v.setTextColor(TEXT);
        v.setTextSize(size);
        v.setTypeface(Typeface.create("sans", Typeface.BOLD));
        return v;
    }

    public static TextView body(Context c, String text, float size) {
        TextView v = new TextView(c);
        v.setText(text);
        v.setTextColor(SECONDARY);
        v.setTextSize(size);
        v.setLineSpacing(0, 1.08f);
        return v;
    }

    public static Button primaryButton(Context c, String text) {
        Button b = new Button(c);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(16);
        b.setTypeface(Typeface.create("sans", Typeface.BOLD));
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setBackground(rounded(c, ACCENT, 16));
        b.setMinHeight(dp(c, 54));
        return b;
    }

    public static Button secondaryButton(Context c, String text) {
        Button b = new Button(c);
        b.setText(text);
        b.setTextColor(TEXT);
        b.setTextSize(15);
        b.setTypeface(Typeface.create("sans", Typeface.BOLD));
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setBackground(roundedStroke(c, CARD, 14, BORDER));
        b.setMinHeight(dp(c, 50));
        return b;
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(c, 18), dp(c, 18), dp(c, 18), dp(c, 18));
        l.setBackground(rounded(c, CARD, 22));
        l.setElevation(dp(c, 1));
        return l;
    }

    public static LinearLayout.LayoutParams full(Context c) {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
    }
}

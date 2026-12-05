package com.features.courseramanager;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.GradientDrawable.Orientation;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class UiKit {
    public static int BG = Color.rgb(248,250,255);
    public static int CARD = Color.WHITE;
    public static int TEXT = Color.rgb(10,28,70);
    public static int SECONDARY = Color.rgb(90,103,128);
    public static int ACCENT = Color.rgb(22,112,255);
    public static int BORDER = Color.rgb(221,229,244);
    public static int SOFT = Color.rgb(232,236,245);
    public static int ACCENT_2 = Color.rgb(86,94,255);
    public static int SUCCESS = Color.rgb(34,197,94);

    private UiKit() {}

    public static void applyTheme(Context c) {
        boolean dark = c.getSharedPreferences("course_manager_ui",Context.MODE_PRIVATE)
                .getBoolean("dark_mode",false);

        if (dark) {
            BG = Color.rgb(9,14,26);
            CARD = Color.rgb(20,28,46);
            TEXT = Color.rgb(246,248,255);
            SECONDARY = Color.rgb(165,176,198);
            ACCENT = Color.rgb(72,140,255);
            BORDER = Color.rgb(48,59,82);
            SOFT = Color.rgb(34,43,64);
            ACCENT_2 = Color.rgb(120,111,255);
            SUCCESS = Color.rgb(74,222,128);
        } else {
            BG = Color.rgb(248,250,255);
            CARD = Color.WHITE;
            TEXT = Color.rgb(10,28,70);
            SECONDARY = Color.rgb(90,103,128);
            ACCENT = Color.rgb(22,112,255);
            BORDER = Color.rgb(221,229,244);
            SOFT = Color.rgb(232,236,245);
            ACCENT_2 = Color.rgb(86,94,255);
            SUCCESS = Color.rgb(34,197,94);
        }
    }

    public static boolean isDark(Context c) {
        return c.getSharedPreferences("course_manager_ui",Context.MODE_PRIVATE)
                .getBoolean("dark_mode",false);
    }

    public static int dp(Context c,int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable rounded(Context c,int color,int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c,radius));
        return g;
    }

    public static GradientDrawable roundedStroke(Context c,int color,int radius,int strokeColor) {
        GradientDrawable g = rounded(c,color,radius);
        g.setStroke(dp(c,1),strokeColor);
        return g;
    }

    public static GradientDrawable gradient(Context c,int start,int end,int radius) {
        GradientDrawable g = new GradientDrawable(Orientation.TL_BR,new int[]{start,end});
        g.setCornerRadius(dp(c,radius));
        return g;
    }

    public static TextView pill(Context c,String text,int textColor,int bgColor) {
        TextView v = new TextView(c);
        v.setText(text);
        v.setTextColor(textColor);
        v.setTextSize(11);
        v.setTypeface(Typeface.create("sans",Typeface.BOLD));
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(c,10),dp(c,6),dp(c,10),dp(c,6));
        v.setBackground(rounded(c,bgColor,999));
        return v;
    }

    public static TextView title(Context c,String text,float size) {
        TextView v = new TextView(c);
        v.setText(text);
        v.setTextColor(TEXT);
        v.setTextSize(size);
        v.setTypeface(Typeface.create("sans",Typeface.BOLD));
        return v;
    }

    public static TextView body(Context c,String text,float size) {
        TextView v = new TextView(c);
        v.setText(text);
        v.setTextColor(SECONDARY);
        v.setTextSize(size);
        v.setLineSpacing(0,1.08f);
        return v;
    }

    public static Button primaryButton(Context c,String text) {
        Button b = new Button(c);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(16);
        b.setTypeface(Typeface.create("sans",Typeface.BOLD));
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setBackground(rounded(c,ACCENT,16));
        b.setMinHeight(dp(c,54));
        return b;
    }

    public static Button secondaryButton(Context c,String text) {
        Button b = new Button(c);
        b.setText(text);
        b.setTextColor(TEXT);
        b.setTextSize(15);
        b.setTypeface(Typeface.create("sans",Typeface.BOLD));
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setBackground(roundedStroke(c,CARD,14,BORDER));
        b.setMinHeight(dp(c,50));
        return b;
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(c,18),dp(c,18),dp(c,18),dp(c,18));
        l.setBackground(rounded(c,CARD,22));
        l.setElevation(dp(c,3));
        return l;
    }

    public static LinearLayout.LayoutParams full(Context c) {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
    }
}

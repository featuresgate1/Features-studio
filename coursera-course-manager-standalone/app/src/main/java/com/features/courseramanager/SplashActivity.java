package com.features.courseramanager;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

public class SplashActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);\n        UiKit.applyTheme(this);

        getWindow().setStatusBarColor(UiKit.BG);
        getWindow().setNavigationBarColor(UiKit.BG);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(UiKit.dp(this,32),UiKit.dp(this,32),UiKit.dp(this,32),UiKit.dp(this,32));
        root.setBackgroundColor(UiKit.BG);

        ImageView icon = new ImageView(this);
        icon.setImageResource(com.features.courseramanager.R.drawable.ic_app);
        root.addView(icon,new LinearLayout.LayoutParams(UiKit.dp(this,132),UiKit.dp(this,132)));

        TextView title = UiKit.title(this,"Course Manager",30);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tp = UiKit.full(this);
        tp.setMargins(0,UiKit.dp(this,18),0,0);
        root.addView(title,tp);

        TextView tagline = UiKit.body(this,"Download • Learn • Manage • Track",14);
        tagline.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tagp = UiKit.full(this);
        tagp.setMargins(0,UiKit.dp(this,6),0,0);
        root.addView(tagline,tagp);

        TextView credit = UiKit.body(this,"Created by Eng.Ahmed Turkey",12);
        credit.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams cp = UiKit.full(this);
        cp.setMargins(0,UiKit.dp(this,26),0,0);
        root.addView(credit,cp);

        setContentView(root);

        root.setAlpha(0f);
        root.animate()
                .alpha(1f)
                .setDuration(350)
                .withEndAction(() -> root.postDelayed(() -> {
                    startActivity(new Intent(this,MainActivity.class));
                    overridePendingTransition(android.R.anim.fade_in,android.R.anim.fade_out);
                    finish();
                },500))
                .start();
    }
}

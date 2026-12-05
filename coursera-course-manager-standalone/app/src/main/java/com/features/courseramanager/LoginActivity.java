package com.features.courseramanager;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.LinkedHashMap;
import java.util.Map;

public class LoginActivity extends Activity {
    public static final String PREFS = "course_manager";
    public static final String COOKIE_KEY = "cookies_netscape";

    private WebView webView;
    private TextView stateText;
    private EditText manualCookies;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);\n        UiKit.applyTheme(this);
        getWindow().setStatusBarColor(UiKit.BG);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiKit.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(UiKit.dp(this, 20), UiKit.dp(this, 18), UiKit.dp(this, 20), UiKit.dp(this, 28));
        scroll.addView(root);

        TextView back = UiKit.body(this, "‹  رجوع", 17);
        back.setTextColor(UiKit.ACCENT);
        back.setPadding(0, UiKit.dp(this, 4), 0, UiKit.dp(this, 8));
        back.setOnClickListener(v -> finish());
        root.addView(back);

        root.addView(UiKit.title(this, "Coursera account", 30));

        TextView intro = UiKit.body(
                this,
                "سجّل الدخول مرة واحدة. الجلسة تُحفظ داخل التطبيق وتُستخدم فقط للوصول للمحتوى المتاح لحسابك.",
                15
        );
        LinearLayout.LayoutParams introLp = UiKit.full(this);
        introLp.setMargins(0, UiKit.dp(this, 6), 0, UiKit.dp(this, 18));
        root.addView(intro, introLp);

        LinearLayout stateCard = UiKit.card(this);
        stateText = UiKit.title(this, "غير متصل", 16);
        TextView stateHint = UiKit.body(this, "افتح Coursera وسجّل الدخول، ثم احفظ الجلسة.", 13);
        stateCard.addView(stateText);
        LinearLayout.LayoutParams hintLp = UiKit.full(this);
        hintLp.setMargins(0, UiKit.dp(this, 4), 0, 0);
        stateCard.addView(stateHint, hintLp);
        root.addView(stateCard);

        LinearLayout webCard = UiKit.card(this);
        LinearLayout.LayoutParams webCardLp = UiKit.full(this);
        webCardLp.setMargins(0, UiKit.dp(this, 14), 0, 0);
        root.addView(webCard, webCardLp);

        TextView webTitle = UiKit.title(this, "Sign in with Coursera", 18);
        webCard.addView(webTitle);

        webView = new WebView(this);
        webView.setBackgroundColor(Color.WHITE);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setUserAgentString(
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36"
        );

        CookieManager manager = CookieManager.getInstance();
        manager.setAcceptCookie(true);
        manager.setAcceptThirdPartyCookies(webView, true);

        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (collectCookieHeader().contains("CAUTH=")) {
                    stateText.setText("تم اكتشاف تسجيل الدخول");
                    stateText.setTextColor(Color.rgb(52, 199, 89));
                }
            }
        });

        LinearLayout.LayoutParams webLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiKit.dp(this, 390)
        );
        webLp.setMargins(0, UiKit.dp(this, 12), 0, UiKit.dp(this, 12));
        webCard.addView(webView, webLp);

        Button saveWeb = UiKit.primaryButton(this, "حفظ جلسة Coursera");
        saveWeb.setOnClickListener(v -> saveWebCookies());
        webCard.addView(saveWeb);

        LinearLayout manualCard = UiKit.card(this);
        LinearLayout.LayoutParams manualCardLp = UiKit.full(this);
        manualCardLp.setMargins(0, UiKit.dp(this, 14), 0, 0);
        root.addView(manualCard, manualCardLp);

        manualCard.addView(UiKit.title(this, "Cookies manual import", 18));
        TextView manualHint = UiKit.body(
                this,
                "لو تسجيل الدخول داخل التطبيق لم يُظهر CAUTH، الصق Netscape cookies أو cookie header هنا.",
                13
        );
        LinearLayout.LayoutParams mhLp = UiKit.full(this);
        mhLp.setMargins(0, UiKit.dp(this, 5), 0, UiKit.dp(this, 10));
        manualCard.addView(manualHint, mhLp);

        manualCookies = new EditText(this);
        manualCookies.setHint("# Netscape HTTP Cookie File\n...");
        manualCookies.setTextSize(13);
        manualCookies.setGravity(Gravity.TOP | Gravity.START);
        manualCookies.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 12));
        manualCookies.setBackground(UiKit.roundedStroke(this, UiKit.BG, 14, UiKit.BORDER));
        manualCookies.setMinLines(5);
        manualCookies.setMaxLines(8);
        manualCard.addView(manualCookies, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiKit.dp(this, 150)
        ));

        Button saveManual = UiKit.secondaryButton(this, "حفظ Cookies الملصوقة");
        LinearLayout.LayoutParams smLp = UiKit.full(this);
        smLp.setMargins(0, UiKit.dp(this, 10), 0, 0);
        manualCard.addView(saveManual, smLp);
        saveManual.setOnClickListener(v -> saveManualCookies());

        setContentView(scroll);
        webView.loadUrl("https://www.coursera.org/?authMode=login");
        updateSavedState();
    }

    private void updateSavedState() {
        String saved = getSharedPreferences(PREFS, MODE_PRIVATE).getString(COOKIE_KEY, "");
        if (saved != null && saved.contains("\tCAUTH\t")) {
            stateText.setText("حساب Coursera مربوط");
            stateText.setTextColor(Color.rgb(52, 199, 89));
        }
    }

    private String collectCookieHeader() {
        CookieManager cm = CookieManager.getInstance();
        String a = cm.getCookie("https://www.coursera.org");
        String b = cm.getCookie("https://coursera.org");
        return (a == null ? "" : a) + "; " + (b == null ? "" : b);
    }

    private String headerToNetscape(String header) {
        LinkedHashMap<String, String> cookies = new LinkedHashMap<>();
        for (String part : header.split(";\\s*")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String name = part.substring(0, eq).trim();
            String value = part.substring(eq + 1).trim();
            if (!name.isEmpty()) cookies.put(name, value);
        }

        long expiry = System.currentTimeMillis() / 1000L + 60L * 60L * 24L * 30L;
        StringBuilder out = new StringBuilder();
        out.append("# Netscape HTTP Cookie File\n");
        for (Map.Entry<String, String> entry : cookies.entrySet()) {
            out.append(".coursera.org\tTRUE\t/\tTRUE\t")
                    .append(expiry).append("\t")
                    .append(entry.getKey()).append("\t")
                    .append(entry.getValue()).append("\n");
        }
        return out.toString();
    }

    private void persist(String cookies) {
        if (!cookies.contains("\tCAUTH\t")) {
            Toast.makeText(this, "CAUTH غير موجود في الجلسة.", Toast.LENGTH_LONG).show();
            return;
        }

        getSharedPreferences(PREFS, MODE_PRIVATE)
                .edit()
                .putString(COOKIE_KEY, cookies)
                .apply();

        stateText.setText("حساب Coursera مربوط");
        stateText.setTextColor(Color.rgb(52, 199, 89));
        Toast.makeText(this, "تم حفظ الجلسة.", Toast.LENGTH_SHORT).show();
    }

    private void saveWebCookies() {
        String header = collectCookieHeader();
        if (!header.contains("CAUTH=")) {
            Toast.makeText(
                    this,
                    "لم أجد CAUTH. جرّب Manual import من Cookie-Editor.",
                    Toast.LENGTH_LONG
            ).show();
            return;
        }
        persist(headerToNetscape(header));
        CookieManager.getInstance().flush();
    }

    private void saveManualCookies() {
        String value = manualCookies.getText().toString().trim();
        if (value.isEmpty()) return;

        if (value.contains("\tCAUTH\t")) {
            persist(value.endsWith("\n") ? value : value + "\n");
        } else if (value.contains("CAUTH=")) {
            persist(headerToNetscape(value));
        } else {
            Toast.makeText(this, "لم أجد CAUTH داخل النص.", Toast.LENGTH_LONG).show();
        }
    }
}

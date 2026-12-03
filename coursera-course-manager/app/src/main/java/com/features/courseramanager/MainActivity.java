package com.features.courseramanager;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Base64;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

public class MainActivity extends Activity {
    private static final String TERMUX_PERMISSION = "com.termux.permission.RUN_COMMAND";
    private static final String PREFS = "course_manager";
    private static final String COOKIE_KEY = "cookies_netscape";

    private EditText courseInput;
    private Spinner moduleSpinner;
    private Spinner destinationSpinner;
    private CheckBox arabicBox;
    private CheckBox mergeBox;
    private CheckBox pdfBox;
    private CheckBox keepLocalBox;
    private TextView status;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        requestTermuxPermission();
        refreshStatus();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String value, int size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(Color.rgb(28, 28, 28));
        if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD);
        return t;
    }

    private Button button(String value) {
        Button b = new Button(this);
        b.setText(value);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setMinHeight(dp(52));
        return b;
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(20), dp(24), dp(20), dp(32));
        scroll.addView(root);

        root.addView(text("Coursera Course Manager", 27, true));

        TextView intro = text(
                "نزّل الكورس وملفاته والترجمة، واحفظه على الهاتف أو Google Drive.",
                14, false);
        intro.setTextColor(Color.DKGRAY);
        LinearLayout.LayoutParams introLp = new LinearLayout.LayoutParams(-1, -2);
        introLp.setMargins(0, dp(4), 0, dp(18));
        root.addView(intro, introLp);

        root.addView(text("رابط كورس Coursera", 16, true));
        courseInput = new EditText(this);
        courseInput.setHint("https://www.coursera.org/learn/...");
        courseInput.setMinHeight(dp(60));
        root.addView(courseInput, new LinearLayout.LayoutParams(-1, -2));

        root.addView(text("النطاق", 16, true));
        moduleSpinner = new Spinner(this);
        String[] scopes = {
                "الكورس كامل",
                "الموديول الأول فقط",
                "أول موديولين",
                "أول 3 موديولات",
                "أول 4 موديولات",
                "أول 5 موديولات"
        };
        moduleSpinner.setAdapter(new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_dropdown_item, scopes));
        root.addView(moduleSpinner, new LinearLayout.LayoutParams(-1, dp(56)));

        root.addView(text("مكان الحفظ", 16, true));
        destinationSpinner = new Spinner(this);
        String[] destinations = {
                "على الهاتف — Download/Coursera",
                "Google Drive — Coursera"
        };
        destinationSpinner.setAdapter(new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_dropdown_item, destinations));
        root.addView(destinationSpinner, new LinearLayout.LayoutParams(-1, dp(56)));

        arabicBox = new CheckBox(this);
        arabicBox.setText("تنزيل الترجمة العربية الرسمية إن كانت متاحة");
        arabicBox.setChecked(true);
        root.addView(arabicBox);

        mergeBox = new CheckBox(this);
        mergeBox.setText("إنشاء نسخة MP4 بترجمة عربية داخلية قابلة للإغلاق");
        mergeBox.setChecked(false);
        root.addView(mergeBox);

        pdfBox = new CheckBox(this);
        pdfBox.setText("البحث عن ملفات PDF داخل الـ Readings وتنزيلها");
        pdfBox.setChecked(true);
        root.addView(pdfBox);

        keepLocalBox = new CheckBox(this);
        keepLocalBox.setText("عند استخدام Google Drive: احتفظ بنسخة على الهاتف");
        keepLocalBox.setChecked(false);
        root.addView(keepLocalBox);

        Button login = button("تسجيل الدخول / تحديث Cookies");
        login.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, LoginActivity.class)));
        root.addView(login);

        Button setupTermux = button("إعداد Termux لأول مرة");
        setupTermux.setOnClickListener(v -> setupTermux());
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(-1, -2);
        btnLp.setMargins(0, dp(8), 0, 0);
        root.addView(setupTermux, btnLp);

        Button setupDrive = button("ربط Google Drive لأول مرة");
        setupDrive.setOnClickListener(v -> setupDrive());
        LinearLayout.LayoutParams driveLp = new LinearLayout.LayoutParams(-1, -2);
        driveLp.setMargins(0, dp(8), 0, 0);
        root.addView(setupDrive, driveLp);

        Button download = button("بدء تحميل الكورس");
        download.setOnClickListener(v -> startDownload());
        LinearLayout.LayoutParams downloadLp = new LinearLayout.LayoutParams(-1, -2);
        downloadLp.setMargins(0, dp(16), 0, 0);
        root.addView(download, downloadLp);

        status = text("الحالة: جاهز", 14, false);
        status.setTextColor(Color.DKGRAY);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(-1, -2);
        statusLp.setMargins(0, dp(16), 0, 0);
        root.addView(status, statusLp);

        TextView note = text(
                "Google Drive يستخدم rclone داخل Termux. أول مرة فقط اربط Remote باسم gdrive. " +
                "التطبيق لا يتجاوز صلاحيات Coursera؛ ينزّل فقط المحتوى المتاح لحسابك.",
                12, false);
        note.setTextColor(Color.GRAY);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(-1, -2);
        noteLp.setMargins(0, dp(10), 0, 0);
        root.addView(note, noteLp);

        setContentView(scroll);
    }

    private void requestTermuxPermission() {
        if (Build.VERSION.SDK_INT >= 23 &&
                checkSelfPermission(TERMUX_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{TERMUX_PERMISSION}, 100);
        }
    }

    private void refreshStatus() {
        String cookies = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(COOKIE_KEY, "");
        if (status != null && cookies != null && cookies.contains("\tCAUTH\t")) {
            status.setText("الحالة: حساب Coursera مربوط وجاهز");
            status.setTextColor(Color.rgb(0, 120, 60));
        }
    }

    private void copyAndOpenTermux(String command, String toast) {
        ClipboardManager clipboard =
                (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("command", command));
        Toast.makeText(this, toast, Toast.LENGTH_LONG).show();

        Intent launch = getPackageManager().getLaunchIntentForPackage("com.termux");
        if (launch != null) {
            startActivity(launch);
        } else {
            Toast.makeText(this, "Termux غير مثبت.", Toast.LENGTH_LONG).show();
        }
    }

    private void setupTermux() {
        String command =
                "mkdir -p ~/.termux && " +
                "printf 'allow-external-apps=true\\n' > ~/.termux/termux.properties && " +
                "termux-reload-settings && termux-setup-storage && " +
                "pkg update -y && " +
                "pkg install -y python python-lxml ffmpeg nano fontconfig-utils rclone && " +
                "pip install -U beautifulsoup4 Jinja2 requests tqdm arabic-reshaper && " +
                "pip install --no-deps -U dl_coursera && " +
                "pip install -U coursera-transcripts";
        copyAndOpenTermux(
                command,
                "تم نسخ أمر الإعداد. الصقه داخل Termux مرة واحدة فقط.");
    }

    private void setupDrive() {
        String command = "rclone config";
        copyAndOpenTermux(
                command,
                "الصق الأمر، اختر n لإنشاء Remote جديد، وسمّه gdrive ثم اختر Google Drive وسجّل الدخول.");
    }

    private String readAsset(String name) throws Exception {
        InputStream in = getAssets().open(name);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        in.close();
        return new String(out.toByteArray(), "UTF-8");
    }

    private int selectedModules() {
        int position = moduleSpinner.getSelectedItemPosition();
        return position == 0 ? 0 : position;
    }

    private void startDownload() {
        String course = courseInput.getText().toString().trim();
        if (course.isEmpty()) {
            Toast.makeText(this, "ضع رابط الكورس أولاً.", Toast.LENGTH_SHORT).show();
            return;
        }

        if (Build.VERSION.SDK_INT >= 23 &&
                checkSelfPermission(TERMUX_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            requestTermuxPermission();
            Toast.makeText(
                    this,
                    "اسمح للتطبيق بصلاحية تشغيل أوامر Termux ثم اضغط بدء التحميل مرة أخرى.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String cookies = prefs.getString(COOKIE_KEY, "");
        if (cookies == null || !cookies.contains("\tCAUTH\t")) {
            Toast.makeText(
                    this,
                    "سجّل الدخول أو الصق Cookies جديدة أولاً.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        try {
            String backend = readAsset("backend.py");
            String cookiesB64 = Base64.encodeToString(
                    cookies.getBytes("UTF-8"), Base64.NO_WRAP);

            boolean drive = destinationSpinner.getSelectedItemPosition() == 1;

            String[] args = {
                    "-c", backend,
                    "--course", course,
                    "--modules", String.valueOf(selectedModules()),
                    "--arabic", arabicBox.isChecked() ? "1" : "0",
                    "--merge", mergeBox.isChecked() ? "1" : "0",
                    "--pdf", pdfBox.isChecked() ? "1" : "0",
                    "--destination", drive ? "drive" : "local",
                    "--keep-local", keepLocalBox.isChecked() ? "1" : "0",
                    "--cookies-b64", cookiesB64
            };

            Intent intent = new Intent();
            intent.setClassName("com.termux", "com.termux.app.RunCommandService");
            intent.setAction("com.termux.RUN_COMMAND");
            intent.putExtra(
                    "com.termux.RUN_COMMAND_PATH",
                    "/data/data/com.termux/files/usr/bin/python");
            intent.putExtra("com.termux.RUN_COMMAND_ARGUMENTS", args);
            intent.putExtra(
                    "com.termux.RUN_COMMAND_WORKDIR",
                    "/data/data/com.termux/files/home");
            intent.putExtra("com.termux.RUN_COMMAND_BACKGROUND", true);
            intent.putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0");

            startService(intent);
            status.setText(drive
                    ? "الحالة: بدأ التحميل، وبعده سيتم الرفع إلى Google Drive"
                    : "الحالة: بدأ التحميل على الهاتف");
            status.setTextColor(Color.rgb(0, 100, 170));
            Toast.makeText(
                    this,
                    "بدأت المهمة. سجل التنفيذ في Download/CourseraManager.log",
                    Toast.LENGTH_LONG).show();

        } catch (SecurityException e) {
            status.setText("الحالة: صلاحية Termux غير مفعلة");
            Intent settings = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            settings.setData(Uri.parse("package:" + getPackageName()));
            startActivity(settings);
        } catch (Exception e) {
            status.setText("الحالة: خطأ — " + e.getMessage());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }
}

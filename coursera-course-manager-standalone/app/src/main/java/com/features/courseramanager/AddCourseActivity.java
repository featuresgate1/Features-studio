package com.features.courseramanager;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class AddCourseActivity extends Activity {
    private static final int PICK_LOCAL = 801;
    private static final int PICK_DRIVE = 802;

    private SharedPreferences prefs;
    private EditText urlInput;
    private Button localButton;
    private Button driveButton;
    private Button bothButton;
    private Button chooseFolder;
    private TextView destinationState;
    private Button scanButton;
    private ProgressBar scanProgress;
    private LinearLayout previewCard;
    private TextView courseTitle;
    private TextView courseMeta;
    private LinearLayout modulesWrap;
    private Spinner subtitleSpinner;
    private Switch fallbackSwitch;
    private Switch pdfSwitch;
    private Button addButton;

    private int destinationMode = 0;
    private JSONObject scanData;
    private final List<CheckBox> moduleChecks = new ArrayList<>();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);\n        UiKit.applyTheme(this);
        prefs = getSharedPreferences(LoginActivity.PREFS, MODE_PRIVATE);

        getWindow().setStatusBarColor(UiKit.BG);
        getWindow().setNavigationBarColor(UiKit.BG);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        destinationMode = prefs.getInt("destination_mode", 0);
        buildUi();
        refreshDestination();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiKit.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(UiKit.dp(this,20), UiKit.dp(this,18), UiKit.dp(this,20), UiKit.dp(this,30));
        scroll.addView(root);

        TextView back = UiKit.body(this, "‹  Library", 17);
        back.setTextColor(UiKit.ACCENT);
        back.setOnClickListener(v -> finish());
        root.addView(back);

        LinearLayout.LayoutParams titleLp = UiKit.full(this);
        titleLp.setMargins(0, UiKit.dp(this,10), 0, 0);
        TextView title = UiKit.title(this, "Add course", 31);
        root.addView(title, titleLp);

        TextView intro = UiKit.body(this, "Paste a Coursera course link. We’ll scan modules, estimate size and let you choose exactly what to save.", 14);
        LinearLayout.LayoutParams introLp = UiKit.full(this);
        introLp.setMargins(0, UiKit.dp(this,6), 0, UiKit.dp(this,16));
        root.addView(intro, introLp);

        LinearLayout linkCard = UiKit.card(this);
        root.addView(linkCard);

        linkCard.addView(UiKit.title(this, "Course link", 17));
        urlInput = new EditText(this);
        urlInput.setHint("https://www.coursera.org/learn/...");
        urlInput.setTextSize(15);
        urlInput.setMinLines(2);
        urlInput.setMaxLines(3);
        urlInput.setGravity(Gravity.TOP | Gravity.START);
        urlInput.setPadding(UiKit.dp(this,14),UiKit.dp(this,12),UiKit.dp(this,14),UiKit.dp(this,12));
        urlInput.setBackground(UiKit.roundedStroke(this, UiKit.BG, 14, UiKit.BORDER));
        LinearLayout.LayoutParams urlLp = UiKit.full(this);
        urlLp.setMargins(0,UiKit.dp(this,10),0,UiKit.dp(this,10));
        linkCard.addView(urlInput,urlLp);

        scanButton = UiKit.primaryButton(this, "Scan course");
        scanButton.setOnClickListener(v -> scanCourse());
        linkCard.addView(scanButton);

        scanProgress = new ProgressBar(this);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(UiKit.dp(this,28),UiKit.dp(this,28));
        spLp.gravity = Gravity.CENTER_HORIZONTAL;
        spLp.setMargins(0,UiKit.dp(this,12),0,0);
        linkCard.addView(scanProgress,spLp);
        scanProgress.setVisibility(View.GONE);

        LinearLayout destCard = UiKit.card(this);
        LinearLayout.LayoutParams dcLp = UiKit.full(this);
        dcLp.setMargins(0,UiKit.dp(this,14),0,0);
        root.addView(destCard,dcLp);

        destCard.addView(UiKit.title(this, "Save destination", 17));

        LinearLayout segment = new LinearLayout(this);
        segment.setOrientation(LinearLayout.HORIZONTAL);
        segment.setPadding(UiKit.dp(this,4),UiKit.dp(this,4),UiKit.dp(this,4),UiKit.dp(this,4));
        segment.setBackground(UiKit.rounded(this, UiKit.SOFT, 15));
        LinearLayout.LayoutParams segLp = UiKit.full(this);
        segLp.setMargins(0,UiKit.dp(this,10),0,0);
        destCard.addView(segment,segLp);

        localButton = UiKit.secondaryButton(this,"Device");
        driveButton = UiKit.secondaryButton(this,"Drive");
        bothButton = UiKit.secondaryButton(this,"Both");
        segment.addView(localButton,new LinearLayout.LayoutParams(0,UiKit.dp(this,48),1f));
        segment.addView(driveButton,new LinearLayout.LayoutParams(0,UiKit.dp(this,48),1f));
        segment.addView(bothButton,new LinearLayout.LayoutParams(0,UiKit.dp(this,48),1f));
        localButton.setOnClickListener(v -> { destinationMode=0; prefs.edit().putInt("destination_mode",0).apply(); refreshDestination(); });
        driveButton.setOnClickListener(v -> { destinationMode=1; prefs.edit().putInt("destination_mode",1).apply(); refreshDestination(); });
        bothButton.setOnClickListener(v -> { destinationMode=2; prefs.edit().putInt("destination_mode",2).apply(); refreshDestination(); });

        destinationState = UiKit.body(this,"",13);
        LinearLayout.LayoutParams dsLp = UiKit.full(this);
        dsLp.setMargins(0,UiKit.dp(this,10),0,UiKit.dp(this,8));
        destCard.addView(destinationState,dsLp);

        chooseFolder = UiKit.secondaryButton(this,"Choose folder");
        chooseFolder.setOnClickListener(v -> chooseFolder());
        destCard.addView(chooseFolder);

        previewCard = UiKit.card(this);
        LinearLayout.LayoutParams pcLp = UiKit.full(this);
        pcLp.setMargins(0,UiKit.dp(this,14),0,0);
        root.addView(previewCard,pcLp);
        previewCard.setVisibility(View.GONE);

        courseTitle = UiKit.title(this,"Course",20);
        previewCard.addView(courseTitle);
        courseMeta = UiKit.body(this,"",13);
        LinearLayout.LayoutParams cmLp = UiKit.full(this);
        cmLp.setMargins(0,UiKit.dp(this,4),0,UiKit.dp(this,12));
        previewCard.addView(courseMeta,cmLp);

        TextView modulesTitle = UiKit.title(this,"Modules",16);
        previewCard.addView(modulesTitle);
        modulesWrap = new LinearLayout(this);
        modulesWrap.setOrientation(LinearLayout.VERTICAL);
        previewCard.addView(modulesWrap);

        TextView subtitleTitle = UiKit.title(this,"Subtitles",16);
        LinearLayout.LayoutParams stLp = UiKit.full(this);
        stLp.setMargins(0,UiKit.dp(this,14),0,UiKit.dp(this,6));
        previewCard.addView(subtitleTitle,stLp);

        subtitleSpinner = new Spinner(this);
        String[] modes = {"English + Arabic","English only","Arabic only","No subtitles"};
        subtitleSpinner.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,modes));
        subtitleSpinner.setBackground(UiKit.roundedStroke(this,Color.WHITE,14,UiKit.BORDER));
        previewCard.addView(subtitleSpinner,new LinearLayout.LayoutParams(-1,UiKit.dp(this,52)));

        fallbackSwitch = new Switch(this);
        fallbackSwitch.setText("Create Arabic subtitles automatically if official Arabic is unavailable");
        fallbackSwitch.setTextColor(UiKit.TEXT);
        fallbackSwitch.setTextSize(13);
        fallbackSwitch.setChecked(true);
        previewCard.addView(fallbackSwitch);

        pdfSwitch = new Switch(this);
        pdfSwitch.setText("Find extra PDFs linked inside readings");
        pdfSwitch.setTextColor(UiKit.TEXT);
        pdfSwitch.setTextSize(13);
        pdfSwitch.setChecked(true);
        previewCard.addView(pdfSwitch);

        addButton = UiKit.primaryButton(this,"Add to downloads");
        LinearLayout.LayoutParams abLp = UiKit.full(this);
        abLp.setMargins(0,UiKit.dp(this,14),0,0);
        previewCard.addView(addButton,abLp);
        addButton.setOnClickListener(v -> addToQueue());

        setContentView(scroll);
    }

    private void scanCourse() {
        String url = urlInput.getText().toString().trim();
        if (!url.contains("coursera.org/learn/")) {
            Toast.makeText(this,"Paste a valid Coursera course link.",Toast.LENGTH_LONG).show();
            return;
        }

        String cookies = prefs.getString(LoginActivity.COOKIE_KEY,"");
        if (cookies == null || !cookies.contains("\tCAUTH\t")) {
            Toast.makeText(this,"Connect your Coursera account first.",Toast.LENGTH_LONG).show();
            startActivity(new Intent(this,LoginActivity.class));
            return;
        }

        scanButton.setEnabled(false);
        scanProgress.setVisibility(View.VISIBLE);
        previewCard.setVisibility(View.GONE);

        new Thread(() -> {
            try {
                File engine = getExternalFilesDir("engine");
                if (engine == null) throw new IllegalStateException("App storage unavailable.");

                Python py = Python.getInstance();
                PyObject backend = py.getModule("backend");
                String json = backend.callAttr(
                        "scan_course",
                        url,
                        cookies,
                        engine.getAbsolutePath()
                ).toString();

                JSONObject result = new JSONObject(json);

                runOnUiThread(() -> showScan(result));
            } catch (Exception e) {
                runOnUiThread(() -> {
                    scanButton.setEnabled(true);
                    scanProgress.setVisibility(View.GONE);
                    Toast.makeText(this,"Scan failed: " + safeMessage(e),Toast.LENGTH_LONG).show();
                });
            }
        },"CourseScanner").start();
    }

    private void showScan(JSONObject result) {
        scanData = result;
        scanButton.setEnabled(true);
        scanProgress.setVisibility(View.GONE);
        previewCard.setVisibility(View.VISIBLE);

        String title = result.optString("title","Coursera course");
        long estimated = result.optLong("estimated_bytes",0);
        JSONArray modules = result.optJSONArray("modules");

        courseTitle.setText(title);
        courseMeta.setText(
                (modules == null ? 0 : modules.length()) + " modules · " +
                AppStore.formatBytes(estimated) + " estimated"
        );

        modulesWrap.removeAllViews();
        moduleChecks.clear();

        if (modules != null) {
            for (int i=0;i<modules.length();i++) {
                JSONObject module = modules.optJSONObject(i);
                if (module == null) continue;

                CheckBox check = new CheckBox(this);
                String label = module.optString("name","Module " + (i+1)) +
                        "  ·  " + module.optInt("videos",0) + " videos" +
                        "  ·  " + AppStore.formatBytes(module.optLong("estimated_bytes",0));
                check.setText(label);
                check.setTextColor(UiKit.TEXT);
                check.setTextSize(13);
                check.setChecked(true);
                check.setTag(module.optInt("index",i));
                modulesWrap.addView(check);
                moduleChecks.add(check);
            }
        }
    }

    private void addToQueue() {
        if (scanData == null) {
            Toast.makeText(this,"Scan the course first.",Toast.LENGTH_SHORT).show();
            return;
        }

        String localUri = prefs.getString("local_uri","");
        String driveUri = prefs.getString("drive_uri","");

        String destinationUri = destinationMode == 1 ? driveUri : localUri;
        String secondaryDestinationUri = destinationMode == 2 ? driveUri : "";

        if (destinationMode == 0 && (localUri == null || localUri.isEmpty())) {
            Toast.makeText(this,"Choose a device folder first.",Toast.LENGTH_LONG).show();
            chooseFolder();
            return;
        }

        if (destinationMode == 1 && (driveUri == null || driveUri.isEmpty())) {
            Toast.makeText(this,"Choose a Google Drive folder first.",Toast.LENGTH_LONG).show();
            chooseFolder();
            return;
        }

        if (destinationMode == 2 &&
                ((localUri == null || localUri.isEmpty()) || (driveUri == null || driveUri.isEmpty()))) {
            Toast.makeText(this,"Choose both a device folder and a Google Drive folder.",Toast.LENGTH_LONG).show();
            chooseFolder();
            return;
        }

        JSONArray selected = new JSONArray();
        long selectedBytes = 0;
        JSONArray modules = scanData.optJSONArray("modules");

        for (CheckBox check : moduleChecks) {
            if (!check.isChecked()) continue;
            int index = (Integer)check.getTag();
            selected.put(index);
            if (modules != null) {
                JSONObject module = modules.optJSONObject(index);
                if (module != null) selectedBytes += module.optLong("estimated_bytes",0);
            }
        }

        if (selected.length()==0) {
            Toast.makeText(this,"Select at least one module.",Toast.LENGTH_LONG).show();
            return;
        }

        String subtitleMode;
        switch (subtitleSpinner.getSelectedItemPosition()) {
            case 1: subtitleMode="en"; break;
            case 2: subtitleMode="ar"; break;
            case 3: subtitleMode="none"; break;
            default: subtitleMode="both";
        }

        AppStore.addJob(
                this,
                scanData.optString("title","Coursera course"),
                urlInput.getText().toString().trim(),
                destinationUri,
                secondaryDestinationUri,
                selected,
                subtitleMode,
                fallbackSwitch.isChecked(),
                pdfSwitch.isChecked(),
                selectedBytes
        );

        Intent service = new Intent(this,DownloadService.class);
        service.setAction(DownloadService.ACTION_PROCESS_QUEUE);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(service); else startService(service);

        Toast.makeText(this,"Added to Downloads.",Toast.LENGTH_SHORT).show();
        finish();
    }

    private void chooseFolder() {
        int request;

        if (destinationMode == 0) {
            request = PICK_LOCAL;
        } else if (destinationMode == 1) {
            request = PICK_DRIVE;
        } else {
            String local = prefs.getString("local_uri","");
            String drive = prefs.getString("drive_uri","");

            if (local == null || local.isEmpty()) request = PICK_LOCAL;
            else if (drive == null || drive.isEmpty()) request = PICK_DRIVE;
            else request = PICK_LOCAL;
        }

        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION |
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION |
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION |
                Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        );
        startActivityForResult(intent,request);
    }

    @Override
    protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if (resultCode != RESULT_OK || data == null || data.getData()==null) return;

        Uri uri = data.getData();
        int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try { getContentResolver().takePersistableUriPermission(uri,flags); } catch (Exception ignored) {}

        prefs.edit().putString(requestCode==PICK_LOCAL ? "local_uri" : "drive_uri",uri.toString()).apply();
        refreshDestination();
    }

    private void refreshDestination() {
        boolean local = destinationMode == 0;
        boolean drive = destinationMode == 1;
        boolean both = destinationMode == 2;

        localButton.setTextColor(local ? Color.WHITE : UiKit.TEXT);
        localButton.setBackground(UiKit.rounded(this,local ? UiKit.ACCENT : Color.TRANSPARENT,12));

        driveButton.setTextColor(drive ? Color.WHITE : UiKit.TEXT);
        driveButton.setBackground(UiKit.rounded(this,drive ? UiKit.ACCENT : Color.TRANSPARENT,12));

        bothButton.setTextColor(both ? Color.WHITE : UiKit.TEXT);
        bothButton.setBackground(UiKit.rounded(this,both ? UiKit.ACCENT : Color.TRANSPARENT,12));

        String localUri = prefs.getString("local_uri","");
        String driveUri = prefs.getString("drive_uri","");

        boolean hasLocal = localUri != null && !localUri.isEmpty();
        boolean hasDrive = driveUri != null && !driveUri.isEmpty();

        if (local) {
            destinationState.setText(hasLocal ? "✓ Device folder ready" : "No device folder selected.");
        } else if (drive) {
            destinationState.setText(hasDrive ? "✓ Google Drive folder ready" : "No Google Drive folder selected.");
        } else {
            destinationState.setText(
                    (hasLocal ? "✓ Device" : "○ Device") +
                    "   ·   " +
                    (hasDrive ? "✓ Google Drive" : "○ Google Drive")
            );
        }

        chooseFolder.setText(
                (local && hasLocal) || (drive && hasDrive) || (both && hasLocal && hasDrive)
                        ? "Change folder"
                        : "Choose folder"
        );
    }

    private String safeMessage(Exception e) {
        String m = e.getMessage();
        return m == null || m.trim().isEmpty() ? e.getClass().getSimpleName() : m;
    }
}

package com.features.courseramanager;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int PICK_LOCAL = 501;
    private static final int PICK_DRIVE = 502;

    private SharedPreferences prefs;

    private EditText courseInput;
    private Spinner scopeSpinner;
    private Button localButton;
    private Button driveButton;
    private TextView folderState;
    private Button chooseFolderButton;
    private Switch fallbackSwitch;
    private Switch pdfSwitch;
    private LinearLayout progressCard;
    private TextView progressTitle;
    private TextView progressPercent;
    private TextView progressDetail;
    private ProgressBar progressBar;
    private TextView accountState;
    private Button downloadButton;
    private Button pauseButton;
    private Button stopButton;

    private int destinationMode = 0;
    private boolean receiverRegistered = false;

    private final BroadcastReceiver progressReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String status = intent.getStringExtra(DownloadService.EXTRA_STATUS);
            String detail = intent.getStringExtra(DownloadService.EXTRA_DETAIL);
            int percent = intent.getIntExtra(DownloadService.EXTRA_PERCENT, 0);
            boolean done = intent.getBooleanExtra(DownloadService.EXTRA_DONE, false);
            boolean paused = intent.getBooleanExtra(DownloadService.EXTRA_PAUSED, false);
            boolean success = intent.getBooleanExtra(DownloadService.EXTRA_SUCCESS, false);
            String summary = intent.getStringExtra(DownloadService.EXTRA_SUMMARY);

            progressCard.setVisibility(View.VISIBLE);
            progressTitle.setText(status == null ? "Working…" : status);
            progressPercent.setText(percent + "%");
            progressBar.setIndeterminate(false);
            progressBar.setProgress(percent);

            String shownDetail =
                    summary == null || summary.isEmpty()
                            ? (detail == null ? "" : detail)
                            : summary;
            progressDetail.setText(shownDetail);

            if (paused) {
                downloadButton.setEnabled(false);
                downloadButton.setAlpha(0.55f);

                pauseButton.setVisibility(View.VISIBLE);
                pauseButton.setEnabled(true);
                pauseButton.setText("Resume download");
                pauseButton.setOnClickListener(v -> resumeDownload());

                stopButton.setVisibility(View.VISIBLE);
                stopButton.setEnabled(true);
                stopButton.setText("Cancel download");

                progressTitle.setTextColor(Color.rgb(255, 149, 0));
                progressPercent.setTextColor(Color.rgb(255, 149, 0));
                return;
            }

            if (done) {
                downloadButton.setEnabled(true);
                downloadButton.setAlpha(1f);
                pauseButton.setVisibility(View.GONE);
                stopButton.setVisibility(View.GONE);

                progressTitle.setTextColor(
                        success
                                ? Color.rgb(52, 199, 89)
                                : Color.rgb(255, 59, 48)
                );
                progressPercent.setTextColor(
                        success
                                ? Color.rgb(52, 199, 89)
                                : Color.rgb(255, 59, 48)
                );
            } else {
                downloadButton.setEnabled(false);
                downloadButton.setAlpha(0.55f);

                pauseButton.setVisibility(View.VISIBLE);
                pauseButton.setEnabled(true);
                pauseButton.setText("Pause download");
                pauseButton.setOnClickListener(v -> requestPause());

                stopButton.setVisibility(View.VISIBLE);
                stopButton.setEnabled(true);
                stopButton.setText("Cancel download");

                progressTitle.setTextColor(UiKit.TEXT);
                progressPercent.setTextColor(UiKit.ACCENT);
            }
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(LoginActivity.PREFS, MODE_PRIVATE);

        getWindow().setStatusBarColor(UiKit.BG);
        getWindow().setNavigationBarColor(UiKit.BG);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        );

        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    71
            );
        }

        buildUi();
        destinationMode = prefs.getInt("destination_mode", 0);
        refreshDestination();
        refreshAccountState();
        restoreJobState();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiKit.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(
                UiKit.dp(this, 20),
                UiKit.dp(this, 18),
                UiKit.dp(this, 20),
                UiKit.dp(this, 34)
        );
        scroll.addView(root);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleWrap = new LinearLayout(this);
        titleWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleWrapLp =
                new LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                );
        header.addView(titleWrap, titleWrapLp);

        TextView eyebrow = UiKit.body(this, "OFFLINE LEARNING", 11);
        eyebrow.setLetterSpacing(0.12f);
        titleWrap.addView(eyebrow);

        TextView title = UiKit.title(this, "Course Manager", 31);
        titleWrap.addView(title);

        Button account = UiKit.secondaryButton(this, "الحساب");
        LinearLayout.LayoutParams accountLp =
                new LinearLayout.LayoutParams(
                        UiKit.dp(this, 92),
                        UiKit.dp(this, 46)
                );
        header.addView(account, accountLp);
        account.setOnClickListener(v ->
                startActivity(new Intent(this, LoginActivity.class))
        );

        root.addView(header);

        TextView subtitle = UiKit.body(
                this,
                "نزّل كورساتك من Coursera بفيديوهاتها، ملفاتها والترجمة — مباشرة من التطبيق.",
                15
        );
        LinearLayout.LayoutParams subLp = UiKit.full(this);
        subLp.setMargins(
                0,
                UiKit.dp(this, 7),
                0,
                UiKit.dp(this, 15)
        );
        root.addView(subtitle, subLp);

        accountState = UiKit.body(this, "", 13);
        LinearLayout.LayoutParams asLp = UiKit.full(this);
        asLp.setMargins(0, 0, 0, UiKit.dp(this, 16));
        root.addView(accountState, asLp);

        LinearLayout courseCard = UiKit.card(this);
        root.addView(courseCard);

        courseCard.addView(UiKit.title(this, "Course link", 18));

        TextView courseHint = UiKit.body(
                this,
                "الصق رابط أي كورس أنت مسجّل فيه.",
                13
        );
        LinearLayout.LayoutParams chLp = UiKit.full(this);
        chLp.setMargins(
                0,
                UiKit.dp(this, 4),
                0,
                UiKit.dp(this, 12)
        );
        courseCard.addView(courseHint, chLp);

        courseInput = new EditText(this);
        courseInput.setHint("coursera.org/learn/...");
        courseInput.setTextSize(15);
        courseInput.setSingleLine(false);
        courseInput.setMinLines(2);
        courseInput.setMaxLines(3);
        courseInput.setPadding(
                UiKit.dp(this, 14),
                UiKit.dp(this, 12),
                UiKit.dp(this, 14),
                UiKit.dp(this, 12)
        );
        courseInput.setBackground(
                UiKit.roundedStroke(
                        this,
                        UiKit.BG,
                        14,
                        UiKit.BORDER
                )
        );
        courseCard.addView(courseInput, UiKit.full(this));

        TextView scopeLabel = UiKit.title(this, "Download scope", 15);
        LinearLayout.LayoutParams scopeLabelLp = UiKit.full(this);
        scopeLabelLp.setMargins(
                0,
                UiKit.dp(this, 16),
                0,
                UiKit.dp(this, 7)
        );
        courseCard.addView(scopeLabel, scopeLabelLp);

        scopeSpinner = new Spinner(this);
        String[] scopes = {
                "الكورس كامل",
                "الموديول الأول فقط",
                "أول موديولين",
                "أول 3 موديولات",
                "أول 4 موديولات",
                "أول 5 موديولات"
        };

        ArrayAdapter<String> scopeAdapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                scopes
        );

        scopeSpinner.setAdapter(scopeAdapter);
        scopeSpinner.setBackground(
                UiKit.roundedStroke(
                        this,
                        Color.WHITE,
                        14,
                        UiKit.BORDER
                )
        );

        courseCard.addView(
                scopeSpinner,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        UiKit.dp(this, 54)
                )
        );

        LinearLayout destinationCard = UiKit.card(this);
        LinearLayout.LayoutParams dcLp = UiKit.full(this);
        dcLp.setMargins(0, UiKit.dp(this, 14), 0, 0);
        root.addView(destinationCard, dcLp);

        destinationCard.addView(
                UiKit.title(this, "Save to", 18)
        );

        TextView destHint = UiKit.body(
                this,
                "اختار التخزين المحلي أو Google Drive. التطبيق يتذكر الفولدر بعد أول مرة.",
                13
        );

        LinearLayout.LayoutParams dhLp = UiKit.full(this);
        dhLp.setMargins(
                0,
                UiKit.dp(this, 4),
                0,
                UiKit.dp(this, 12)
        );
        destinationCard.addView(destHint, dhLp);

        LinearLayout segment = new LinearLayout(this);
        segment.setOrientation(LinearLayout.HORIZONTAL);
        segment.setPadding(
                UiKit.dp(this, 4),
                UiKit.dp(this, 4),
                UiKit.dp(this, 4),
                UiKit.dp(this, 4)
        );
        segment.setBackground(
                UiKit.rounded(this, UiKit.SOFT, 15)
        );

        localButton = new Button(this);
        localButton.setText("على الهاتف");
        localButton.setAllCaps(false);
        localButton.setTextSize(14);
        localButton.setTypeface(Typeface.DEFAULT_BOLD);
        localButton.setOnClickListener(v -> {
            destinationMode = 0;
            prefs.edit()
                    .putInt("destination_mode", 0)
                    .apply();
            refreshDestination();
        });

        driveButton = new Button(this);
        driveButton.setText("Google Drive");
        driveButton.setAllCaps(false);
        driveButton.setTextSize(14);
        driveButton.setTypeface(Typeface.DEFAULT_BOLD);
        driveButton.setOnClickListener(v -> {
            destinationMode = 1;
            prefs.edit()
                    .putInt("destination_mode", 1)
                    .apply();
            refreshDestination();
        });

        segment.addView(
                localButton,
                new LinearLayout.LayoutParams(
                        0,
                        UiKit.dp(this, 48),
                        1f
                )
        );

        segment.addView(
                driveButton,
                new LinearLayout.LayoutParams(
                        0,
                        UiKit.dp(this, 48),
                        1f
                )
        );

        destinationCard.addView(segment);

        folderState = UiKit.body(this, "", 13);
        LinearLayout.LayoutParams fsLp = UiKit.full(this);
        fsLp.setMargins(
                0,
                UiKit.dp(this, 12),
                0,
                UiKit.dp(this, 8)
        );
        destinationCard.addView(folderState, fsLp);

        chooseFolderButton =
                UiKit.secondaryButton(this, "اختيار الفولدر");
        chooseFolderButton.setOnClickListener(v ->
                chooseDestinationFolder()
        );
        destinationCard.addView(chooseFolderButton);

        LinearLayout optionsCard = UiKit.card(this);
        LinearLayout.LayoutParams ocLp = UiKit.full(this);
        ocLp.setMargins(0, UiKit.dp(this, 14), 0, 0);
        root.addView(optionsCard, ocLp);

        optionsCard.addView(
                UiKit.title(
                        this,
                        "Included automatically",
                        18
                )
        );

        TextView included = UiKit.body(
                this,
                "✓ Videos    ✓ English subtitles    ✓ Official Arabic subtitles    ✓ Readings & assets",
                13
        );
        LinearLayout.LayoutParams includedLp = UiKit.full(this);
        includedLp.setMargins(
                0,
                UiKit.dp(this, 7),
                0,
                UiKit.dp(this, 12)
        );
        optionsCard.addView(included, includedLp);

        fallbackSwitch = new Switch(this);
        fallbackSwitch.setText(
                "ترجمة العربية تلقائيًا لو الرسمية مش متاحة"
        );
        fallbackSwitch.setTextColor(UiKit.TEXT);
        fallbackSwitch.setTextSize(14);
        fallbackSwitch.setChecked(true);
        optionsCard.addView(
                fallbackSwitch,
                UiKit.full(this)
        );

        pdfSwitch = new Switch(this);
        pdfSwitch.setText(
                "البحث عن PDF إضافية داخل الـReadings"
        );
        pdfSwitch.setTextColor(UiKit.TEXT);
        pdfSwitch.setTextSize(14);
        pdfSwitch.setChecked(true);
        optionsCard.addView(
                pdfSwitch,
                UiKit.full(this)
        );

        downloadButton =
                UiKit.primaryButton(this, "Download course");

        LinearLayout.LayoutParams downloadLp = UiKit.full(this);
        downloadLp.setMargins(
                0,
                UiKit.dp(this, 18),
                0,
                0
        );
        root.addView(downloadButton, downloadLp);
        downloadButton.setOnClickListener(v ->
                beginDownload()
        );

        progressCard = UiKit.card(this);
        LinearLayout.LayoutParams pcLp = UiKit.full(this);
        pcLp.setMargins(
                0,
                UiKit.dp(this, 14),
                0,
                0
        );
        root.addView(progressCard, pcLp);
        progressCard.setVisibility(View.GONE);

        LinearLayout progressHeader = new LinearLayout(this);
        progressHeader.setOrientation(LinearLayout.HORIZONTAL);
        progressHeader.setGravity(Gravity.CENTER_VERTICAL);

        progressTitle =
                UiKit.title(this, "Preparing…", 17);

        progressHeader.addView(
                progressTitle,
                new LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                )
        );

        progressPercent =
                UiKit.title(this, "0%", 20);
        progressPercent.setTextColor(UiKit.ACCENT);
        progressHeader.addView(progressPercent);

        progressCard.addView(progressHeader);

        progressBar = new ProgressBar(
                this,
                null,
                android.R.attr.progressBarStyleHorizontal
        );
        progressBar.setIndeterminate(false);
        progressBar.setMax(100);
        progressBar.setProgress(0);

        LinearLayout.LayoutParams pbLp = UiKit.full(this);
        pbLp.setMargins(
                0,
                UiKit.dp(this, 12),
                0,
                UiKit.dp(this, 8)
        );
        progressCard.addView(progressBar, pbLp);

        progressDetail = UiKit.body(
                this,
                "Starting…",
                13
        );
        progressCard.addView(progressDetail);

        pauseButton =
                UiKit.secondaryButton(this, "Pause download");
        pauseButton.setTextColor(UiKit.ACCENT);
        pauseButton.setBackground(
                UiKit.roundedStroke(
                        this,
                        Color.WHITE,
                        14,
                        UiKit.ACCENT
                )
        );

        LinearLayout.LayoutParams pauseLp = UiKit.full(this);
        pauseLp.setMargins(
                0,
                UiKit.dp(this, 12),
                0,
                0
        );
        progressCard.addView(pauseButton, pauseLp);
        pauseButton.setVisibility(View.GONE);
        pauseButton.setOnClickListener(v ->
                requestPause()
        );

        stopButton =
                UiKit.secondaryButton(this, "Stop download");
        stopButton.setTextColor(Color.rgb(255, 59, 48));
        stopButton.setBackground(
                UiKit.roundedStroke(
                        this,
                        Color.WHITE,
                        14,
                        Color.rgb(255, 59, 48)
                )
        );

        LinearLayout.LayoutParams stopLp = UiKit.full(this);
        stopLp.setMargins(
                0,
                UiKit.dp(this, 12),
                0,
                0
        );
        progressCard.addView(stopButton, stopLp);
        stopButton.setVisibility(View.GONE);
        stopButton.setOnClickListener(v ->
                requestStop()
        );

        setContentView(scroll);
    }

    private void refreshAccountState() {
        String cookies = prefs.getString(
                LoginActivity.COOKIE_KEY,
                ""
        );

        if (cookies != null &&
                cookies.contains("\tCAUTH\t")) {
            accountState.setText(
                    "● Coursera account connected"
            );
            accountState.setTextColor(
                    Color.rgb(52, 199, 89)
            );
        } else {
            accountState.setText(
                    "● اربط حساب Coursera قبل أول تحميل"
            );
            accountState.setTextColor(
                    Color.rgb(255, 149, 0)
            );
        }
    }

    private void refreshDestination() {
        boolean local = destinationMode == 0;

        localButton.setTextColor(
                local ? Color.WHITE : UiKit.TEXT
        );
        localButton.setBackground(
                UiKit.rounded(
                        this,
                        local
                                ? UiKit.ACCENT
                                : Color.TRANSPARENT,
                        12
                )
        );

        driveButton.setTextColor(
                local ? UiKit.TEXT : Color.WHITE
        );
        driveButton.setBackground(
                UiKit.rounded(
                        this,
                        local
                                ? Color.TRANSPARENT
                                : UiKit.ACCENT,
                        12
                )
        );

        String key = local
                ? "local_uri"
                : "drive_uri";

        String uri = prefs.getString(key, "");

        if (uri == null || uri.isEmpty()) {
            folderState.setText(
                    local
                            ? "لم يتم اختيار فولدر على الهاتف بعد."
                            : "لم يتم اختيار فولدر Google Drive بعد."
            );

            chooseFolderButton.setText(
                    local
                            ? "اختيار فولدر على الهاتف"
                            : "اختيار فولدر في Google Drive"
            );
        } else {
            folderState.setText(
                    local
                            ? "✓ فولدر الهاتف محفوظ"
                            : "✓ فولدر Google Drive محفوظ"
            );

            chooseFolderButton.setText(
                    "تغيير الفولدر"
            );
        }
    }

    private void chooseDestinationFolder() {
        Intent intent =
                new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);

        intent.addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION |
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION |
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION |
                Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        );

        startActivityForResult(
                intent,
                destinationMode == 0
                        ? PICK_LOCAL
                        : PICK_DRIVE
        );
    }

    @Override
    protected void onActivityResult(
            int requestCode,
            int resultCode,
            Intent data
    ) {
        super.onActivityResult(
                requestCode,
                resultCode,
                data
        );

        if (resultCode != RESULT_OK ||
                data == null ||
                data.getData() == null) {
            return;
        }

        Uri uri = data.getData();

        int flags = data.getFlags() & (
                Intent.FLAG_GRANT_READ_URI_PERMISSION |
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        );

        try {
            getContentResolver()
                    .takePersistableUriPermission(
                            uri,
                            flags
                    );
        } catch (Exception ignored) {
        }

        if (requestCode == PICK_LOCAL) {
            prefs.edit()
                    .putString(
                            "local_uri",
                            uri.toString()
                    )
                    .apply();
        } else if (requestCode == PICK_DRIVE) {
            prefs.edit()
                    .putString(
                            "drive_uri",
                            uri.toString()
                    )
                    .apply();
        }

        refreshDestination();
    }

    private int selectedModules() {
        int p = scopeSpinner.getSelectedItemPosition();
        return p == 0 ? 0 : p;
    }

    private void beginDownload() {
        String url = courseInput.getText().toString().trim();

        if (url.isEmpty() || !url.contains("coursera.org/learn/")) {
            Toast.makeText(
                    this,
                    "الصق رابط Coursera صحيح.",
                    Toast.LENGTH_LONG
            ).show();
            return;
        }

        String cookies = prefs.getString(LoginActivity.COOKIE_KEY, "");

        if (cookies == null || !cookies.contains("\tCAUTH\t")) {
            Toast.makeText(
                    this,
                    "اربط حساب Coursera أولاً.",
                    Toast.LENGTH_LONG
            ).show();

            startActivity(new Intent(this, LoginActivity.class));
            return;
        }

        String uri = prefs.getString(
                destinationMode == 0 ? "local_uri" : "drive_uri",
                ""
        );

        if (uri == null || uri.isEmpty()) {
            Toast.makeText(
                    this,
                    destinationMode == 0
                            ? "اختار فولدر على الهاتف أولاً."
                            : "اختار فولدر Google Drive أولاً.",
                    Toast.LENGTH_LONG
            ).show();
            chooseDestinationFolder();
            return;
        }

        prefs.edit()
                .putString("job_course_url", url)
                .putString("job_destination_uri", uri)
                .putInt("job_modules", selectedModules())
                .putBoolean("job_fallback_arabic", fallbackSwitch.isChecked())
                .putBoolean("job_scan_pdfs", pdfSwitch.isChecked())
                .putString("job_state", "running")
                .putInt("job_percent", 0)
                .putString("job_status", "Preparing course…")
                .putString("job_detail", "Reading course content.")
                .apply();

        Intent service = new Intent(this, DownloadService.class);
        service.putExtra("course_url", url);
        service.putExtra("cookies", cookies);
        service.putExtra("destination_uri", uri);
        service.putExtra("modules", selectedModules());
        service.putExtra("fallback_arabic", fallbackSwitch.isChecked());
        service.putExtra("scan_pdfs", pdfSwitch.isChecked());

        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(service);
        } else {
            startService(service);
        }

        showRunningUi(
                0,
                "Preparing course…",
                "قراءة محتوى الكورس قبل بدء الملفات."
        );

        Toast.makeText(
                this,
                "بدأ التحميل.",
                Toast.LENGTH_SHORT
        ).show();
    }

    private void requestPause() {
        pauseButton.setEnabled(false);
        pauseButton.setText("Pausing…");

        Intent pause = new Intent(this, DownloadService.class);
        pause.setAction(DownloadService.ACTION_PAUSE);
        startService(pause);

        progressTitle.setText("Pausing download…");
        progressDetail.setText(
                "هيتم حفظ الجزء الحالي، وتقدر تكمل من نفس المكان بعدين."
        );
    }

    private void resumeDownload() {
        String cookies = prefs.getString(LoginActivity.COOKIE_KEY, "");
        if (cookies == null || !cookies.contains("\tCAUTH\t")) {
            Toast.makeText(
                    this,
                    "جلسة Coursera غير متاحة. اربط الحساب ثم اضغط Resume.",
                    Toast.LENGTH_LONG
            ).show();
            return;
        }

        pauseButton.setEnabled(false);
        pauseButton.setText("Resuming…");

        Intent resume = new Intent(this, DownloadService.class);
        resume.setAction(DownloadService.ACTION_RESUME);

        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(resume);
        } else {
            startService(resume);
        }

        prefs.edit().putString("job_state", "running").apply();

        showRunningUi(
                prefs.getInt("job_percent", 0),
                "Resuming download…",
                "Checking completed files and continuing the partial file."
        );
    }

    private void showRunningUi(int percent, String status, String detail) {
        downloadButton.setEnabled(false);
        downloadButton.setAlpha(0.55f);

        progressCard.setVisibility(View.VISIBLE);
        progressTitle.setText(status);
        progressTitle.setTextColor(UiKit.TEXT);

        progressPercent.setText(percent + "%");
        progressPercent.setTextColor(UiKit.ACCENT);

        progressDetail.setText(detail);
        progressBar.setIndeterminate(false);
        progressBar.setProgress(percent);

        pauseButton.setVisibility(View.VISIBLE);
        pauseButton.setEnabled(true);
        pauseButton.setText("Pause download");
        pauseButton.setOnClickListener(v -> requestPause());

        stopButton.setVisibility(View.VISIBLE);
        stopButton.setEnabled(true);
        stopButton.setText("Cancel download");
    }

    private void showPausedUi(int percent, String status, String detail) {
        downloadButton.setEnabled(false);
        downloadButton.setAlpha(0.55f);

        progressCard.setVisibility(View.VISIBLE);
        progressTitle.setText(status);
        progressTitle.setTextColor(Color.rgb(255, 149, 0));

        progressPercent.setText(percent + "%");
        progressPercent.setTextColor(Color.rgb(255, 149, 0));

        progressDetail.setText(detail);
        progressBar.setIndeterminate(false);
        progressBar.setProgress(percent);

        pauseButton.setVisibility(View.VISIBLE);
        pauseButton.setEnabled(true);
        pauseButton.setText("Resume download");
        pauseButton.setOnClickListener(v -> resumeDownload());

        stopButton.setVisibility(View.VISIBLE);
        stopButton.setEnabled(true);
        stopButton.setText("Cancel download");
    }

    private void restoreJobState() {
        String savedUrl = prefs.getString("job_course_url", "");
        if (savedUrl != null && !savedUrl.isEmpty()) {
            courseInput.setText(savedUrl);
        }

        int modules = prefs.getInt("job_modules", 0);
        if (modules >= 0 && modules <= 5) {
            scopeSpinner.setSelection(modules);
        }

        fallbackSwitch.setChecked(
                prefs.getBoolean("job_fallback_arabic", true)
        );
        pdfSwitch.setChecked(
                prefs.getBoolean("job_scan_pdfs", true)
        );

        String state = prefs.getString("job_state", "");
        int percent = prefs.getInt("job_percent", 0);
        String status = prefs.getString("job_status", "");
        String detail = prefs.getString("job_detail", "");

        if ("running".equals(state) || "pausing".equals(state)) {
            if (DownloadService.isRunning()) {
                showRunningUi(
                        percent,
                        status.isEmpty() ? "Downloading…" : status,
                        detail
                );
            } else {
                prefs.edit().putString("job_state", "paused").apply();
                showPausedUi(
                        percent,
                        "Download ready to resume",
                        "التطبيق اتقفل أثناء المهمة. اضغط Resume للمتابعة من الملفات المحفوظة."
                );
            }
        } else if ("paused".equals(state)) {
            showPausedUi(
                    percent,
                    status.isEmpty() ? "Download paused" : status,
                    detail.isEmpty()
                            ? "اضغط Resume للمتابعة من نفس المكان."
                            : detail
            );
        } else if (
                "complete".equals(state) ||
                "failed".equals(state) ||
                "stopped".equals(state)
        ) {
            progressCard.setVisibility(View.VISIBLE);
            progressTitle.setText(status);
            progressPercent.setText(percent + "%");
            progressBar.setProgress(percent);
            progressDetail.setText(detail);
            pauseButton.setVisibility(View.GONE);
            stopButton.setVisibility(View.GONE);
            downloadButton.setEnabled(true);
            downloadButton.setAlpha(1f);
        }
    }

    private void requestStop() {
        pauseButton.setEnabled(false);
        stopButton.setEnabled(false);
        stopButton.setText("Cancelling…");

        Intent stop = new Intent(this, DownloadService.class);
        stop.setAction(DownloadService.ACTION_STOP);
        startService(stop);

        progressTitle.setText("Cancelling download…");
        progressDetail.setText(
                "سيتم إلغاء الجزء غير المكتمل مع الاحتفاظ بالملفات التي اكتملت."
        );
    }

    @Override
    protected void onStart() {
        super.onStart();

        IntentFilter filter =
                new IntentFilter(
                        DownloadService.ACTION_PROGRESS
                );

        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(
                    progressReceiver,
                    filter,
                    Context.RECEIVER_NOT_EXPORTED
            );
        } else {
            registerReceiver(
                    progressReceiver,
                    filter
            );
        }

        receiverRegistered = true;
    }

    @Override
    protected void onStop() {
        super.onStop();

        if (receiverRegistered) {
            unregisterReceiver(progressReceiver);
            receiverRegistered = false;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (prefs != null) {
            refreshAccountState();
            refreshDestination();
            restoreJobState();
        }
    }
}

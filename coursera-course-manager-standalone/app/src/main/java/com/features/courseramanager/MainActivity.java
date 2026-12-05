package com.features.courseramanager;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;\nimport android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.List;

public class MainActivity extends Activity {
    private LinearLayout content;
    private Button homeTab;
    private Button libraryTab;
    private Button downloadsTab;
    private Button settingsTab;
    private boolean receiverRegistered = false;
    private int currentPage = 0;

    private final BroadcastReceiver progressReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context,Intent intent) {
            if (currentPage == 0) renderHome();
            else if (currentPage == 1) renderLibrary();
            else if (currentPage == 2) renderDownloads();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);\n        UiKit.applyTheme(this);

        getWindow().setStatusBarColor(UiKit.BG);
        getWindow().setNavigationBarColor(UiKit.BG);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},71);
        }

        buildShell();
        showPage(0);
    }

    private void buildShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiKit.BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(UiKit.dp(this,20),UiKit.dp(this,18),UiKit.dp(this,20),UiKit.dp(this,28));
        scroll.addView(content);

        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1f));

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER);
        nav.setPadding(UiKit.dp(this,8),UiKit.dp(this,6),UiKit.dp(this,8),UiKit.dp(this,8));
        nav.setBackground(UiKit.roundedStroke(this,Color.WHITE,22,UiKit.BORDER));

        homeTab = navButton("Home");
        libraryTab = navButton("Library");
        downloadsTab = navButton("Downloads");
        settingsTab = navButton("Settings");

        nav.addView(homeTab,new LinearLayout.LayoutParams(0,UiKit.dp(this,56),1f));
        nav.addView(libraryTab,new LinearLayout.LayoutParams(0,UiKit.dp(this,56),1f));
        nav.addView(downloadsTab,new LinearLayout.LayoutParams(0,UiKit.dp(this,56),1f));
        nav.addView(settingsTab,new LinearLayout.LayoutParams(0,UiKit.dp(this,56),1f));

        homeTab.setOnClickListener(v -> showPage(0));
        libraryTab.setOnClickListener(v -> showPage(1));
        downloadsTab.setOnClickListener(v -> showPage(2));
        settingsTab.setOnClickListener(v -> showPage(3));

        root.addView(nav);
        setContentView(root);
    }

    private Button navButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(11);
        b.setBackgroundColor(Color.TRANSPARENT);
        return b;
    }

    private void showPage(int page) {
        currentPage = page;
        homeTab.setTextColor(page==0 ? UiKit.ACCENT : UiKit.SECONDARY);
        libraryTab.setTextColor(page==1 ? UiKit.ACCENT : UiKit.SECONDARY);
        downloadsTab.setTextColor(page==2 ? UiKit.ACCENT : UiKit.SECONDARY);
        settingsTab.setTextColor(page==3 ? UiKit.ACCENT : UiKit.SECONDARY);

        if (page==0) renderHome();
        else if (page==1) renderLibrary();
        else if (page==2) renderDownloads();
        else renderSettings();
    }

    private void renderHeader(String eyebrow,String title,String subtitle) {
        TextView e = UiKit.body(this,eyebrow,11);
        e.setLetterSpacing(0.14f);
        content.addView(e);

        TextView t = UiKit.title(this,title,30);
        content.addView(t);

        TextView s = UiKit.body(this,subtitle,14);
        LinearLayout.LayoutParams lp = UiKit.full(this);
        lp.setMargins(0,UiKit.dp(this,5),0,UiKit.dp(this,16));
        content.addView(s,lp);
    }

    private void renderHome() {
        content.removeAllViews();
        renderHeader(
                "COURSE MANAGER",
                "Your learning, offline.",
                "Download, organize, watch and continue your courses from one place."
        );

        List<JSONObject> jobs = AppStore.jobs(this);
        JSONObject active = null;
        for (JSONObject job : jobs) {
            String state = job.optString("state");
            if ("running".equals(state) || "paused".equals(state) || "queued".equals(state) || "pausing".equals(state)) {
                active = job;
                break;
            }
        }

        if (active != null) {
            content.addView(downloadCard(active,true));
        } else {
            LinearLayout welcome = UiKit.card(this);
            welcome.addView(UiKit.title(this,"Ready for your next course?",18));
            TextView hint = UiKit.body(this,"Paste a Coursera link, choose modules and destination, then let Course Manager handle the rest.",13);
            LinearLayout.LayoutParams hp = UiKit.full(this);
            hp.setMargins(0,UiKit.dp(this,5),0,UiKit.dp(this,12));
            welcome.addView(hint,hp);

            Button add = UiKit.primaryButton(this,"＋  Add course");
            add.setOnClickListener(v -> startActivity(new Intent(this,AddCourseActivity.class)));
            welcome.addView(add);
            content.addView(welcome);
        }

        List<JSONObject> library = AppStore.library(this);
        long totalBytes = 0;
        for (JSONObject c : library) totalBytes += c.optLong("bytes",0);

        LinearLayout stats = UiKit.card(this);
        LinearLayout.LayoutParams sp = UiKit.full(this);
        sp.setMargins(0,UiKit.dp(this,14),0,0);
        content.addView(stats,sp);

        stats.addView(UiKit.title(this,"Library overview",18));
        TextView statText = UiKit.body(
                this,
                library.size() + " courses  ·  " +
                AppStore.formatBytes(totalBytes) + " managed  ·  " +
                countCompleted(jobs) + " completed downloads",
                14
        );
        LinearLayout.LayoutParams stp = UiKit.full(this);
        stp.setMargins(0,UiKit.dp(this,6),0,0);
        stats.addView(statText,stp);

        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams qp = UiKit.full(this);
        qp.setMargins(0,UiKit.dp(this,14),0,0);
        content.addView(quick,qp);

        Button add = UiKit.secondaryButton(this,"Add course");
        Button openDownloads = UiKit.secondaryButton(this,"Downloads");
        quick.addView(add,new LinearLayout.LayoutParams(0,UiKit.dp(this,50),1f));
        LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(0,UiKit.dp(this,50),1f);
        dlLp.setMargins(UiKit.dp(this,8),0,0,0);
        quick.addView(openDownloads,dlLp);

        add.setOnClickListener(v -> startActivity(new Intent(this,AddCourseActivity.class)));
        openDownloads.setOnClickListener(v -> showPage(2));

        TextView credit = UiKit.body(this,"Created by Eng.Ahmed Turkey",12);
        credit.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams cp = UiKit.full(this);
        cp.setMargins(0,UiKit.dp(this,24),0,0);
        content.addView(credit,cp);
    }

    private void renderLibrary() {
        content.removeAllViews();
        renderHeader("LIBRARY","Course Library","Your completed offline courses and lessons.");

        Button add = UiKit.primaryButton(this,"＋  Add course");
        add.setOnClickListener(v -> startActivity(new Intent(this,AddCourseActivity.class)));
        content.addView(add);

        List<JSONObject> library = AppStore.library(this);
        if (library.isEmpty()) {
            LinearLayout empty = UiKit.card(this);
            LinearLayout.LayoutParams ep = UiKit.full(this);
            ep.setMargins(0,UiKit.dp(this,14),0,0);
            content.addView(empty,ep);
            empty.addView(UiKit.title(this,"No completed courses yet",17));
            empty.addView(UiKit.body(this,"Completed downloads will automatically appear here.",13));
            return;
        }

        for (JSONObject course : library) {
            LinearLayout card = UiKit.card(this);
            LinearLayout.LayoutParams cp = UiKit.full(this);
            cp.setMargins(0,UiKit.dp(this,12),0,0);
            content.addView(card,cp);

            card.addView(UiKit.title(this,course.optString("title","Course"),17));
            TextView meta = UiKit.body(
                    this,
                    course.optInt("video_count",0) + " lessons · " +
                    AppStore.formatBytes(course.optLong("bytes",0)) + " · " +
                    course.optInt("arabic_count",0) + " AR subtitles",
                    12
            );
            LinearLayout.LayoutParams mp = UiKit.full(this);
            mp.setMargins(0,UiKit.dp(this,4),0,UiKit.dp(this,9));
            card.addView(meta,mp);

            Button open = UiKit.secondaryButton(this,"Open course");
            open.setOnClickListener(v -> {
                Intent i = new Intent(this,CourseDetailActivity.class);
                i.putExtra(CourseDetailActivity.EXTRA_JOB_ID,course.optString("job_id"));
                startActivity(i);
            });
            card.addView(open);
        }
    }

    private void renderDownloads() {
        content.removeAllViews();
        renderHeader("DOWNLOADS","Download Manager","Queue, pause, resume and monitor every course.");

        Button add = UiKit.primaryButton(this,"＋  Add another course");
        add.setOnClickListener(v -> startActivity(new Intent(this,AddCourseActivity.class)));
        content.addView(add);

        List<JSONObject> jobs = AppStore.jobs(this);
        if (jobs.isEmpty()) {
            LinearLayout empty = UiKit.card(this);
            LinearLayout.LayoutParams ep = UiKit.full(this);
            ep.setMargins(0,UiKit.dp(this,14),0,0);
            content.addView(empty,ep);
            empty.addView(UiKit.title(this,"Your queue is empty",17));
            empty.addView(UiKit.body(this,"Add multiple courses and they’ll download one after another.",13));
            return;
        }

        for (JSONObject job : jobs) content.addView(downloadCard(job,false));
    }

    private LinearLayout downloadCard(JSONObject job,boolean featured) {
        LinearLayout card = UiKit.card(this);
        LinearLayout.LayoutParams cp = UiKit.full(this);
        cp.setMargins(0,featured ? 0 : UiKit.dp(this,12),0,0);
        card.setLayoutParams(cp);

        String state = job.optString("state","queued");
        int percent = job.optInt("progress",0);

        TextView title = UiKit.title(this,job.optString("title","Course"),17);
        card.addView(title);

        TextView status = UiKit.body(this,stateLabel(state) + " · " + percent + "%",13);
        LinearLayout.LayoutParams slp = UiKit.full(this);
        slp.setMargins(0,UiKit.dp(this,4),0,UiKit.dp(this,8));
        card.addView(status,slp);

        ProgressBar bar = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(percent);
        card.addView(bar,UiKit.full(this));

        TextView detail = UiKit.body(
                this,
                job.optString("detail","") +
                (job.optLong("estimated_bytes",0)>0 ? " · " + AppStore.formatBytes(job.optLong("estimated_bytes",0)) + " est." : ""),
                12
        );
        LinearLayout.LayoutParams dp = UiKit.full(this);
        dp.setMargins(0,UiKit.dp(this,7),0,UiKit.dp(this,9));
        card.addView(detail,dp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(actions);

        String id = job.optString("id");

        if ("running".equals(state) || "pausing".equals(state)) {
            Button pause = UiKit.secondaryButton(this,"Pause");
            Button cancel = UiKit.secondaryButton(this,"Cancel");
            actions.addView(pause,new LinearLayout.LayoutParams(0,UiKit.dp(this,46),1f));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,UiKit.dp(this,46),1f);
            clp.setMargins(UiKit.dp(this,7),0,0,0);
            actions.addView(cancel,clp);

            pause.setOnClickListener(v -> serviceAction(DownloadService.ACTION_PAUSE_JOB,id));
            cancel.setOnClickListener(v -> serviceAction(DownloadService.ACTION_CANCEL_JOB,id));

        } else if ("paused".equals(state) || "failed".equals(state)) {
            Button resume = UiKit.primaryButton(this,"Resume");
            Button cancel = UiKit.secondaryButton(this,"Cancel");
            actions.addView(resume,new LinearLayout.LayoutParams(0,UiKit.dp(this,46),1f));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,UiKit.dp(this,46),1f);
            clp.setMargins(UiKit.dp(this,7),0,0,0);
            actions.addView(cancel,clp);

            resume.setOnClickListener(v -> serviceAction(DownloadService.ACTION_RESUME_JOB,id));
            cancel.setOnClickListener(v -> serviceAction(DownloadService.ACTION_CANCEL_JOB,id));

        } else if ("queued".equals(state)) {
            Button start = UiKit.secondaryButton(this,"Start queue");
            Button cancel = UiKit.secondaryButton(this,"Remove");
            actions.addView(start,new LinearLayout.LayoutParams(0,UiKit.dp(this,46),1f));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,UiKit.dp(this,46),1f);
            clp.setMargins(UiKit.dp(this,7),0,0,0);
            actions.addView(cancel,clp);

            start.setOnClickListener(v -> serviceAction(DownloadService.ACTION_PROCESS_QUEUE,id));
            cancel.setOnClickListener(v -> {
                AppStore.updateJob(this,id,"cancelled",-1,"Cancelled","Removed from queue.");
                renderDownloads();
            });

        } else if ("completed".equals(state)) {
            Button open = UiKit.secondaryButton(this,"Open in Library");
            open.setOnClickListener(v -> {
                Intent i = new Intent(this,CourseDetailActivity.class);
                i.putExtra(CourseDetailActivity.EXTRA_JOB_ID,id);
                startActivity(i);
            });
            actions.addView(open,new LinearLayout.LayoutParams(-1,UiKit.dp(this,46)));

        } else {
            Button remove = UiKit.secondaryButton(this,"Remove");
            remove.setOnClickListener(v -> {
                AppStore.removeJob(this,id);
                renderDownloads();
            });
            actions.addView(remove,new LinearLayout.LayoutParams(-1,UiKit.dp(this,46)));
        }

        return card;
    }

    private void serviceAction(String action,String jobId) {
        Intent i = new Intent(this,DownloadService.class);
        i.setAction(action);
        i.putExtra(DownloadService.EXTRA_JOB_ID,jobId);

        if (Build.VERSION.SDK_INT >= 26 && (DownloadService.ACTION_PROCESS_QUEUE.equals(action) || DownloadService.ACTION_RESUME_JOB.equals(action))) {
            startForegroundService(i);
        } else {
            startService(i);
        }
        Toast.makeText(this,stateToast(action),Toast.LENGTH_SHORT).show();
    }

    private String stateToast(String action) {
        if (DownloadService.ACTION_PAUSE_JOB.equals(action)) return "Pausing…";
        if (DownloadService.ACTION_CANCEL_JOB.equals(action)) return "Cancelling…";
        if (DownloadService.ACTION_RESUME_JOB.equals(action)) return "Queued to resume";
        return "Queue started";
    }

    private void renderSettings() {
        content.removeAllViews();
        renderHeader("SETTINGS","Course Manager","Account, storage and app information.");

        LinearLayout accountCard = UiKit.card(this);
        content.addView(accountCard);
        accountCard.addView(UiKit.title(this,"Coursera account",17));

        String cookies = getSharedPreferences(LoginActivity.PREFS,MODE_PRIVATE).getString(LoginActivity.COOKIE_KEY,"");
        TextView accountState = UiKit.body(this,cookies != null && cookies.contains("\tCAUTH\t") ? "Connected ✓" : "Not connected",13);
        accountState.setTextColor(cookies != null && cookies.contains("\tCAUTH\t") ? Color.rgb(52,199,89) : Color.rgb(255,149,0));
        LinearLayout.LayoutParams asp = UiKit.full(this);
        asp.setMargins(0,UiKit.dp(this,4),0,UiKit.dp(this,9));
        accountCard.addView(accountState,asp);

        Button account = UiKit.secondaryButton(this,"Manage Coursera account");
        account.setOnClickListener(v -> startActivity(new Intent(this,LoginActivity.class)));
        accountCard.addView(account);

        LinearLayout appearance = UiKit.card(this);
        LinearLayout.LayoutParams appearanceLp = UiKit.full(this);
        appearanceLp.setMargins(0,UiKit.dp(this,14),0,0);
        content.addView(appearance,appearanceLp);
        appearance.addView(UiKit.title(this,"Appearance",17));

        Switch darkMode = new Switch(this);
        darkMode.setText("Dark Mode");
        darkMode.setTextColor(UiKit.TEXT);
        darkMode.setTextSize(14);
        darkMode.setChecked(UiKit.isDark(this));
        darkMode.setOnCheckedChangeListener((buttonView,isChecked) -> {
            getSharedPreferences("course_manager_ui",MODE_PRIVATE)
                    .edit()
                    .putBoolean("dark_mode",isChecked)
                    .apply();
            UiKit.applyTheme(this);
            recreate();
        });
        LinearLayout.LayoutParams darkLp = UiKit.full(this);
        darkLp.setMargins(0,UiKit.dp(this,7),0,0);
        appearance.addView(darkMode,darkLp);

        long bytes = 0;
        List<JSONObject> library = AppStore.library(this);
        for (JSONObject course : library) bytes += course.optLong("bytes",0);

        LinearLayout storage = UiKit.card(this);
        LinearLayout.LayoutParams stp = UiKit.full(this);
        stp.setMargins(0,UiKit.dp(this,14),0,0);
        content.addView(storage,stp);
        storage.addView(UiKit.title(this,"Storage Manager",17));
        TextView storageText = UiKit.body(this,library.size() + " courses · " + AppStore.formatBytes(bytes) + " in your managed library",13);
        LinearLayout.LayoutParams sx = UiKit.full(this);
        sx.setMargins(0,UiKit.dp(this,5),0,0);
        storage.addView(storageText,sx);

        LinearLayout about = UiKit.card(this);
        LinearLayout.LayoutParams ap = UiKit.full(this);
        ap.setMargins(0,UiKit.dp(this,14),0,0);
        content.addView(about,ap);
        about.addView(UiKit.title(this,"About",17));

        TextView brand = UiKit.body(
                this,
                "Course Manager v3\nDownload • Learn • Manage • Track\n\nCreated by Eng.Ahmed Turkey",
                14
        );
        LinearLayout.LayoutParams bp = UiKit.full(this);
        bp.setMargins(0,UiKit.dp(this,7),0,0);
        about.addView(brand,bp);

        TextView legal = UiKit.body(this,"Course Manager only accesses content available to the authenticated Coursera account. Coursera is a third-party service and is not affiliated with this app.",11);
        LinearLayout.LayoutParams lp = UiKit.full(this);
        lp.setMargins(0,UiKit.dp(this,14),0,0);
        content.addView(legal,lp);
    }

    private int countCompleted(List<JSONObject> jobs) {
        int count = 0;
        for (JSONObject j : jobs) if ("completed".equals(j.optString("state"))) count++;
        return count;
    }

    private String stateLabel(String state) {
        if ("running".equals(state)) return "Downloading";
        if ("paused".equals(state)) return "Paused";
        if ("queued".equals(state)) return "Queued";
        if ("completed".equals(state)) return "Completed";
        if ("failed".equals(state)) return "Failed";
        if ("cancelled".equals(state)) return "Cancelled";
        if ("pausing".equals(state)) return "Pausing";
        if ("cancelling".equals(state)) return "Cancelling";
        return state;
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(DownloadService.ACTION_PROGRESS);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(progressReceiver,filter,Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(progressReceiver,filter);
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
        showPage(currentPage);
    }
}

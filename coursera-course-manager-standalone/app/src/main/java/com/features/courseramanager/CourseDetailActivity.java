package com.features.courseramanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.net.Uri;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CourseDetailActivity extends Activity {
    public static final String EXTRA_JOB_ID = "job_id";

    private String jobId;
    private JSONObject course;
    private ExoPlayer player;
    private PlayerView playerView;
    private TextView nowPlaying;
    private LinearLayout lessonsWrap;
    private JSONObject currentVideo;
    private final Map<String,List<JSONObject>> subtitlesByKey = new HashMap<>();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        UiKit.applyTheme(this);
        jobId = getIntent().getStringExtra(EXTRA_JOB_ID);
        course = AppStore.libraryCourse(this,jobId);

        if (course == null) {
            finish();
            return;
        }

        getWindow().setStatusBarColor(UiKit.BG);
        getWindow().setNavigationBarColor(UiKit.BG);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        buildUi();
        buildFileIndex();
        renderLessons();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(UiKit.BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(UiKit.dp(this,18),UiKit.dp(this,16),UiKit.dp(this,18),UiKit.dp(this,28));
        scroll.addView(root);

        TextView back = UiKit.body(this,"‹  Library",17);
        back.setTextColor(UiKit.ACCENT);
        back.setOnClickListener(v -> finish());
        root.addView(back);

        TextView title = UiKit.title(this,course.optString("title","Course"),27);
        LinearLayout.LayoutParams titleLp = UiKit.full(this);
        titleLp.setMargins(0,UiKit.dp(this,8),0,0);
        root.addView(title,titleLp);

        LinearLayout badges = new LinearLayout(this);
        badges.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams badgesLp = UiKit.full(this);
        badgesLp.setMargins(0,UiKit.dp(this,9),0,UiKit.dp(this,9));
        root.addView(badges,badgesLp);

        TextView offline = UiKit.pill(this,"OFFLINE",UiKit.SUCCESS,Color.argb(28,34,197,94));
        badges.addView(offline,new LinearLayout.LayoutParams(-2,-2));
        TextView storageBadge = UiKit.pill(this,AppStore.formatBytes(course.optLong("bytes",0)),UiKit.ACCENT,Color.argb(24,22,112,255));
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(-2,-2);
        sbp.setMargins(UiKit.dp(this,7),0,0,0);
        badges.addView(storageBadge,sbp);

        TextView meta = UiKit.body(
                this,
                course.optInt("video_count",0) + " lessons  ·  " +
                course.optInt("english_count",0) + " EN  ·  " +
                course.optInt("arabic_count",0) + " AR  ·  " +
                course.optInt("pdf_count",0) + " PDFs",
                13
        );
        LinearLayout.LayoutParams metaLp = UiKit.full(this);
        metaLp.setMargins(0,UiKit.dp(this,4),0,UiKit.dp(this,14));
        root.addView(meta,metaLp);

        LinearLayout playerCard = UiKit.card(this);
        root.addView(playerCard);

        nowPlaying = UiKit.title(this,"Choose a lesson",16);
        playerCard.addView(nowPlaying);

        playerView = new PlayerView(this);
        playerView.setUseController(true);
        playerView.setBackgroundColor(android.graphics.Color.BLACK);
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiKit.dp(this,220)
        );
        pvLp.setMargins(0,UiKit.dp(this,10),0,0);
        playerCard.addView(playerView,pvLp);

        TextView hint = UiKit.body(this,"Subtitles are selectable from the player’s subtitle/track controls when available.",12);
        LinearLayout.LayoutParams hLp = UiKit.full(this);
        hLp.setMargins(0,UiKit.dp(this,8),0,0);
        playerCard.addView(hint,hLp);

        Button deleteCourse = UiKit.secondaryButton(this,"Delete downloaded course");
        deleteCourse.setTextColor(Color.rgb(255,59,48));
        LinearLayout.LayoutParams deleteLp = UiKit.full(this);
        deleteLp.setMargins(0,UiKit.dp(this,12),0,0);
        root.addView(deleteCourse,deleteLp);
        deleteCourse.setOnClickListener(v -> confirmDelete());

        TextView lessonsTitle = UiKit.title(this,"Lessons",19);
        LinearLayout.LayoutParams ltLp = UiKit.full(this);
        ltLp.setMargins(0,UiKit.dp(this,18),0,UiKit.dp(this,8));
        root.addView(lessonsTitle,ltLp);

        lessonsWrap = new LinearLayout(this);
        lessonsWrap.setOrientation(LinearLayout.VERTICAL);
        root.addView(lessonsWrap);

        player = new ExoPlayer.Builder(this).build();
        playerView.setPlayer(player);

        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_ENDED && currentVideo != null) {
                    String key = progressKey(currentVideo.optString("relative_path"));
                    getSharedPreferences("course_progress",MODE_PRIVATE)
                            .edit()
                            .putBoolean(key + "_done",true)
                            .putLong(key,0)
                            .apply();
                    renderLessons();
                }
            }
        });
    }

    private void buildFileIndex() {
        subtitlesByKey.clear();
        JSONArray files = course.optJSONArray("files");
        if (files == null) return;

        for (int i=0;i<files.length();i++) {
            JSONObject file = files.optJSONObject(i);
            if (file == null || !"subtitle".equals(file.optString("kind"))) continue;

            String rel = file.optString("relative_path");
            String key = subtitleBase(rel);
            List<JSONObject> list = subtitlesByKey.get(key);
            if (list == null) {
                list = new ArrayList<>();
                subtitlesByKey.put(key,list);
            }
            list.add(file);
        }
    }

    private void renderLessons() {
        lessonsWrap.removeAllViews();
        JSONArray files = course.optJSONArray("files");
        if (files == null) return;

        int lessonIndex = 0;
        for (int i=0;i<files.length();i++) {
            JSONObject file = files.optJSONObject(i);
            if (file == null || !"video".equals(file.optString("kind"))) continue;

            lessonIndex++;
            final JSONObject video = file;
            LinearLayout card = UiKit.card(this);
            LinearLayout.LayoutParams cardLp = UiKit.full(this);
            cardLp.setMargins(0,0,0,UiKit.dp(this,9));
            lessonsWrap.addView(card,cardLp);

            String rel = video.optString("relative_path");
            boolean done = getSharedPreferences("course_progress",MODE_PRIVATE)
                    .getBoolean(progressKey(rel) + "_done",false);

            LinearLayout lessonTop = new LinearLayout(this);
            lessonTop.setOrientation(LinearLayout.HORIZONTAL);
            lessonTop.setGravity(android.view.Gravity.CENTER_VERTICAL);
            card.addView(lessonTop,UiKit.full(this));

            TextView indexPill = UiKit.pill(
                    this,
                    done ? "✓" : String.valueOf(lessonIndex),
                    done ? UiKit.SUCCESS : UiKit.ACCENT,
                    done ? Color.argb(28,34,197,94) : Color.argb(24,22,112,255)
            );
            lessonTop.addView(indexPill,new LinearLayout.LayoutParams(UiKit.dp(this,34),UiKit.dp(this,30)));

            TextView name = UiKit.title(this,cleanName(video.optString("name")),15);
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0,-2,1f);
            nameLp.setMargins(UiKit.dp(this,10),0,0,0);
            lessonTop.addView(name,nameLp);

            TextView path = UiKit.body(this,rel,11);
            LinearLayout.LayoutParams pathLp = UiKit.full(this);
            pathLp.setMargins(0,UiKit.dp(this,3),0,UiKit.dp(this,8));
            card.addView(path,pathLp);

            Button play = UiKit.secondaryButton(this,done ? "↻  Replay lesson" : "▶  Play lesson");
            play.setOnClickListener(v -> playVideo(video));
            card.addView(play);
        }
    }

    private void playVideo(JSONObject video) {
        savePosition();
        currentVideo = video;

        String rel = video.optString("relative_path");
        String key = videoBase(rel);

        MediaItem.Builder builder = new MediaItem.Builder()
                .setUri(Uri.parse(video.optString("uri")));

        List<JSONObject> subtitleFiles = subtitlesByKey.get(key);
        if (subtitleFiles != null && !subtitleFiles.isEmpty()) {
            List<MediaItem.SubtitleConfiguration> configs = new ArrayList<>();

            for (JSONObject subtitle : subtitleFiles) {
                String name = subtitle.optString("name").toLowerCase();
                String language = name.contains(".ar.") || name.endsWith(".ar.srt") ? "ar" : "en";
                String label = "ar".equals(language) ? "Arabic" : "English";

                MediaItem.SubtitleConfiguration config =
                        new MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle.optString("uri")))
                                .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                                .setLanguage(language)
                                .setLabel(label)
                                .setSelectionFlags("ar".equals(language) ? C.SELECTION_FLAG_DEFAULT : 0)
                                .build();

                configs.add(config);
            }

            builder.setSubtitleConfigurations(configs);
        }

        player.setMediaItem(builder.build());
        player.prepare();

        long position = getSharedPreferences("course_progress",MODE_PRIVATE)
                .getLong(progressKey(rel),0);
        if (position > 0) player.seekTo(position);

        player.play();
        nowPlaying.setText(cleanName(video.optString("name")));
    }

    private void savePosition() {
        if (player == null || currentVideo == null) return;

        String rel = currentVideo.optString("relative_path");
        getSharedPreferences("course_progress",MODE_PRIVATE)
                .edit()
                .putLong(progressKey(rel),player.getCurrentPosition())
                .apply();
    }

    private String progressKey(String rel) {
        return jobId + "_" + rel.hashCode();
    }

    private String videoBase(String rel) {
        if (rel == null) return "";
        return rel.toLowerCase().replaceAll("\\.mp4$","");
    }

    private String subtitleBase(String rel) {
        if (rel == null) return "";
        String value = rel.toLowerCase();
        value = value.replaceAll("\\.(ar|en)\\.srt$","");
        value = value.replaceAll("\\.srt$","");
        return value;
    }

    private String cleanName(String name) {
        if (name == null) return "Lesson";
        return name.replaceAll("^\\d+@","")
                .replaceAll("\\.(mp4|srt)$","")
                .replace('_',' ')
                .replace('-',' ');
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
                .setTitle("Delete course?")
                .setMessage("This removes the downloaded course folder from the selected storage location and removes it from your Library.")
                .setNegativeButton("Keep",null)
                .setPositiveButton("Delete",(dialog,which) -> deleteCourse())
                .show();
    }

    private void deleteCourse() {
        savePosition();

        String tree = course.optString("destination_uri","");
        String slug = course.optString("slug","");

        new Thread(() -> {
            boolean removed = StorageOps.deleteCourse(this,tree,slug);

            if (removed) {
                AppStore.removeLibraryCourse(this,jobId);
            }

            runOnUiThread(() -> {
                if (removed) {
                    android.widget.Toast.makeText(this,"Course deleted.",android.widget.Toast.LENGTH_SHORT).show();
                    finish();
                } else {
                    android.widget.Toast.makeText(this,"Could not delete the course folder. Check storage access.",android.widget.Toast.LENGTH_LONG).show();
                }
            });
        },"DeleteCourse").start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        savePosition();
    }

    @Override
    protected void onDestroy() {
        savePosition();
        if (player != null) {
            player.release();
            player = null;
        }
        super.onDestroy();
    }
}

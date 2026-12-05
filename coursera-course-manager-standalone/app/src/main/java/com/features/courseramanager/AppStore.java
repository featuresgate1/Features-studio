package com.features.courseramanager;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class AppStore {
    private static final String PREFS = "course_manager_v3";
    private static final String JOBS = "jobs_json";
    private static final String LIBRARY = "library_json";
    private static final String ACTIVE = "active_job_id";

    private AppStore() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static JSONArray readArray(Context c, String key) {
        try {
            return new JSONArray(prefs(c).getString(key, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private static void writeArray(Context c, String key, JSONArray array) {
        prefs(c).edit().putString(key, array.toString()).apply();
    }

    public static synchronized String addJob(
            Context c,
            String title,
            String courseUrl,
            String destinationUri,
            String secondaryDestinationUri,
            JSONArray selectedModules,
            String subtitleMode,
            boolean fallbackArabic,
            boolean scanPdfs,
            long estimatedBytes
    ) {
        String id = UUID.randomUUID().toString();
        try {
            JSONObject job = new JSONObject();
            job.put("id", id);
            job.put("title", title == null || title.isEmpty() ? "Coursera course" : title);
            job.put("course_url", courseUrl);
            job.put("destination_uri", destinationUri);
            job.put("secondary_destination_uri", secondaryDestinationUri == null ? "" : secondaryDestinationUri);
            job.put("selected_modules", selectedModules == null ? new JSONArray() : selectedModules);
            job.put("subtitle_mode", subtitleMode);
            job.put("fallback_arabic", fallbackArabic);
            job.put("scan_pdfs", scanPdfs);
            job.put("estimated_bytes", estimatedBytes);
            job.put("state", "queued");
            job.put("progress", 0);
            job.put("status", "Queued");
            job.put("detail", "");
            job.put("created_at", System.currentTimeMillis());
            job.put("updated_at", System.currentTimeMillis());

            JSONArray jobs = readArray(c, JOBS);
            jobs.put(job);
            writeArray(c, JOBS, jobs);
        } catch (Exception ignored) {
        }
        return id;
    }

    public static synchronized List<JSONObject> jobs(Context c) {
        JSONArray a = readArray(c, JOBS);
        List<JSONObject> out = new ArrayList<>();
        for (int i = a.length() - 1; i >= 0; i--) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) out.add(o);
        }
        return out;
    }

    public static synchronized JSONObject getJob(Context c, String id) {
        if (id == null) return null;
        JSONArray a = readArray(c, JOBS);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && id.equals(o.optString("id"))) return o;
        }
        return null;
    }

    public static synchronized JSONObject nextQueued(Context c) {
        JSONArray a = readArray(c, JOBS);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && "queued".equals(o.optString("state"))) return o;
        }
        return null;
    }

    public static synchronized void updateJob(
            Context c,
            String id,
            String state,
            int progress,
            String status,
            String detail
    ) {
        JSONArray a = readArray(c, JOBS);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || !id.equals(o.optString("id"))) continue;
            try {
                if (state != null) o.put("state", state);
                if (progress >= 0) o.put("progress", progress);
                if (status != null) o.put("status", status);
                if (detail != null) o.put("detail", detail);
                o.put("updated_at", System.currentTimeMillis());
            } catch (Exception ignored) {
            }
            break;
        }
        writeArray(c, JOBS, a);
    }

    public static synchronized void removeJob(Context c, String id) {
        JSONArray old = readArray(c, JOBS);
        JSONArray fresh = new JSONArray();
        for (int i = 0; i < old.length(); i++) {
            JSONObject o = old.optJSONObject(i);
            if (o != null && !id.equals(o.optString("id"))) fresh.put(o);
        }
        writeArray(c, JOBS, fresh);
    }

    public static synchronized void setActiveJob(Context c, String id) {
        prefs(c).edit().putString(ACTIVE, id == null ? "" : id).apply();
    }

    public static synchronized String activeJobId(Context c) {
        return prefs(c).getString(ACTIVE, "");
    }

    public static synchronized void addLibraryCourse(
            Context c,
            JSONObject job,
            String slug,
            JSONArray files,
            int videoCount,
            int englishCount,
            int arabicCount,
            int pdfCount,
            long bytes
    ) {
        if (job == null) return;
        JSONArray library = readArray(c, LIBRARY);
        JSONArray fresh = new JSONArray();

        String jobId = job.optString("id");
        for (int i = 0; i < library.length(); i++) {
            JSONObject o = library.optJSONObject(i);
            if (o != null && !jobId.equals(o.optString("job_id"))) fresh.put(o);
        }

        try {
            JSONObject course = new JSONObject();
            course.put("job_id", jobId);
            course.put("title", job.optString("title", slug));
            course.put("slug", slug);
            course.put("course_url", job.optString("course_url"));
            course.put("destination_uri", job.optString("destination_uri"));
            course.put("files", files == null ? new JSONArray() : files);
            course.put("video_count", videoCount);
            course.put("english_count", englishCount);
            course.put("arabic_count", arabicCount);
            course.put("pdf_count", pdfCount);
            course.put("bytes", bytes);
            course.put("completed_at", System.currentTimeMillis());
            fresh.put(course);
        } catch (Exception ignored) {
        }

        writeArray(c, LIBRARY, fresh);
    }

    public static synchronized List<JSONObject> library(Context c) {
        JSONArray a = readArray(c, LIBRARY);
        List<JSONObject> out = new ArrayList<>();
        for (int i = a.length() - 1; i >= 0; i--) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) out.add(o);
        }
        return out;
    }

    public static synchronized JSONObject libraryCourse(Context c, String jobId) {
        JSONArray a = readArray(c, LIBRARY);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && jobId.equals(o.optString("job_id"))) return o;
        }
        return null;
    }

    public static synchronized void removeLibraryCourse(Context c,String jobId) {
        JSONArray old = readArray(c,LIBRARY);
        JSONArray fresh = new JSONArray();

        for (int i=0;i<old.length();i++) {
            JSONObject o = old.optJSONObject(i);
            if (o != null && !jobId.equals(o.optString("job_id"))) {
                fresh.put(o);
            }
        }

        writeArray(c,LIBRARY,fresh);
    }

    public static String formatBytes(long bytes) {
        if (bytes <= 0) return "Size unknown";
        double mb = bytes / 1048576.0;
        if (mb < 1024) return String.format("%.1f MB", mb);
        return String.format("%.2f GB", mb / 1024.0);
    }
}

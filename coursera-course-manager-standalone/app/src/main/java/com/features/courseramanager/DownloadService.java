package com.features.courseramanager;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.provider.DocumentsContract;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

public class DownloadService extends Service {
    public static final String ACTION_PROGRESS = "com.features.courseramanager.PROGRESS";
    public static final String ACTION_STOP = "com.features.courseramanager.STOP_DOWNLOAD";
    public static final String ACTION_PAUSE = "com.features.courseramanager.PAUSE_DOWNLOAD";
    public static final String ACTION_RESUME = "com.features.courseramanager.RESUME_DOWNLOAD";

    public static final String EXTRA_STATUS = "status";
    public static final String EXTRA_DETAIL = "detail";
    public static final String EXTRA_PERCENT = "percent";
    public static final String EXTRA_DONE = "done";
    public static final String EXTRA_SUCCESS = "success";
    public static final String EXTRA_PAUSED = "paused";
    public static final String EXTRA_SUMMARY = "summary";

    private static final String CHANNEL = "course_downloads";
    private static final int NOTIFICATION_ID = 41;

    private volatile boolean cancelRequested = false;
    private volatile boolean pauseRequested = false;
    private volatile int currentPercent = 0;
    private volatile Thread workerThread;
    private static volatile boolean serviceActive = false;
    private SharedPreferences prefs;

    private Uri destinationTree;
    private Uri courseTarget;

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        prefs = getSharedPreferences(LoginActivity.PREFS, MODE_PRIVATE);
    }

    public static boolean isRunning() {
        return serviceActive;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();

        if (ACTION_PAUSE.equals(action)) {
            if (workerThread != null && workerThread.isAlive()) {
                pauseRequested = true;
                cancelRequested = true;
                prefs.edit().putString("job_state", "pausing").apply();
                update(
                        currentPercent,
                        "Pausing download…",
                        "Your current partial file will be kept for Resume."
                );
            }
            return START_NOT_STICKY;
        }

        if (ACTION_STOP.equals(action)) {
            pauseRequested = false;
            cancelRequested = true;
            prefs.edit().putString("job_state", "stopping").apply();
            update(
                    currentPercent,
                    "Stopping download…",
                    "Completed files will stay saved."
            );
            return START_NOT_STICKY;
        }

        if (workerThread != null && workerThread.isAlive()) {
            return START_NOT_STICKY;
        }

        String courseUrl;
        String cookies;
        String destinationUri;
        int modules;
        boolean fallbackArabic;
        boolean scanPdfs;

        if (ACTION_RESUME.equals(action)) {
            courseUrl = prefs.getString("job_course_url", "");
            cookies = prefs.getString(LoginActivity.COOKIE_KEY, "");
            destinationUri = prefs.getString("job_destination_uri", "");
            modules = prefs.getInt("job_modules", 0);
            fallbackArabic = prefs.getBoolean("job_fallback_arabic", true);
            scanPdfs = prefs.getBoolean("job_scan_pdfs", true);

            if (courseUrl.isEmpty() || cookies.isEmpty() || destinationUri.isEmpty()) {
                return START_NOT_STICKY;
            }

            currentPercent = prefs.getInt("job_percent", 0);
        } else {
            if (intent == null) return START_NOT_STICKY;

            courseUrl = intent.getStringExtra("course_url");
            cookies = intent.getStringExtra("cookies");
            destinationUri = intent.getStringExtra("destination_uri");
            modules = intent.getIntExtra("modules", 0);
            fallbackArabic = intent.getBooleanExtra("fallback_arabic", true);
            scanPdfs = intent.getBooleanExtra("scan_pdfs", true);
            currentPercent = 0;

            if (courseUrl == null || cookies == null || destinationUri == null) {
                return START_NOT_STICKY;
            }

            saveJob(
                    courseUrl,
                    destinationUri,
                    modules,
                    fallbackArabic,
                    scanPdfs
            );
        }

        cancelRequested = false;
        pauseRequested = false;
        serviceActive = true;
        prefs.edit().putString("job_state", "running").apply();

        destinationTree = Uri.parse(destinationUri);

        startForeground(
                NOTIFICATION_ID,
                buildNotification("Preparing course…", currentPercent, false)
        );

        final String finalCourseUrl = courseUrl;
        final String finalCookies = cookies;
        final int finalModules = modules;
        final boolean finalFallbackArabic = fallbackArabic;
        final boolean finalScanPdfs = scanPdfs;

        workerThread = new Thread(() -> runTask(
                finalCourseUrl,
                finalCookies,
                finalModules,
                finalFallbackArabic,
                finalScanPdfs
        ), "CourseDownloadWorker");
        workerThread.start();

        return START_NOT_STICKY;
    }

    private void saveJob(
            String courseUrl,
            String destinationUri,
            int modules,
            boolean fallbackArabic,
            boolean scanPdfs
    ) {
        prefs.edit()
                .putString("job_course_url", courseUrl)
                .putString("job_destination_uri", destinationUri)
                .putInt("job_modules", modules)
                .putBoolean("job_fallback_arabic", fallbackArabic)
                .putBoolean("job_scan_pdfs", scanPdfs)
                .putInt("job_percent", 0)
                .putString("job_status", "Preparing course…")
                .putString("job_detail", "")
                .putString("job_state", "running")
                .apply();
    }

    private String slugFrom(String courseUrl) {
        String value = courseUrl == null ? "" : courseUrl.trim();

        int marker = value.indexOf("/learn/");
        if (marker >= 0) {
            String rest = value.substring(marker + 7);

            int slash = rest.indexOf('/');
            if (slash >= 0) rest = rest.substring(0, slash);

            int question = rest.indexOf('?');
            if (question >= 0) rest = rest.substring(0, question);

            int hash = rest.indexOf('#');
            if (hash >= 0) rest = rest.substring(0, hash);

            if (!rest.isEmpty()) return rest;
        }

        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }

        int slash = value.lastIndexOf('/');
        return slash >= 0 ? value.substring(slash + 1) : value;
    }

    private void deletePartialFiles(File root) {
        if (root == null || !root.exists()) return;

        if (root.isDirectory()) {
            File[] children = root.listFiles();
            if (children != null) {
                for (File child : children) {
                    deletePartialFiles(child);
                }
            }
        } else if (root.getName().endsWith(".part")) {
            root.delete();
        }
    }

    public class ProgressCallback {
        public boolean isCancelled() {
            return cancelRequested;
        }

        public void onCourseReady(String slug) throws Exception {
            checkCancelled();

            Uri root = rootDocumentUri(destinationTree);
            Uri coursera = ensureDirectory(destinationTree, root, "Coursera");
            courseTarget = ensureDirectory(destinationTree, coursera, slug);
        }

        public void onProgress(int percent, String status, String detail) {
            if (cancelRequested) return;
            update(percent, status, detail);
        }

        public void onFileComplete(String absolutePath, String relativePath) throws Exception {
            checkCancelled();

            if (courseTarget == null) {
                throw new IllegalStateException("Destination folder is not ready.");
            }

            File source = new File(absolutePath);
            if (!source.exists() || !source.isFile()) return;

            Uri parent = courseTarget;
            String[] parts = relativePath.replace("\\", "/").split("/");

            for (int i = 0; i < parts.length - 1; i++) {
                if (parts[i].isEmpty() || ".cache".equals(parts[i])) continue;
                parent = ensureDirectory(destinationTree, parent, parts[i]);
            }

            copyFile(source, destinationTree, parent);
        }
    }

    private void runTask(
            String courseUrl,
            String cookies,
            int modules,
            boolean fallbackArabic,
            boolean scanPdfs
    ) {
        File courseDir = null;

        try {
            update(
                    Math.max(0, currentPercent),
                    currentPercent > 0 ? "Resuming course…" : "Preparing course…",
                    currentPercent > 0
                            ? "Checking completed and partial files."
                            : "Starting download engine"
            );

            File engine = getExternalFilesDir("engine");
            if (engine == null) {
                throw new IllegalStateException("App storage is unavailable.");
            }

            courseDir = new File(
                    new File(engine, "courses"),
                    slugFrom(courseUrl)
            );

            Python py = Python.getInstance();
            PyObject backend = py.getModule("backend");
            ProgressCallback callback = new ProgressCallback();

            PyObject resultObject = backend.callAttr(
                    "run_download",
                    courseUrl,
                    modules,
                    cookies,
                    engine.getAbsolutePath(),
                    callback,
                    fallbackArabic,
                    scanPdfs
            );

            checkCancelled();

            JSONObject result = new JSONObject(resultObject.toString());
            courseDir = new File(result.getString("course_dir"));

            update(95, "Finalizing files…", "Checking course folder");
            syncDirectory(courseDir, courseTarget);

            checkCancelled();

            String summary =
                    result.optInt("videos") + " videos · " +
                    result.optInt("english_srt") + " EN · " +
                    result.optInt("arabic_srt") + " AR · " +
                    result.optInt("pdfs") + " PDFs";

            if (courseDir.exists()) {
                deleteRecursively(courseDir);
            }

            prefs.edit()
                    .putString("job_state", "complete")
                    .putInt("job_percent", 100)
                    .putString("job_status", "Download complete")
                    .putString("job_detail", summary)
                    .apply();

            complete(true, false, "Download complete", summary, 100);

        } catch (Exception e) {
            if (cancelRequested && pauseRequested) {
                prefs.edit()
                        .putString("job_state", "paused")
                        .putInt("job_percent", currentPercent)
                        .putString("job_status", "Download paused")
                        .putString(
                                "job_detail",
                                "Tap Resume to continue from the saved partial file."
                        )
                        .apply();

                complete(
                        false,
                        true,
                        "Download paused",
                        "Tap Resume to continue from " + currentPercent + "%.",
                        currentPercent
                );

            } else if (cancelRequested) {
                deletePartialFiles(courseDir);

                prefs.edit()
                        .putString("job_state", "stopped")
                        .putInt("job_percent", currentPercent)
                        .putString("job_status", "Download stopped")
                        .putString(
                                "job_detail",
                                "Completed files remain saved."
                        )
                        .apply();

                complete(
                        false,
                        false,
                        "Download stopped",
                        "Completed files already saved will remain.",
                        currentPercent
                );

            } else {
                String message = e.getMessage();
                if (message == null || message.trim().isEmpty()) {
                    message = e.getClass().getSimpleName();
                }

                prefs.edit()
                        .putString("job_state", "failed")
                        .putInt("job_percent", currentPercent)
                        .putString("job_status", "Download failed")
                        .putString("job_detail", message)
                        .apply();

                complete(
                        false,
                        false,
                        "Download failed",
                        message,
                        currentPercent
                );
            }

        } finally {
            serviceActive = false;
            stopForeground(false);
            workerThread = null;
            stopSelf();
        }
    }

    private void checkCancelled() throws DownloadStoppedException {
        if (cancelRequested) {
            throw new DownloadStoppedException();
        }
    }

    private void update(int percent, String status, String detail) {
        currentPercent = Math.max(0, Math.min(100, percent));

        String state = prefs.getString("job_state", "running");
        if (!"pausing".equals(state) && !"stopping".equals(state)) {
            state = "running";
        }

        prefs.edit()
                .putString("job_state", state)
                .putInt("job_percent", currentPercent)
                .putString("job_status", status)
                .putString("job_detail", detail == null ? "" : detail)
                .apply();

        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.notify(
                NOTIFICATION_ID,
                buildNotification(status, currentPercent, false)
        );

        Intent i = new Intent(ACTION_PROGRESS);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_STATUS, status);
        i.putExtra(EXTRA_DETAIL, detail);
        i.putExtra(EXTRA_PERCENT, currentPercent);
        i.putExtra(EXTRA_DONE, false);
        i.putExtra(EXTRA_PAUSED, false);
        sendBroadcast(i);
    }

    private void complete(
            boolean success,
            boolean paused,
            String status,
            String summary,
            int percent
    ) {
        currentPercent = Math.max(0, Math.min(100, percent));

        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.notify(
                NOTIFICATION_ID,
                buildNotification(status + " · " + summary, currentPercent, true)
        );

        Intent i = new Intent(ACTION_PROGRESS);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_STATUS, status);
        i.putExtra(EXTRA_DETAIL, summary);
        i.putExtra(EXTRA_PERCENT, currentPercent);
        i.putExtra(EXTRA_DONE, !paused);
        i.putExtra(EXTRA_PAUSED, paused);
        i.putExtra(EXTRA_SUCCESS, success);
        i.putExtra(EXTRA_SUMMARY, summary);
        sendBroadcast(i);
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL,
                    "Course downloads",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Progress for active course downloads");
            getSystemService(NotificationManager.class)
                    .createNotificationChannel(channel);
        }
    }

    private Notification buildNotification(
            String text,
            int percent,
            boolean done
    ) {
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);

        builder.setContentTitle(
                        done
                                ? "Course Manager"
                                : "Course Manager · " + percent + "%"
                )
                .setContentText(text)
                .setSmallIcon(
                        done
                                ? android.R.drawable.stat_sys_download_done
                                : android.R.drawable.stat_sys_download
                )
                .setOngoing(!done)
                .setOnlyAlertOnce(true);

        if (!done) {
            builder.setProgress(100, percent, false);

            int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) {
                pendingFlags |= PendingIntent.FLAG_IMMUTABLE;
            }

            Intent pause = new Intent(this, DownloadService.class);
            pause.setAction(ACTION_PAUSE);
            PendingIntent pauseIntent = PendingIntent.getService(
                    this,
                    76,
                    pause,
                    pendingFlags
            );

            Intent stop = new Intent(this, DownloadService.class);
            stop.setAction(ACTION_STOP);
            PendingIntent stopIntent = PendingIntent.getService(
                    this,
                    77,
                    stop,
                    pendingFlags
            );

            builder.addAction(
                    android.R.drawable.ic_media_pause,
                    "Pause",
                    pauseIntent
            );

            builder.addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "Stop",
                    stopIntent
            );
        }

        return builder.build();
    }

    private Uri rootDocumentUri(Uri treeUri) {
        return DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri)
        );
    }

    private Uri ensureDirectory(
            Uri treeUri,
            Uri parent,
            String name
    ) throws Exception {
        ChildInfo existing = findChild(treeUri, parent, name, true);
        if (existing != null) return existing.uri;

        Uri created = DocumentsContract.createDocument(
                getContentResolver(),
                parent,
                DocumentsContract.Document.MIME_TYPE_DIR,
                name
        );

        if (created == null) {
            throw new IllegalStateException("Could not create folder " + name);
        }

        return created;
    }

    private ChildInfo findChild(
            Uri treeUri,
            Uri parent,
            String name,
            boolean directory
    ) {
        ContentResolver resolver = getContentResolver();
        String parentId = DocumentsContract.getDocumentId(parent);
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                parentId
        );

        String[] projection = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
        };

        try (Cursor cursor = resolver.query(
                children,
                projection,
                null,
                null,
                null
        )) {
            if (cursor == null) return null;

            while (cursor.moveToNext()) {
                String id = cursor.getString(0);
                String display = cursor.getString(1);
                String mime = cursor.getString(2);
                long size = cursor.isNull(3) ? -1 : cursor.getLong(3);

                boolean isDir =
                        DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);

                if (name.equals(display) && isDir == directory) {
                    Uri uri = DocumentsContract.buildDocumentUriUsingTree(
                            treeUri,
                            id
                    );
                    return new ChildInfo(uri, size);
                }
            }
        } catch (Exception ignored) {
        }

        return null;
    }

    private void syncDirectory(File source, Uri targetDir) throws Exception {
        if (source == null || !source.exists() || targetDir == null) return;

        List<File> files = new ArrayList<>();
        collectFiles(source, files);

        int total = Math.max(1, files.size());

        for (int i = 0; i < files.size(); i++) {
            checkCancelled();

            File file = files.get(i);
            String relative = source.toURI()
                    .relativize(file.toURI())
                    .getPath();

            Uri parent = targetDir;
            String[] parts = relative.split("/");

            for (int p = 0; p < parts.length - 1; p++) {
                if (parts[p].isEmpty() || ".cache".equals(parts[p])) continue;
                parent = ensureDirectory(destinationTree, parent, parts[p]);
            }

            copyFile(file, destinationTree, parent);

            int percent = 95 + (int) (((i + 1) / (double) total) * 5);
            update(
                    Math.min(99, percent),
                    "Finalizing files…",
                    (i + 1) + "/" + total + " files checked"
            );
        }
    }

    private void collectFiles(File source, List<File> files) {
        File[] children = source.listFiles();
        if (children == null) return;

        for (File child : children) {
            if (".cache".equals(child.getName())) continue;

            if (child.isDirectory()) {
                collectFiles(child, files);
            } else if (!child.getName().endsWith(".part")) {
                files.add(child);
            }
        }
    }

    private void copyFile(
            File source,
            Uri treeUri,
            Uri targetDir
    ) throws Exception {
        checkCancelled();

        ContentResolver resolver = getContentResolver();
        ChildInfo existing = findChild(
                treeUri,
                targetDir,
                source.getName(),
                false
        );

        if (existing != null && existing.size == source.length()) {
            return;
        }

        if (existing != null) {
            try {
                DocumentsContract.deleteDocument(resolver, existing.uri);
            } catch (Exception ignored) {
            }
        }

        Uri target = DocumentsContract.createDocument(
                resolver,
                targetDir,
                mimeFor(source.getName()),
                source.getName()
        );

        if (target == null) {
            throw new IllegalStateException(
                    "Could not create " + source.getName()
            );
        }

        try (
                FileInputStream in = new FileInputStream(source);
                OutputStream out = resolver.openOutputStream(target, "w")
        ) {
            if (out == null) {
                throw new IllegalStateException("Could not open output stream.");
            }

            byte[] buffer = new byte[256 * 1024];
            int count;

            while ((count = in.read(buffer)) != -1) {
                checkCancelled();
                out.write(buffer, 0, count);
            }

            out.flush();
        }
    }

    private String mimeFor(String name) {
        String lower = name.toLowerCase();
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".srt")) return "application/x-subrip";
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html";
        if (lower.endsWith(".txt") || lower.endsWith(".m3u")) return "text/plain";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".png")) return "image/png";
        return "application/octet-stream";
    }

    private void deleteRecursively(File file) {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        file.delete();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private static class ChildInfo {
        final Uri uri;
        final long size;

        ChildInfo(Uri uri, long size) {
            this.uri = uri;
            this.size = size;
        }
    }

    private static class DownloadStoppedException extends Exception {
    }
}

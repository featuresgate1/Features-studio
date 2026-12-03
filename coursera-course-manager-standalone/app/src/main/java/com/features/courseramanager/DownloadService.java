package com.features.courseramanager;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.IBinder;
import android.provider.DocumentsContract;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;

public class DownloadService extends Service {
    public static final String ACTION_PROGRESS = "com.features.courseramanager.PROGRESS";
    public static final String EXTRA_STATUS = "status";
    public static final String EXTRA_DONE = "done";
    public static final String EXTRA_SUCCESS = "success";
    public static final String EXTRA_SUMMARY = "summary";

    private static final String CHANNEL = "course_downloads";
    private static final int NOTIFICATION_ID = 41;

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String courseUrl = intent.getStringExtra("course_url");
        String cookies = intent.getStringExtra("cookies");
        String destinationUri = intent.getStringExtra("destination_uri");
        int modules = intent.getIntExtra("modules", 0);
        boolean fallbackArabic = intent.getBooleanExtra("fallback_arabic", true);
        boolean scanPdfs = intent.getBooleanExtra("scan_pdfs", true);

        startForeground(
                NOTIFICATION_ID,
                buildNotification("Preparing course…", false)
        );

        new Thread(() -> runTask(
                courseUrl,
                cookies,
                destinationUri,
                modules,
                fallbackArabic,
                scanPdfs
        )).start();

        return START_NOT_STICKY;
    }

    private void runTask(
            String courseUrl,
            String cookies,
            String destinationUri,
            int modules,
            boolean fallbackArabic,
            boolean scanPdfs
    ) {
        File courseDir = null;
        try {
            update("Connecting to Coursera…");

            File engine = getExternalFilesDir("engine");
            if (engine == null) throw new IllegalStateException("App storage is unavailable.");

            update("Downloading videos, readings and subtitles…");

            Python py = Python.getInstance();
            PyObject backend = py.getModule("backend");
            PyObject resultObject = backend.callAttr(
                    "run_download",
                    courseUrl,
                    modules,
                    cookies,
                    engine.getAbsolutePath(),
                    fallbackArabic,
                    scanPdfs
            );

            JSONObject result = new JSONObject(resultObject.toString());
            String slug = result.getString("slug");
            courseDir = new File(result.getString("course_dir"));

            update("Saving course to your selected folder…");

            Uri tree = Uri.parse(destinationUri);
            Uri root = rootDocumentUri(tree);
            Uri coursera = ensureDirectory(tree, root, "Coursera");
            Uri courseTarget = ensureDirectory(tree, coursera, slug);
            copyDirectory(courseDir, tree, courseTarget);

            String summary =
                    result.optInt("videos") + " videos · " +
                    result.optInt("english_srt") + " EN · " +
                    result.optInt("arabic_srt") + " AR · " +
                    result.optInt("pdfs") + " PDFs";

            if (courseDir.exists()) deleteRecursively(courseDir);

            complete(true, "Download complete", summary);

        } catch (Exception e) {
            String message = e.getMessage();
            if (message == null || message.trim().isEmpty()) {
                message = e.getClass().getSimpleName();
            }
            complete(false, "Download failed", message);
        } finally {
            stopForeground(false);
            stopSelf();
        }
    }

    private void update(String status) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.notify(NOTIFICATION_ID, buildNotification(status, false));

        Intent i = new Intent(ACTION_PROGRESS);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_STATUS, status);
        i.putExtra(EXTRA_DONE, false);
        sendBroadcast(i);
    }

    private void complete(boolean success, String status, String summary) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.notify(NOTIFICATION_ID, buildNotification(
                success ? status + " · " + summary : status + " · " + summary,
                true
        ));

        Intent i = new Intent(ACTION_PROGRESS);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_STATUS, status);
        i.putExtra(EXTRA_DONE, true);
        i.putExtra(EXTRA_SUCCESS, success);
        i.putExtra(EXTRA_SUMMARY, summary);
        sendBroadcast(i);
    }

    private void createChannel() {
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL,
                    "Course downloads",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Progress for active course downloads");
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }

    private Notification buildNotification(String text, boolean done) {
        Notification.Builder builder = android.os.Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);

        builder.setContentTitle("Course Manager")
                .setContentText(text)
                .setSmallIcon(done
                        ? android.R.drawable.stat_sys_download_done
                        : android.R.drawable.stat_sys_download)
                .setOngoing(!done)
                .setOnlyAlertOnce(true);

        if (!done) builder.setProgress(0, 0, true);
        return builder.build();
    }

    private Uri rootDocumentUri(Uri treeUri) {
        return DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri)
        );
    }

    private Uri ensureDirectory(Uri treeUri, Uri parent, String name) throws Exception {
        Uri existing = findChild(treeUri, parent, name, true);
        if (existing != null) return existing;

        Uri created = DocumentsContract.createDocument(
                getContentResolver(),
                parent,
                DocumentsContract.Document.MIME_TYPE_DIR,
                name
        );
        if (created == null) throw new IllegalStateException("Could not create folder " + name);
        return created;
    }

    private Uri findChild(Uri treeUri, Uri parent, String name, boolean directory) {
        ContentResolver resolver = getContentResolver();
        String parentId = DocumentsContract.getDocumentId(parent);
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId);

        String[] projection = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };

        try (Cursor cursor = resolver.query(children, projection, null, null, null)) {
            if (cursor == null) return null;
            while (cursor.moveToNext()) {
                String id = cursor.getString(0);
                String display = cursor.getString(1);
                String mime = cursor.getString(2);
                boolean isDir = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                if (name.equals(display) && isDir == directory) {
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri, id);
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void copyDirectory(File source, Uri treeUri, Uri targetDir) throws Exception {
        File[] children = source.listFiles();
        if (children == null) return;

        for (File child : children) {
            if (child.getName().equals(".cache")) continue;

            if (child.isDirectory()) {
                Uri next = ensureDirectory(treeUri, targetDir, child.getName());
                copyDirectory(child, treeUri, next);
            } else {
                copyFile(child, treeUri, targetDir);
            }
        }
    }

    private void copyFile(File source, Uri treeUri, Uri targetDir) throws Exception {
        ContentResolver resolver = getContentResolver();
        Uri existing = findChild(treeUri, targetDir, source.getName(), false);
        if (existing != null) {
            try {
                DocumentsContract.deleteDocument(resolver, existing);
            } catch (Exception ignored) {
            }
        }

        Uri target = DocumentsContract.createDocument(
                resolver,
                targetDir,
                mimeFor(source.getName()),
                source.getName()
        );
        if (target == null) throw new IllegalStateException("Could not create " + source.getName());

        try (
                FileInputStream in = new FileInputStream(source);
                OutputStream out = resolver.openOutputStream(target, "w")
        ) {
            if (out == null) throw new IllegalStateException("Could not open output stream.");
            byte[] buffer = new byte[1024 * 256];
            int count;
            while ((count = in.read(buffer)) != -1) {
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
                for (File child : children) deleteRecursively(child);
            }
        }
        file.delete();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}

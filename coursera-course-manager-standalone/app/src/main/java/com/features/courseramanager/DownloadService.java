package com.features.courseramanager;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.provider.DocumentsContract;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.Set;

public class DownloadService extends Service {
    public static final String ACTION_PROCESS_QUEUE = "com.features.courseramanager.PROCESS_QUEUE";
    public static final String ACTION_PAUSE_JOB = "com.features.courseramanager.PAUSE_JOB";
    public static final String ACTION_CANCEL_JOB = "com.features.courseramanager.CANCEL_JOB";
    public static final String ACTION_RESUME_JOB = "com.features.courseramanager.RESUME_JOB";
    public static final String ACTION_PROGRESS = "com.features.courseramanager.V3_PROGRESS";

    public static final String EXTRA_JOB_ID = "job_id";
    public static final String EXTRA_STATUS = "status";
    public static final String EXTRA_DETAIL = "detail";
    public static final String EXTRA_PERCENT = "percent";
    public static final String EXTRA_STATE = "state";

    private static final String CHANNEL = "course_downloads_v3";
    private static final int NOTIFICATION_ID = 3041;

    private static volatile boolean serviceActive = false;

    private volatile boolean cancelRequested = false;
    private volatile boolean pauseRequested = false;
    private volatile String currentJobId = "";
    private volatile Thread worker;

    private JSONObject currentJob;
    private Uri destinationTree;
    private Uri courseTarget;
    private File currentCourseDir;
    private JSONArray currentFiles = new JSONArray();
    private final Set<String> exported = new HashSet<>();

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
    }

    public static boolean isRunning() {
        return serviceActive;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_PROCESS_QUEUE : intent.getAction();
        String jobId = intent == null ? "" : intent.getStringExtra(EXTRA_JOB_ID);

        if (ACTION_PAUSE_JOB.equals(action)) {
            if (jobId != null && jobId.equals(currentJobId)) {
                pauseRequested = true;
                cancelRequested = true;
                AppStore.updateJob(this,jobId,"pausing",-1,"Pausing…","The partial file will be kept for Resume.");
            }
            return START_NOT_STICKY;
        }

        if (ACTION_CANCEL_JOB.equals(action)) {
            if (jobId != null && jobId.equals(currentJobId)) {
                pauseRequested = false;
                cancelRequested = true;
                AppStore.updateJob(this,jobId,"cancelling",-1,"Cancelling…","Completed files will remain saved.");
            } else if (jobId != null && !jobId.isEmpty()) {
                AppStore.updateJob(this,jobId,"cancelled",-1,"Cancelled","Removed from the queue.");
            }
            broadcast(jobId,0,"cancelled","Cancelled","");
            return START_NOT_STICKY;
        }

        if (ACTION_RESUME_JOB.equals(action)) {
            if (jobId != null && !jobId.isEmpty()) {
                JSONObject job = AppStore.getJob(this,jobId);
                if (job != null) {
                    AppStore.updateJob(this,jobId,"queued",job.optInt("progress",0),"Queued to resume","Saved files and partial data will be reused.");
                }
            }
        }

        if (worker != null && worker.isAlive()) return START_NOT_STICKY;

        startForeground(NOTIFICATION_ID,buildNotification("Course Manager","Preparing download queue",0,false,""));

        serviceActive = true;
        worker = new Thread(this::processQueue,"CourseQueueWorker");
        worker.start();
        return START_NOT_STICKY;
    }

    private void processQueue() {
        try {
            while (true) {
                JSONObject job = AppStore.nextQueued(this);
                if (job == null) break;

                currentJob = job;
                currentJobId = job.optString("id");
                AppStore.setActiveJob(this,currentJobId);
                cancelRequested = false;
                pauseRequested = false;
                exported.clear();
                currentFiles = new JSONArray();

                boolean continueQueue = runJob(job);
                if (!continueQueue) break;
            }
        } finally {
            serviceActive = false;
            currentJobId = "";
            currentJob = null;
            AppStore.setActiveJob(this,"");
            stopForeground(false);
            stopSelf();
        }
    }

    private boolean runJob(JSONObject job) {
        String id = job.optString("id");
        String url = job.optString("course_url");
        String destination = job.optString("destination_uri");
        String secondaryDestination = job.optString("secondary_destination_uri","");
        JSONArray selectedModules = job.optJSONArray("selected_modules");
        String subtitleMode = job.optString("subtitle_mode","both");
        boolean fallbackArabic = job.optBoolean("fallback_arabic",true);
        boolean scanPdfs = job.optBoolean("scan_pdfs",true);

        try {
            String cookies = getSharedPreferences(LoginActivity.PREFS,MODE_PRIVATE)
                    .getString(LoginActivity.COOKIE_KEY,"");
            if (cookies == null || !cookies.contains("\tCAUTH\t")) {
                throw new IllegalStateException("Coursera session expired. Reconnect your account and Resume.");
            }

            destinationTree = Uri.parse(destination);
            Uri root = rootDocumentUri(destinationTree);
            Uri coursera = ensureDirectory(destinationTree,root,"Course Manager");

            File engine = getExternalFilesDir("engine");
            if (engine == null) throw new IllegalStateException("App storage unavailable.");

            AppStore.updateJob(this,id,"running",job.optInt("progress",0),"Preparing course…","Connecting to Coursera.");
            broadcastJob(job);

            Python py = Python.getInstance();
            PyObject backend = py.getModule("backend");
            ProgressCallback callback = new ProgressCallback();

            PyObject resultObject = backend.callAttr(
                    "run_download",
                    url,
                    selectedModules == null ? "[]" : selectedModules.toString(),
                    cookies,
                    engine.getAbsolutePath(),
                    callback,
                    subtitleMode,
                    fallbackArabic,
                    scanPdfs
            );

            checkCancelled();

            JSONObject result = new JSONObject(resultObject.toString());
            String slug = result.getString("slug");
            currentCourseDir = new File(result.getString("course_dir"));

            if (courseTarget == null) {
                courseTarget = ensureDirectory(destinationTree,coursera,slug);
            }

            updateProgress(97,"Finalizing…","Saving remaining course files.");
            syncDirectory(currentCourseDir,courseTarget);
            checkCancelled();

            if (secondaryDestination != null &&
                    !secondaryDestination.isEmpty() &&
                    !secondaryDestination.equals(destination)) {
                updateProgress(98,"Copying to second destination…","Creating your additional Drive/device copy.");

                Uri secondaryTree = Uri.parse(secondaryDestination);
                Uri secondaryRoot = rootDocumentUri(secondaryTree);
                Uri secondaryManager = ensureDirectory(secondaryTree,secondaryRoot,"Course Manager");

                String finalSlug = result.getString("slug");
                Uri secondaryCourse = ensureDirectory(secondaryTree,secondaryManager,finalSlug);

                syncDirectoryToTree(currentCourseDir,secondaryTree,secondaryCourse);
                checkCancelled();
            }

            long bytes = folderBytes(currentCourseDir);
            String summary =
                    result.optInt("videos") + " videos · " +
                    result.optInt("english_srt") + " EN · " +
                    result.optInt("arabic_srt") + " AR · " +
                    result.optInt("pdfs") + " PDFs";

            AppStore.addLibraryCourse(
                    this,
                    job,
                    slug,
                    currentFiles,
                    result.optInt("videos"),
                    result.optInt("english_srt"),
                    result.optInt("arabic_srt"),
                    result.optInt("pdfs"),
                    bytes
            );

            AppStore.updateJob(this,id,"completed",100,"Completed",summary);
            broadcast(id,100,"completed","Completed",summary);
            notifyState("Completed · " + job.optString("title"),summary,100,true,id);

            deleteRecursively(currentCourseDir);
            currentCourseDir = null;
            courseTarget = null;
            return true;

        } catch (Exception e) {
            if (cancelRequested && pauseRequested) {
                int p = job.optInt("progress",0);
                JSONObject fresh = AppStore.getJob(this,id);
                if (fresh != null) p = fresh.optInt("progress",p);

                AppStore.updateJob(this,id,"paused",p,"Paused","Tap Resume to continue from saved files and partial data.");
                broadcast(id,p,"paused","Paused","Tap Resume to continue.");
                notifyState("Paused · " + job.optString("title"),"Tap Resume to continue",p,true,id);
                return false;
            }

            if (cancelRequested) {
                if (currentCourseDir != null) deleteRecursively(currentCourseDir);
                AppStore.updateJob(this,id,"cancelled",-1,"Cancelled","Completed exported files remain saved.");
                broadcast(id,job.optInt("progress",0),"cancelled","Cancelled","Completed files remain saved.");
                notifyState("Cancelled · " + job.optString("title"),"Completed files remain saved",job.optInt("progress",0),true,id);
                return true;
            }

            String message = e.getMessage();
            if (message == null || message.trim().isEmpty()) message = e.getClass().getSimpleName();
            JSONObject fresh = AppStore.getJob(this,id);
            int p = fresh == null ? 0 : fresh.optInt("progress",0);
            AppStore.updateJob(this,id,"failed",p,"Failed",message);
            broadcast(id,p,"failed","Failed",message);
            notifyState("Failed · " + job.optString("title"),message,p,true,id);
            return true;
        }
    }

    public class ProgressCallback {
        public void onCourseReady(String slug) throws Exception {
            checkCancelled();

            Uri root = rootDocumentUri(destinationTree);
            Uri coursera = ensureDirectory(destinationTree,root,"Course Manager");
            courseTarget = ensureDirectory(destinationTree,coursera,slug);

            File engine = getExternalFilesDir("engine");
            currentCourseDir = engine == null ? null : new File(new File(engine,"courses"),slug);
        }

        public boolean isCancelled() {
            return cancelRequested;
        }

        public void onProgress(int percent,String status,String detail) throws Exception {
            checkCancelled();
            updateProgress(percent,status,detail);
        }

        public void onFileComplete(String sourcePath,String relativePath) throws Exception {
            checkCancelled();
            if (currentCourseDir == null || courseTarget == null) return;

            File source = new File(sourcePath);
            if (!source.exists()) return;

            Uri target = copyRelative(source,currentCourseDir,destinationTree,courseTarget);
            if (target != null) {
                exported.add(source.getCanonicalPath());
                String lower = source.getName().toLowerCase();
                if (lower.endsWith(".mp4") || lower.endsWith(".srt")) {
                    JSONObject file = new JSONObject();
                    file.put("name",source.getName());
                    file.put("relative_path",relativePath);
                    file.put("uri",target.toString());
                    file.put("kind",lower.endsWith(".mp4") ? "video" : "subtitle");
                    currentFiles.put(file);
                }
            }
        }
    }

    private void updateProgress(int percent,String status,String detail) {
        int safe = Math.max(0,Math.min(100,percent));
        if (currentJobId != null && !currentJobId.isEmpty()) {
            AppStore.updateJob(this,currentJobId,"running",safe,status,detail);
            broadcast(currentJobId,safe,"running",status,detail);
            String title = currentJob == null ? "Course Manager" : currentJob.optString("title","Course Manager");
            notifyState(title,status + (detail==null || detail.isEmpty() ? "" : " · " + detail),safe,false,currentJobId);
        }
    }

    private void broadcastJob(JSONObject job) {
        broadcast(
                job.optString("id"),
                job.optInt("progress",0),
                job.optString("state","queued"),
                job.optString("status",""),
                job.optString("detail","")
        );
    }

    private void broadcast(String id,int percent,String state,String status,String detail) {
        Intent i = new Intent(ACTION_PROGRESS);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_JOB_ID,id);
        i.putExtra(EXTRA_PERCENT,percent);
        i.putExtra(EXTRA_STATE,state);
        i.putExtra(EXTRA_STATUS,status);
        i.putExtra(EXTRA_DETAIL,detail);
        sendBroadcast(i);
    }

    private void checkCancelled() throws Exception {
        if (cancelRequested) throw new Exception("__CANCELLED__");
    }

    private void notifyState(String title,String text,int percent,boolean done,String jobId) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.notify(NOTIFICATION_ID,buildNotification(title,text,percent,done,jobId));
    }

    private Notification buildNotification(String title,String text,int percent,boolean done,String jobId) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this,CHANNEL)
                : new Notification.Builder(this);

        b.setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(done ? android.R.drawable.stat_sys_download_done : android.R.drawable.stat_sys_download)
                .setOnlyAlertOnce(true)
                .setOngoing(!done);

        if (!done) {
            b.setProgress(100,percent,false);

            int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) pendingFlags |= PendingIntent.FLAG_IMMUTABLE;

            Intent pause = new Intent(this,DownloadService.class);
            pause.setAction(ACTION_PAUSE_JOB);
            pause.putExtra(EXTRA_JOB_ID,jobId);
            PendingIntent pausePi = PendingIntent.getService(this,1001,pause,pendingFlags);

            Intent cancel = new Intent(this,DownloadService.class);
            cancel.setAction(ACTION_CANCEL_JOB);
            cancel.putExtra(EXTRA_JOB_ID,jobId);
            PendingIntent cancelPi = PendingIntent.getService(this,1002,cancel,pendingFlags);

            b.addAction(android.R.drawable.ic_media_pause,"Pause",pausePi);
            b.addAction(android.R.drawable.ic_menu_close_clear_cancel,"Cancel",cancelPi);
        }
        return b.build();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel c = new NotificationChannel(
                    CHANNEL,
                    "Course downloads",
                    NotificationManager.IMPORTANCE_LOW
            );
            c.setDescription("Course Manager download progress");
            getSystemService(NotificationManager.class).createNotificationChannel(c);
        }
    }

    private Uri rootDocumentUri(Uri treeUri) {
        return DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri)
        );
    }

    private Uri ensureDirectory(Uri treeUri,Uri parent,String name) throws Exception {
        Uri existing = findChild(treeUri,parent,name,true);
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

    private Uri findChild(Uri treeUri,Uri parent,String name,boolean directory) {
        String parentId = DocumentsContract.getDocumentId(parent);
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri,parentId);
        String[] projection = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };

        try (Cursor cursor = getContentResolver().query(children,projection,null,null,null)) {
            if (cursor == null) return null;
            while (cursor.moveToNext()) {
                String id = cursor.getString(0);
                String display = cursor.getString(1);
                String mime = cursor.getString(2);
                boolean dir = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                if (name.equals(display) && dir == directory) {
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri,id);
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private Uri copyRelative(File source,File courseDir,Uri treeUri,Uri courseTarget) throws Exception {
        String base = courseDir.getCanonicalPath();
        String full = source.getCanonicalPath();
        if (!full.startsWith(base)) return null;

        String relative = full.equals(base) ? source.getName() : full.substring(base.length()+1);
        String[] parts = relative.split(java.util.regex.Pattern.quote(File.separator));

        Uri parent = courseTarget;
        for (int i=0;i<parts.length-1;i++) {
            if (!parts[i].isEmpty()) parent = ensureDirectory(treeUri,parent,parts[i]);
        }
        return copyFile(source,treeUri,parent);
    }

    private void syncDirectory(File source,Uri targetDir) throws Exception {
        if (source == null || !source.exists()) return;
        File[] children = source.listFiles();
        if (children == null) return;

        for (File child : children) {
            checkCancelled();
            if (".cache".equals(child.getName())) continue;

            if (child.isDirectory()) {
                Uri next = ensureDirectory(destinationTree,targetDir,child.getName());
                syncDirectory(child,next);
            } else {
                String canonical = child.getCanonicalPath();
                if (exported.contains(canonical)) continue;
                Uri target = copyFile(child,destinationTree,targetDir);
                exported.add(canonical);

                String lower = child.getName().toLowerCase();
                if (target != null && (lower.endsWith(".mp4") || lower.endsWith(".srt"))) {
                    JSONObject file = new JSONObject();
                    file.put("name",child.getName());
                    file.put("relative_path",child.getName());
                    file.put("uri",target.toString());
                    file.put("kind",lower.endsWith(".mp4") ? "video" : "subtitle");
                    currentFiles.put(file);
                }
            }
        }
    }

    private void syncDirectoryToTree(
            File source,
            Uri treeUri,
            Uri targetDir
    ) throws Exception {
        if (source == null || !source.exists()) return;

        File[] children = source.listFiles();
        if (children == null) return;

        for (File child : children) {
            checkCancelled();

            if (".cache".equals(child.getName())) continue;

            if (child.isDirectory()) {
                Uri next = ensureDirectory(
                        treeUri,
                        targetDir,
                        child.getName()
                );
                syncDirectoryToTree(
                        child,
                        treeUri,
                        next
                );
            } else {
                copyFile(
                        child,
                        treeUri,
                        targetDir
                );
            }
        }
    }

    private Uri copyFile(File source,Uri treeUri,Uri parent) throws Exception {
        ContentResolver resolver = getContentResolver();
        Uri existing = findChild(treeUri,parent,source.getName(),false);
        if (existing != null) {
            try { DocumentsContract.deleteDocument(resolver,existing); } catch (Exception ignored) {}
        }

        Uri target = DocumentsContract.createDocument(
                resolver,
                parent,
                mimeFor(source.getName()),
                source.getName()
        );
        if (target == null) throw new IllegalStateException("Could not create " + source.getName());

        try (FileInputStream in = new FileInputStream(source);
             OutputStream out = resolver.openOutputStream(target,"w")) {
            if (out == null) throw new IllegalStateException("Could not open output stream.");
            byte[] buffer = new byte[256*1024];
            int count;
            while ((count=in.read(buffer))!=-1) {
                checkCancelled();
                out.write(buffer,0,count);
            }
            out.flush();
        }
        return target;
    }

    private String mimeFor(String name) {
        String lower = name.toLowerCase();
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".srt")) return "application/x-subrip";
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".png")) return "image/png";
        return "application/octet-stream";
    }

    private long folderBytes(File root) {
        if (root == null || !root.exists()) return 0;
        if (root.isFile()) return root.length();
        long total = 0;
        File[] files = root.listFiles();
        if (files != null) for (File f : files) total += folderBytes(f);
        return total;
    }

    private void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteRecursively(child);
        }
        file.delete();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}

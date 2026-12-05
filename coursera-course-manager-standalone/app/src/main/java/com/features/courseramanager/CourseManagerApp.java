package com.features.courseramanager;

import android.app.Application;

import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class CourseManagerApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();

        if (!Python.isStarted()) {
            Python.start(new AndroidPlatform(this));
        }

        Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();

        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                File dir = getExternalFilesDir("logs");
                if (dir != null) {
                    dir.mkdirs();

                    String stamp = new SimpleDateFormat(
                            "yyyyMMdd-HHmmss",
                            Locale.US
                    ).format(new Date());

                    File file = new File(
                            dir,
                            "crash-" + stamp + ".txt"
                    );

                    try (PrintWriter out = new PrintWriter(
                            new FileOutputStream(file)
                    )) {
                        out.println("Course Manager crash report");
                        out.println("Created by Eng.Ahmed Turkey");
                        out.println();
                        throwable.printStackTrace(out);
                    }
                }
            } catch (Exception ignored) {
            }

            if (previous != null) {
                previous.uncaughtException(thread,throwable);
            }
        });
    }
}

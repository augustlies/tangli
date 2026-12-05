package com.ecut.campus;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 后台约每 6 小时用已登录的门户 Cookie 静默同步一次成绩；
 * 新成绩由 CampusSyncClient 里的 GradeDiff 发现并通知。不碰账号密码。
 */
public class GradeCheckWorker extends Worker {
    private static final String NAME = "grade_check";
    private static final long SYNC_TIMEOUT_SECONDS = 90L;

    private volatile CountDownLatch activeDone;
    private volatile AtomicBoolean activeTerminal;
    private volatile AtomicBoolean activeAborted;
    private volatile AtomicReference<CampusSyncClient> activeClient;
    private volatile AtomicReference<WebView> activeView;
    private volatile Handler activeMain;
    private volatile Activity activeHost;

    public GradeCheckWorker(@NonNull Context c, @NonNull WorkerParameters p) {
        super(c, p);
    }

    public static void schedule(Context ctx) {
        WorkManager wm = WorkManager.getInstance(ctx);
        if (!Prefs.gradeNotify(ctx)) {
            wm.cancelUniqueWork(NAME);
            return;
        }
        PeriodicWorkRequest req = new PeriodicWorkRequest.Builder(GradeCheckWorker.class, 6, TimeUnit.HOURS)
                .setConstraints(new Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInitialDelay(2, TimeUnit.HOURS)
                .build();
        wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context ctx = getApplicationContext();
        if (!Prefs.gradeNotify(ctx) || !Prefs.hasPortalSession(ctx) || Prefs.sessionExpired(ctx)
                || Prefs.isGradesDemo(ctx) || !Schools.current(ctx).supportsGrades()) {
            return Result.success();
        }

        Activity host = App.resumedActivity();
        if (!hasWindow(host) || isStopped()) return Result.retry();
        CountDownLatch done = new CountDownLatch(1);
        AtomicBoolean terminal = new AtomicBoolean(false);
        AtomicBoolean succeeded = new AtomicBoolean(false);
        AtomicBoolean aborted = new AtomicBoolean(false);
        AtomicReference<CampusSyncClient> client = new AtomicReference<>();
        AtomicReference<WebView> viewRef = new AtomicReference<>();
        Handler main = new Handler(Looper.getMainLooper());
        activeDone = done;
        activeTerminal = terminal;
        activeAborted = aborted;
        activeClient = client;
        activeView = viewRef;
        activeMain = main;
        activeHost = host;
        Application app = host.getApplication();
        Application.ActivityLifecycleCallbacks hostLifecycle = new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityPaused(Activity activity) {
                if (activity == host) {
                    aborted.set(true);
                    cleanupWebView(client, viewRef);
                    failWork(terminal, succeeded, done);
                }
            }
            @Override public void onActivityDestroyed(Activity activity) {
                if (activity == host) {
                    aborted.set(true);
                    cleanupWebView(client, viewRef);
                    failWork(terminal, succeeded, done);
                }
            }
            @Override public void onActivityCreated(Activity activity, android.os.Bundle state) {}
            @Override public void onActivityStarted(Activity activity) {}
            @Override public void onActivityResumed(Activity activity) {}
            @Override public void onActivityStopped(Activity activity) {}
            @Override public void onActivitySaveInstanceState(Activity activity, android.os.Bundle state) {}
        };
        app.registerActivityLifecycleCallbacks(hostLifecycle);
        Runnable fail = () -> {
            if (terminal.compareAndSet(false, true)) {
                succeeded.set(false);
                done.countDown();
            }
        };

        main.post(() -> {
            if (aborted.get() || isStopped() || !hasWindow(host)) {
                fail.run();
                return;
            }
            WebView view = null;
            try {
                view = new WebView(host);
                view.setAlpha(0f);
                view.setVisibility(View.VISIBLE);
                view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                view.setFocusable(false);
                View decor = host.getWindow().getDecorView();
                if (!(decor instanceof ViewGroup)) throw new IllegalStateException("Activity window root is not a ViewGroup");
                ((ViewGroup) decor).addView(view, new ViewGroup.LayoutParams(1, 1));
                viewRef.set(view);
                if (aborted.get() || !hasWindow(host) || !view.isAttachedToWindow() || view.getWindowToken() == null) {
                    cleanupWebView(client, viewRef);
                    fail.run();
                    return;
                }
                client.set(CampusSyncClient.start(view, CampusSyncClient.Kind.GRADES,
                        new CampusSyncClient.Callback() {
                            @Override public void onSuccess(int count) {
                                if (terminal.compareAndSet(false, true)) {
                                    succeeded.set(true);
                                    done.countDown();
                                }
                            }

                            @Override public void onFailure(String message) {
                                fail.run();
                            }
                        }));
            } catch (Throwable t) {
                cleanupWebView(client, viewRef);
                if (view != null && viewRef.get() == null && client.get() == null) destroyWebView(view);
                fail.run();
            }
        });

        boolean completed = false;
        try {
            completed = done.await(SYNC_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            aborted.set(true);
            app.unregisterActivityLifecycleCallbacks(hostLifecycle);
            if (!completed) fail.run();
            main.post(() -> {
                cleanupWebView(client, viewRef);
                if (activeDone == done) {
                    activeDone = null;
                    activeTerminal = null;
                    activeAborted = null;
                    activeClient = null;
                    activeView = null;
                    activeMain = null;
                    activeHost = null;
                }
            });
        }
        return completed && succeeded.get() && !isStopped() ? Result.success() : Result.retry();
    }

    @Override
    public void onStopped() {
        super.onStopped();
        AtomicBoolean aborted = activeAborted;
        if (aborted != null) aborted.set(true);
        AtomicBoolean terminal = activeTerminal;
        CountDownLatch done = activeDone;
        if (terminal != null && done != null && terminal.compareAndSet(false, true)) {
            done.countDown();
        }
        Handler main = activeMain;
        if (main != null) main.post(this::cleanupActiveWebView);
    }

    private void cleanupActiveWebView() {
        cleanupWebView(activeClient, activeView);
        activeHost = null;
    }

    private static boolean hasWindow(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || activity.getWindow() == null) return false;
        View decor = activity.getWindow().getDecorView();
        return decor != null && decor.isAttachedToWindow() && decor.getWindowToken() != null;
    }

    private static void failWork(AtomicBoolean terminal, AtomicBoolean succeeded, CountDownLatch done) {
        if (terminal.compareAndSet(false, true)) {
            succeeded.set(false);
            done.countDown();
        }
    }

    private static void cleanupWebView(AtomicReference<CampusSyncClient> client,
                                       AtomicReference<WebView> viewRef) {
        CampusSyncClient active = client != null ? client.getAndSet(null) : null;
        if (active != null) {
            active.cancel();
            return;
        }
        WebView view = viewRef != null ? viewRef.getAndSet(null) : null;
        if (view != null) destroyWebView(view);
    }

    private static void destroyWebView(WebView view) {
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        view.stopLoading();
        view.loadUrl("about:blank");
        view.destroy();
    }
}

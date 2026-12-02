package com.ecut.campus;

import android.app.Activity;
import android.app.Application;

import java.lang.ref.WeakReference;

import androidx.appcompat.app.AppCompatDelegate;

public class App extends Application {
    private static volatile WeakReference<Activity> resumedActivity = new WeakReference<>(null);

    public static Activity resumedActivity() {
        Activity activity = resumedActivity.get();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;
        return activity;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity activity) {
                resumedActivity = new WeakReference<>(activity);
            }
            @Override public void onActivityPaused(Activity activity) {
                if (resumedActivity.get() == activity) resumedActivity = new WeakReference<>(null);
            }
            @Override public void onActivityDestroyed(Activity activity) {
                if (resumedActivity.get() == activity) resumedActivity = new WeakReference<>(null);
            }
            @Override public void onActivityCreated(Activity activity, android.os.Bundle state) {}
            @Override public void onActivityStarted(Activity activity) {}
            @Override public void onActivityStopped(Activity activity) {}
            @Override public void onActivitySaveInstanceState(Activity activity, android.os.Bundle state) {}
        });
        DiagLog.installCrashHandler(this);
        applyNightMode(Prefs.nightMode(this));
        G.init(this);
        purgeDemoGrades();
        // 冷启动只做必须的事：规则预解析、后台任务登记都放到低优先级线程，
        // 并让出前 1.2 秒给首屏，避免和课表绘制抢 CPU。
        Thread warm = new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            try {
                Thread.sleep(DnsFilterService.isRunning ? 0 : 1200);
            } catch (InterruptedException ignored) {
            }
            try {
                GradeCheckWorker.schedule(this);
                if (ClassWidget.placedCount(this) > 0) WidgetRefreshWorker.schedule(this);
            } catch (Throwable ignored) {
            }
            // 规则 10 万+ 条，提前在后台解析，避免拦截服务启动时卡主线程
            DomainRules.get(this);
        }, "startup-warm");
        warm.start();
    }

    /** 1.2.2：演示成绩入口已移除，清掉旧版本合并进真实成绩里的样本。 */
    private void purgeDemoGrades() {
        try {
            com.ecut.campus.data.Grades g = com.ecut.campus.data.GradesStore.load(this);
            if (com.ecut.campus.data.DemoGrades.strip(g) > 0) {
                if (g.semesters.isEmpty()) com.ecut.campus.data.GradesStore.clear(this);
                else com.ecut.campus.data.GradesStore.save(this, g);
            }
            if (Prefs.isGradesDemo(this)) Prefs.setGradesDemo(this, false);
        } catch (Throwable ignored) {
        }
    }

    /** 0 跟随系统，1 浅色，2 深色。 */
    public static void applyNightMode(int mode) {
        AppCompatDelegate.setDefaultNightMode(mode == 1 ? AppCompatDelegate.MODE_NIGHT_NO
                : mode == 2 ? AppCompatDelegate.MODE_NIGHT_YES
                : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
    }
}

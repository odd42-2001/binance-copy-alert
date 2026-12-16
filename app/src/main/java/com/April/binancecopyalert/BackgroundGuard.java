package com.April.binancecopyalert;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

/**
 * 后台兜底：前台服务负责正常情况下的 30 秒一次检查，这里再挂两层系统调度，
 * 万一服务被系统或厂商清理掉，也能把监控拉回来继续检查并推送。
 *
 * 只有用户开着监控（active=true）时才真正干活；停止监控会一并取消这两层调度。
 */
final class BackgroundGuard {
    private BackgroundGuard() {}

    static final int JOB_ID = 0x4243;
    static final String ALARM_ACTION = "com.April.binancecopyalert.BACKSTOP";
    /** 兜底间隔：正常情况下用不到，服务被冻结/杀掉后才靠它复活。 */
    static final long ALARM_MS = 2L * 60_000L;

    static void ensure(Context context) {
        scheduleJob(context);
        scheduleAlarm(context);
    }

    static void stop(Context context) {
        cancelJob(context);
        cancelAlarm(context);
    }

    static void scheduleJob(Context context) {
        try {
            JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler == null) return;
            JobInfo.Builder builder = new JobInfo.Builder(JOB_ID, new ComponentName(context, WatchJobService.class));
            builder.setPeriodic(16L * 60_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
            try {
                builder.setPersisted(true);
            } catch (Exception ignored) {
                // 部分系统不接受持久任务，退化成普通周期任务也要能跑。
            }
            scheduler.schedule(builder.build());
        } catch (Throwable ignored) {
            // 系统拒绝任务调度时保持静默，下一轮 ensure() 会再试。
        }
    }

    static void cancelJob(Context context) {
        try {
            JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler != null) scheduler.cancel(JOB_ID);
        } catch (Exception ignored) {}
    }

    static void scheduleAlarm(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) return;
        long at = System.currentTimeMillis() + ALARM_MS;
        PendingIntent intent = alarmIntent(context);
        try {
            // 精确闹钟能把“被冻结后延迟唤醒”压到最小；没有权限时退回不精确也不抛异常。
            if (Build.VERSION.SDK_INT >= 23) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent);
                return;
            }
            manager.set(AlarmManager.RTC_WAKEUP, at, intent);
        } catch (Exception ignored) {
            try {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent);
            } catch (Exception alsoFailed) {
                // 精确闹钟不被允许时，退回不精确闹钟也不可用就静默等待下一次 ensure。
            }
        }
    }

    static void cancelAlarm(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) return;
        try { manager.cancel(alarmIntent(context)); } catch (Exception ignored) {}
    }

    /** 只启动服务做一次检查；要不要继续监控由服务自己看 active。 */
    static void poke(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(CopyWatchService.PREFS, Context.MODE_PRIVATE);
        if (!prefs.getBoolean("active", false)) return;
        Intent service = new Intent(context, CopyWatchService.class).setAction(CopyWatchService.ACTION_CHECK);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                Context.class.getMethod("startForegroundService", Intent.class).invoke(context, service);
            } else {
                context.startService(service);
            }
        } catch (Exception failure) {
            // 后台被禁止启动前台服务时，再试一次普通 startService，至少让服务内已排的检查继续跑。
            try { context.startService(service); } catch (Exception ignored) {}
        }
    }

    private static PendingIntent alarmIntent(Context context) {
        Intent intent = new Intent(context, WatchAlarmReceiver.class).setAction(ALARM_ACTION);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(context, 7, intent, flags);
    }
}

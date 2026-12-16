package com.April.binancecopyalert;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

/** Restarts an opted-in foreground monitor after device restart or app replacement. */
public final class MonitorBootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent incoming) {
        String action = incoming == null ? null : incoming.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;

        SharedPreferences prefs = context.getSharedPreferences(CopyWatchService.PREFS, Context.MODE_PRIVATE);
        if (!prefs.getBoolean("active", false)) return;

        Intent service = new Intent(context, CopyWatchService.class);
        service.setAction(CopyWatchService.ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                Context.class.getMethod("startForegroundService", Intent.class).invoke(context, service);
            } else {
                context.startService(service);
            }
        } catch (Exception e) {
            prefs.edit().putBoolean("checking", false)
                .putString("status", "系统未允许自动恢复，请打开应用继续监控").apply();
        }
    }
}

package com.April.binancecopyalert;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 兜底闹钟：即使进程被系统收走，闹钟也会把它叫醒做一次检查，然后把下一次闹钟排好。
 * 只有在监控开启（active=true）时才有实际动作。
 */
public final class WatchAlarmReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        BackgroundGuard.poke(context);
        // 单次闹钟触发后要重新排期，否则一次之后就再也不响。
        BackgroundGuard.scheduleAlarm(context);
    }
}

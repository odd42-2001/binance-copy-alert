package com.April.binancecopyalert;

import android.app.job.JobParameters;
import android.app.job.JobService;

/**
 * 系统级兜底任务：前台服务被清理后，系统仍会按周期把它叫醒一次。
 * 只负责触发一次检查，是否继续监控由服务根据 active 判断。
 */
public class WatchJobService extends JobService {
    @Override public boolean onStartJob(JobParameters params) {
        BackgroundGuard.poke(this);
        jobFinished(params, false);
        return false;
    }

    @Override public boolean onStopJob(JobParameters params) {
        return true;
    }
}

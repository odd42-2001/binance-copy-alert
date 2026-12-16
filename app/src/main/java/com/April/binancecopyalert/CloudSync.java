package com.April.binancecopyalert;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 云同步：用云盘账号（坚果云 / 自定义 WebDAV）把整份备份存到云端。
 *
 * - 账号密码只在登录时验证一次；成功后地址、账号、应用密码（Keystore 加密）存本机，
 *   离开 App 时自动 PUT 覆盖云端文件；换手机用同一账号登录即可 GET 恢复。
 * - 文件固定放在用户给出的目录下：binance-copy-alert-backup.json（不需要建文件夹）。
 */
final class CloudSync {
    static final String PROVIDER_JIANGUO = "jianguo";
    static final String PROVIDER_CUSTOM = "custom";
    /** 坚果云 WebDAV 根目录只读，文件必须放在「我的坚果云」目录里（百分号编码写法）。 */
    static final String JIANGUO_BASE = "https://dav.jianguoyun.com/dav/%E6%88%91%E7%9A%84%E5%9D%9A%E6%9E%9C%E4%BA%91/";
    static final String JIANGUO_LEGACY_BASE = "https://dav.jianguoyun.com/dav/";
    static final String FILE_NAME = "binance-copy-alert-backup.json";

    static final String ACTION_CLOUD_RESTORED = "com.April.binancecopyalert.CLOUD_RESTORED";

    private static final String P_PROVIDER = "cloud_dav_provider";
    private static final String P_URL = "cloud_dav_url";
    private static final String P_USER = "cloud_dav_user";
    private static final String P_PASS = "cloud_dav_pass_enc";
    private static final String P_LAST = "cloud_dav_last";

    private CloudSync() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(CopyWatchService.PREFS, Context.MODE_PRIVATE);
    }

    static String savedProvider(Context context) {
        return prefs(context).getString(P_PROVIDER, PROVIDER_JIANGUO);
    }

    static String savedUser(Context context) {
        return prefs(context).getString(P_USER, "");
    }

    static String savedUrl(Context context) {
        String saved = prefs(context).getString(P_URL, "");
        if (PROVIDER_JIANGUO.equals(savedProvider(context))
                && (saved.isEmpty() || JIANGUO_LEGACY_BASE.equalsIgnoreCase(saved))) {
            return JIANGUO_BASE;
        }
        return saved;
    }

    static String lastSync(Context context) {
        return prefs(context).getString(P_LAST, "");
    }

    private static String savedPass(Context context) {
        String stored = prefs(context).getString(P_PASS, "");
        if (stored == null || stored.isEmpty()) return "";
        try {
            return ApiKeyStore.decrypt(stored);
        } catch (Exception ignored) {
            return "";
        }
    }

    static boolean loggedIn(Context context) {
        return !savedUrl(context).isEmpty() && !savedUser(context).isEmpty() && !savedPass(context).isEmpty();
    }

    static String describe(Context context) {
        String provider = PROVIDER_CUSTOM.equals(savedProvider(context)) ? "自定义 WebDAV" : "坚果云";
        String url = savedUrl(context);
        String host = url;
        try {
            String h = new URL(url).getHost();
            if (h != null && !h.isEmpty()) host = h;
        } catch (Exception ignored) {}
        return provider + " · " + savedUser(context) + " · " + host;
    }

    static String normalizeBase(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) return "";
        if (!text.startsWith("http://") && !text.startsWith("https://")) text = "https://" + text;
        if (!text.toLowerCase().endsWith(".json") && !text.endsWith("/")) text = text + "/";
        return text;
    }

    static String fileUrl(String base) {
        String text = normalizeBase(base);
        if (text.isEmpty()) return "";
        if (text.toLowerCase().endsWith(".json")) return text;
        return text + FILE_NAME;
    }

    /** 验证账号并读取云端备份；云端还没有备份时返回 null。上传端会 gzip 压缩，这里按魔数自动解压。 */
    static String fetchWith(String base, String user, String pass) throws Exception {
        String url = fileUrl(base);
        if (url.isEmpty()) throw new IOException("WebDAV 地址为空");
        HttpURLConnection conn = open(url, user, pass, "GET");
        try {
            int code = conn.getResponseCode();
            if (code == 200) return ungzipIfNeeded(readBytes(conn.getInputStream()));
            if (code == 404) return null;
            if (code == 401 || code == 403) {
                throw new IOException("账号或应用密码不对，或没有权限（HTTP " + code + "）");
            }
            throw new IOException("云端返回 HTTP " + code);
        } finally {
            conn.disconnect();
        }
    }

    static void uploadWith(String base, String user, String pass, String json) throws Exception {
        String url = fileUrl(base);
        if (url.isEmpty()) throw new IOException("WebDAV 地址为空");
        // 备份 JSON 很大（成交档案越多越大），坚果云免费版有上传流量额度；
        // 先 gzip 压缩再传，通常能小一个数量级，也避免 403 TrafficRateExhausted。
        byte[] data = gzip(json.getBytes("UTF-8"));
        HttpURLConnection conn = open(url, user, pass, "PUT");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/gzip");
        conn.setRequestProperty("Overwrite", "T");
        conn.setFixedLengthStreamingMode(data.length);
        try {
            OutputStream out = conn.getOutputStream();
            out.write(data);
            out.flush();
            out.close();
            int code = conn.getResponseCode();
            if (code == 401 || code == 403) {
                String detail = readErrorText(conn);
                if (detail.contains("TrafficRateExhausted")) {
                    throw new IOException("坚果云上传流量额度已用完（免费版按流量限速），本机备份已保留，稍后会自动重试");
                }
                if (detail.contains("OperationNotAllowed")) {
                    throw new IOException("坚果云不允许在该目录写入：请把 WebDAV 地址填到「我的坚果云」目录下（以 /dav/我的坚果云/ 结尾）");
                }
                throw new IOException("上传被拒绝（HTTP " + code + "）：坚果云不允许覆盖已有文件或应用密码没有写入权限，"
                    + "去坚果云安全选项→第三方应用管理重新生成应用密码后重登，或先从云端恢复本机再同步");
            }
            if (code == 402 || code == 507) {
                throw new IOException("坚果云空间或流量不足（HTTP " + code + "），清理网盘后自动重试");
            }
            if (code == 429 || code == 503) {
                throw new IOException("坚果云暂时限流（HTTP " + code + "），本机数据已保留，稍后自动重试");
            }
            if (code != 200 && code != 201 && code != 204 && code != 207) {
                throw new IOException("上传失败（HTTP " + code + "）");
            }
        } finally {
            conn.disconnect();
        }
    }

    private static HttpURLConnection open(String url, String user, String pass, String method) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(20000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("Authorization", "Basic " + Base64.encodeToString(
            (user + ":" + pass).getBytes("UTF-8"), Base64.NO_WRAP));
        conn.setRequestProperty("User-Agent", "binance-copy-alert/1.0.4");
        conn.setRequestProperty("Accept", "application/json, */*");
        return conn;
    }

    private static byte[] readBytes(InputStream in) throws Exception {
        if (in == null) return new byte[0];
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        try {
            while ((count = in.read(buffer)) > 0) out.write(buffer, 0, count);
        } finally {
            try { in.close(); } catch (Exception ignored) {}
        }
        return out.toByteArray();
    }

    private static byte[] gzip(byte[] plain) throws Exception {
        java.io.ByteArrayOutputStream sink = new java.io.ByteArrayOutputStream();
        java.util.zip.GZIPOutputStream gz = new java.util.zip.GZIPOutputStream(sink);
        gz.write(plain);
        gz.close();
        return sink.toByteArray();
    }

    private static String ungzipIfNeeded(byte[] data) throws Exception {
        if (data.length > 2 && (data[0] & 0xff) == 0x1f && (data[1] & 0xff) == 0x8b) {
            java.io.ByteArrayInputStream bytes = new java.io.ByteArrayInputStream(data);
            java.util.zip.GZIPInputStream gzip = new java.util.zip.GZIPInputStream(bytes);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = gzip.read(buffer)) > 0) out.write(buffer, 0, count);
            gzip.close();
            data = out.toByteArray();
        }
        return new String(data, "UTF-8");
    }

    private static String readErrorText(HttpURLConnection conn) {
        try {
            InputStream in = conn.getErrorStream();
            if (in == null) return "";
            return new String(readBytes(in), "UTF-8");
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        try {
            while ((count = in.read(buffer)) > 0) out.write(buffer, 0, count);
        } finally {
            try { in.close(); } catch (Exception ignored) {}
        }
        return new String(out.toByteArray(), "UTF-8");
    }

    static void remember(Context context, String provider, String base, String user, String pass) throws Exception {
        String encrypted = ApiKeyStore.encrypt(pass);
        prefs(context).edit()
            .putString(P_PROVIDER, provider)
            .putString(P_URL, normalizeBase(base))
            .putString(P_USER, user)
            .putString(P_PASS, encrypted)
            .commit();
    }

    static void markSynced(Context context) {
        prefs(context).edit().putString(P_LAST, CloudBackup.timeText(System.currentTimeMillis())).commit();
    }

    static void logout(Context context) {
        stopAutoSync(context);
        prefs(context).edit().remove(P_PROVIDER).remove(P_URL).remove(P_USER)
            .remove(P_PASS).remove(P_LAST)
            .remove(P_AUTO_STAMP).remove(P_AUTO_HASH).remove(P_AUTO_TAG)
            .remove(P_AUTO_LOCAL_AT).remove(P_AUTO_STATE).commit();
    }

    static String fetchSaved(Context context) throws Exception {
        if (!loggedIn(context)) throw new IOException("还没有登录云同步账号");
        return fetchWith(savedUrl(context), savedUser(context), savedPass(context));
    }

    static void uploadSaved(Context context, String json) throws Exception {
        if (!loggedIn(context)) throw new IOException("还没有登录云同步账号");
        uploadWith(savedUrl(context), savedUser(context), savedPass(context), json);
    }

    /** 注销时调用：删除云端备份文件；云端本来就没有（404）也算成功。 */
    static void deleteSaved(Context context) throws Exception {
        if (!loggedIn(context)) throw new IOException("还没有登录云同步账号");
        deleteWith(savedUrl(context), savedUser(context), savedPass(context));
    }

    static void deleteWith(String base, String user, String pass) throws Exception {
        String url = fileUrl(base);
        if (url.isEmpty()) throw new IOException("WebDAV 地址为空");
        HttpURLConnection conn = open(url, user, pass, "DELETE");
        try {
            int code = conn.getResponseCode();
            if (code == 200 || code == 204 || code == 404) return;
            if (code == 401 || code == 403) {
                throw new IOException("账号或应用密码不对，或没有权限（HTTP " + code + "）");
            }
            throw new IOException("删除云端备份失败（HTTP " + code + "）");
        } finally {
            conn.disconnect();
        }
    }

    // ================== 自动同步（守护线程，本地每秒 / 远端约 4 秒） ==================
    //
    // 目标：同一账号的两台手机，任一台改动都能在几秒内同步到另一台。
    // 本地变化 1 秒检查一次；远端只在「本地没变化」时才去探测，间隔 4 秒，
    // 避免坚果云 WebDAV 的限频（公开口径是 30 分钟 600 次），也避免把上传/下载挤在一起。
    // 远端 tag = ETag/Last-Modified/Content-Length 组合；不支持 HEAD 的服务回退 GET。

    private static final String P_AUTO_STAMP = "cloud_auto_stamp";
    private static final String P_AUTO_HASH = "cloud_auto_hash";
    private static final String P_AUTO_TAG = "cloud_auto_tag";
    private static final String P_AUTO_LOCAL_AT = "cloud_auto_local_at";
    private static final String P_AUTO_STATE = "cloud_auto_state";
    private static final String P_AUTO_UPLOAD_AT = "cloud_auto_upload_at";
    private static final String P_AUTO_ATTEMPT_AT = "cloud_auto_attempt_at";
    private static final String P_AUTO_BACKOFF_UNTIL = "cloud_auto_backoff_until";

    /** 本地变化检查间隔：用户要求「每秒」。 */
    private static final long LOCAL_TICK_MS = 1000L;
    /** 远端探测最小间隔。坚果云免费账号 30 分钟 600 次请求，4 秒一次光探测就占 450 次，放到 15 秒。 */
    private static final long REMOTE_TICK_MS = 15000L;
    /** 两次上传之间的最小间隔：真正的数据变化才会上传，仍限 60 秒一次。 */
    private static final long UPLOAD_MIN_MS = 60_000L;
    /** 本地数据落定多久才上传：避免一次行情/列表刷新期间连着传半成品。 */
    private static final long UPLOAD_SETTLE_MS = 10_000L;
    /** 失败后的退避上限。 */
    private static final long FAIL_BACKOFF_MS = 60_000L;

    private static final Object AUTO_LOCK = new Object();
    private static volatile Thread autoThread;
    private static volatile boolean autoStopping;

    /** 最近一次同步的说明文字，给设置页显示用。 */
    static String autoStatusText(Context context) {
        return prefs(context).getString(P_AUTO_STATE, "");
    }

    /** 启动自动同步：幂等，重复调用不会起第二个线程。 */
    static void startAutoSync(final Context context) {
        if (!loggedIn(context)) return;
        synchronized (AUTO_LOCK) {
            if (autoThread != null && autoThread.isAlive()) return;
            autoStopping = false;
        }
        final Context app = context.getApplicationContext();
        Thread thread = new Thread(new Runnable() {
            @Override public void run() {
                long lastUploadAt = prefs(app).getLong(P_AUTO_UPLOAD_AT, 0L);   // 上一次上传成功的时刻（跨进程也节流）
                long lastAttemptAt = Math.max(lastUploadAt, prefs(app).getLong(P_AUTO_ATTEMPT_AT, 0L));  // 上一次尝试上传的时刻（失败也算，这样退避才真的生效）
                long lastNetAt = 0L;      // 上一次真正访问云端（上传/探测）的时刻
                long backoff = 0L;
                String lastError = "";
                String pendingStamp = "";
                long pendingSince = 0L;
                while (!autoStopping) {
                    try {
                        if (!loggedIn(app)) break;
                        long now = System.currentTimeMillis();
                        boolean touchedCloud = false;

                        // 1) 本机有变化 → 等数据落定 10 秒再上传；最快 60 秒一次。
                        String stamp = localStamp(app);
                        String saved = prefs(app).getString(P_AUTO_STAMP, "");
                        if (stamp.equals(saved)) {
                            pendingStamp = "";
                            pendingSince = now;
                        } else if (!stamp.equals(pendingStamp)) {
                            pendingStamp = stamp;
                            pendingSince = now;
                        }
                        boolean settled = saved.isEmpty() || now - pendingSince >= UPLOAD_SETTLE_MS;
                        long sinceAttempt = now - lastAttemptAt;
                        boolean hasTargets = !Targets.load(prefs(app)).isEmpty();
                        if (!stamp.equals(saved) && settled && hasTargets && sinceAttempt >= Math.max(UPLOAD_MIN_MS, backoff)) {
                            lastAttemptAt = now;
                            prefs(app).edit().putLong(P_AUTO_ATTEMPT_AT, now).apply();
                            boolean firstRun = saved.isEmpty();
                            if (firstRun && adoptRemoteOnce(app)) {
                                touchedCloud = true;   // 首次跑：本机没数据时先采纳云端
                            } else {
                                uploadNow(app, stamp);
                                lastUploadAt = System.currentTimeMillis();
                                touchedCloud = true;
                            }
                            lastError = "";
                            backoff = 0L;
                        }

                        // 2) 本机没动 → 隔几秒问一次云端有没有被另一台手机改过。
                        if (!touchedCloud && now - lastNetAt >= Math.max(REMOTE_TICK_MS, backoff)) {
                            probeRemote(app);
                            touchedCloud = true;
                            lastError = "";
                            backoff = 0L;
                        }
                        if (touchedCloud) lastNetAt = System.currentTimeMillis();
                    } catch (Exception failure) {
                        String message = failure.getMessage() == null
                            ? failure.getClass().getSimpleName() : failure.getMessage();
                        if (!message.equals(lastError)) {
                            lastError = message;
                            prefs(app).edit().putString(P_AUTO_STATE,
                                "同步暂时失败，稍后自动重试：" + message).apply();
                        }
                        // 坚果云流量额度用完时短时间内重试只会继续 403，直接等 5 分钟再试。
                        if (message.contains("流量额度")) backoff = 1_800_000L;
                        else if (message.contains("HTTP 503") || message.contains("HTTP 429")) backoff = 900_000L;
                        else backoff = backoff <= 0L ? REMOTE_TICK_MS : Math.min(FAIL_BACKOFF_MS, backoff * 2);
                        prefs(app).edit().putLong(P_AUTO_BACKOFF_UNTIL, System.currentTimeMillis() + backoff).apply();
                        lastNetAt = System.currentTimeMillis();
                    }
                    try {
                        Thread.sleep(LOCAL_TICK_MS);
                    } catch (InterruptedException stop) {
                        break;
                    }
                }
            }
        }, "cloud-autosync");
        thread.setDaemon(true);
        synchronized (AUTO_LOCK) { autoThread = thread; }
        thread.start();
    }

    /** 上传本机 → 云端，记下时间戳/内容哈希/远端 tag（tag 用 HEAD 读，失败不致命）。 */
    private static void uploadNow(Context app, String stamp) throws Exception {
        String json = CloudBackup.buildJson(app, CloudBackup.includeKeys(app));
        uploadSaved(app, json);
        String hash = sha256(json);
        String tag = null;
        try {
            tag = remoteTag(app);
        } catch (Exception ignored) {
        }
        SharedPreferences.Editor edit = prefs(app).edit()
            .putString(P_AUTO_STAMP, stamp)
            .putString(P_AUTO_HASH, hash)
            .putLong(P_AUTO_UPLOAD_AT, System.currentTimeMillis())
            .putString(P_AUTO_LOCAL_AT, CloudBackup.timeText(System.currentTimeMillis()))
            .putString(P_AUTO_STATE, "已自动上传 · " + CloudBackup.timeText(System.currentTimeMillis()))
            .remove(P_AUTO_BACKOFF_UNTIL);
        if (tag != null) edit.putString(P_AUTO_TAG, tag);
        edit.commit();
        markSynced(app);
    }

    /**
     * 看远端：tag 变了才拉一次比对。**绝不自动用云端覆盖本机**——旧版本正是
     * 在这里直接 restore，把云端一份很早的空备份盖到手机上，清掉了本机全部
     * 跟单员/成交档案/持仓。只有新手机首次登录（本机完全没数据）才在
     * adoptRemoteOnce 里恢复；有本机数据时只在设置页提示，由用户手动选择恢复。
     */
    private static void probeRemote(Context app) throws Exception {
        String tag = remoteTag(app);
        if (tag == null) return;                     // 还没登录齐全/地址空
        if (!tag.isEmpty() && tag.equals(prefs(app).getString(P_AUTO_TAG, ""))) return;
        if (tag.isEmpty()) {
            // 云端没有文件：本机有内容就补传一份，但本机连跟单员都没有时不要拿空数据覆盖。
            String stamp = localStamp(app);
            if (!prefs(app).getString(P_AUTO_STAMP, "").isEmpty()
                    && !Targets.load(prefs(app)).isEmpty()) {
                uploadNow(app, stamp);
            }
            return;
        }
        String json = fetchSaved(app);
        if (json == null || json.isEmpty()) return;
        String hash = sha256(json);
        if (hash.equals(prefs(app).getString(P_AUTO_HASH, ""))) {
            prefs(app).edit().putString(P_AUTO_TAG, tag).commit();
            return;
        }
        // 云端与本机不一致：只记下 tag/提示，不覆盖本机。
        prefs(app).edit()
            .putString(P_AUTO_TAG, tag)
            .putString(P_AUTO_STATE, "云端备份与本机不一致（未自动覆盖本机数据；可在云同步里手动从云端恢复）")
            .commit();
    }

    /** 登录成功、恢复之后都要调用：先清掉旧标记，让循环重新比一次。 */
    static void resetAutoState(Context context) {
        prefs(context).edit().remove(P_AUTO_STAMP).remove(P_AUTO_HASH).remove(P_AUTO_TAG)
            .remove(P_AUTO_STATE).remove(P_AUTO_UPLOAD_AT).remove(P_AUTO_ATTEMPT_AT)
            .remove(P_AUTO_BACKOFF_UNTIL).apply();
    }

    static void stopAutoSync(Context context) {
        autoStopping = true;
        Thread thread;
        synchronized (AUTO_LOCK) { thread = autoThread; autoThread = null; }
        if (thread != null) thread.interrupt();
    }

    /** 第一次跑时：远端已有备份且本机没有任何跟单员，就直接采纳远端，避免把旧数据覆盖上去。 */
    private static boolean adoptRemoteOnce(Context context) {
        try {
            boolean localEmpty = Targets.load(context.getSharedPreferences(CopyWatchService.PREFS, Context.MODE_PRIVATE)).isEmpty();
            if (!localEmpty) return false;
            // 只有「新手机」（没有任何本机档案/持仓文件）才自动采纳云端；
            // 本机有档案但跟单员列表被清空时也不自动恢复，避免误覆盖。
            java.io.File files = context.getFilesDir();
            if (files != null) {
                java.io.File archive = new java.io.File(files, "archive");
                String[] names = archive.list();
                if (names != null && names.length > 0) return false;
            }
            String tag = remoteTag(context);
            if (tag == null || tag.isEmpty()) return false;
            String json = fetchSaved(context);
            if (json == null || json.isEmpty()) return false;
            String hash = sha256(json);
            if (hash.equals(prefs(context).getString(P_AUTO_HASH, ""))) {
                prefs(context).edit().putString(P_AUTO_TAG, tag).commit();
                return false;
            }
            CloudBackup.restore(context, json);
            prefs(context).edit()
                .putString(P_AUTO_TAG, tag)
                .putString(P_AUTO_HASH, hash)
                .putString(P_AUTO_STAMP, localStamp(context))
                .putString(P_AUTO_STATE, "已从云端恢复 · " + CloudBackup.timeText(System.currentTimeMillis()))
                .commit();
            markSynced(context);
            sendRestored(context);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static void sendRestored(Context context) {
        try {
            Intent broadcast = new Intent(ACTION_CLOUD_RESTORED).setPackage(context.getPackageName());
            context.sendBroadcast(broadcast);
        } catch (Exception ignored) {
        }
    }

    /**
     * 远端文件指纹：优先 HEAD 读 ETag / Last-Modified / Content-Length。
     * 文件不存在返回 null；服务不支持 HEAD 时退回 GET（只取头部信息，不读正文）。
     */
    private static String remoteTag(Context context) throws Exception {
        if (!loggedIn(context)) return null;
        String url = fileUrl(savedUrl(context));
        if (url.isEmpty()) return null;
        HttpURLConnection conn = open(url, savedUser(context), savedPass(context), "HEAD");
        try {
            int code = conn.getResponseCode();
            if (code == 405 || code == 501) {
                conn.disconnect();
                return getTagByGet(context);
            }
            if (code == 404) return "";
            if (code != 200 && code != 204) return "";
            return tagOf(conn);
        } finally {
            try { conn.disconnect(); } catch (Exception ignored) {}
        }
    }

    private static String getTagByGet(Context context) throws Exception {
        String url = fileUrl(savedUrl(context));
        HttpURLConnection conn = open(url, savedUser(context), savedPass(context), "GET");
        try {
            int code = conn.getResponseCode();
            if (code == 404) return "";
            if (code != 200) return "";
            String tag = tagOf(conn);
            // 没有 ETag 的服务：退回用长度 + 远端 Last-Modified；都没有就返回空（下轮再比内容）。
            return tag;
        } finally {
            try { conn.disconnect(); } catch (Exception ignored) {}
        }
    }

    private static String tagOf(HttpURLConnection conn) {
        String etag = conn.getHeaderField("ETag");
        String modified = conn.getHeaderField("Last-Modified");
        long length = conn.getContentLengthLong();
        StringBuilder tag = new StringBuilder();
        if (etag != null && !etag.isEmpty()) tag.append(etag);
        if (modified != null && !modified.isEmpty()) tag.append('|').append(modified);
        if (length >= 0) tag.append('|').append(length);
        return tag.toString();
    }

    /**
     * 本机内容指纹：备份会包含的所有 prefs 键值 + archive/positions/follow-ledger 的大小与修改时间。
     * 不含 exportedAt（每次构建都会变），否则永远「有变化」。
     */
    static String localStamp(Context context) {
        StringBuilder raw = new StringBuilder();
        SharedPreferences sp = prefs(context);
        java.util.Map<String, ?> all = sp.getAll();
        java.util.List<String> keys = new java.util.ArrayList<>(all.keySet());
        java.util.Collections.sort(keys);
        boolean withKeys = CloudBackup.includeKeys(context);
        for (String key : keys) {
            if (CloudBackup.isLocalOnly(key)) continue;
            Object value = all.get(key);
            raw.append(key).append('=').append(CloudBackup.stablePrefValue(key, value)).append('\n');
        }
        raw.append("includeKeys=").append(withKeys).append('\n');
        java.io.File files = context.getFilesDir();
        if (files != null) {
            appendDirStamp(raw, new java.io.File(files, "archive"));
            appendPositionsStamp(raw, new java.io.File(files, "positions"));
            java.io.File ledger = new java.io.File(files, "follow-ledger.json");
            raw.append("ledger=").append(ledger.length()).append(':').append(ledger.lastModified()).append('\n');
        }
        if (withKeys) {
            for (int env = 0; env <= 2; env++) {
                raw.append("key").append(env).append('=')
                    .append(ApiKeyStore.apiKey(context, env).isEmpty() ? 0 : 1)
                    .append(ApiKeyStore.secret(context, env).isEmpty() ? 0 : 1).append('\n');
            }
        }
        return sha256(raw.toString());
    }

    private static void appendDirStamp(StringBuilder raw, java.io.File dir) {
        if (dir == null || !dir.isDirectory()) return;
        java.io.File[] list = dir.listFiles();
        if (list == null) return;
        java.util.Arrays.sort(list, new java.util.Comparator<java.io.File>() {
            @Override public int compare(java.io.File a, java.io.File b) {
                return a.getName().compareTo(b.getName());
            }
        });
        for (java.io.File file : list) {
            if (!file.isFile() || !file.getName().endsWith(".json")) continue;
            raw.append(file.getName()).append(':').append(file.length()).append(':')
                .append(file.lastModified()).append('\n');
        }
    }

    /**
     * 持仓文件每次都带新 saved 时间戳、部分平仓记录还带实时标记价，不能看 mtime/大小；
     * 用 PositionHistory.save 同步写下的 .sig（只含真正变化的行）当指纹。
     * 没 .sig 时退回旧的大小+时间（首次保存后会补上）。
     */
    private static void appendPositionsStamp(StringBuilder raw, java.io.File dir) {
        if (dir == null || !dir.isDirectory()) return;
        java.io.File[] list = dir.listFiles();
        if (list == null) return;
        java.util.Arrays.sort(list, new java.util.Comparator<java.io.File>() {
            @Override public int compare(java.io.File a, java.io.File b) {
                return a.getName().compareTo(b.getName());
            }
        });
        for (java.io.File file : list) {
            if (!file.isFile() || !file.getName().endsWith(".json")) continue;
            raw.append(file.getName()).append(':');
            java.io.File sig = PositionHistory.sigFile(file);
            String text = sig.isFile() ? readSmall(sig) : "";
            if (!text.isEmpty()) {
                raw.append(text);
            } else {
                raw.append(file.length()).append(':').append(file.lastModified());
            }
            raw.append('\n');
        }
    }

    private static String readSmall(java.io.File file) {
        try {
            java.io.FileInputStream in = new java.io.FileInputStream(file);
            try {
                byte[] bytes = new byte[256];
                int read = in.read(bytes);
                return read <= 0 ? "" : new String(bytes, 0, read, "UTF-8").trim();
            } finally {
                try { in.close(); } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {
            return "";
        }
    }

    static String sha256(String text) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] out = digest.digest(text.getBytes("UTF-8"));
            StringBuilder hex = new StringBuilder(out.length * 2);
            for (byte b : out) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception ignored) {
            return Integer.toHexString(text.hashCode());
        }
    }

    /**
     * 离开 App（onStop）时补一次上传：只在数据真的有变化、且离上次上传超过 60 秒时才传。
     * 原来不管有没有变化都整包上传，来回切应用就把坚果云每月 1GB 上传额度耗光了。
     */
    static void autoSync(final Context context) {
        final Context app = context.getApplicationContext();
        if (!loggedIn(app)) return;
        final String stamp = localStamp(app);
        SharedPreferences sp = prefs(app);
        if (Targets.load(sp).isEmpty()) return;   // 本机没有跟单员时不要拿空数据覆盖云端
        if (stamp.equals(sp.getString(P_AUTO_STAMP, ""))) return;
        long now = System.currentTimeMillis();
        if (now < sp.getLong(P_AUTO_BACKOFF_UNTIL, 0L)) return;   // 失败退避期间 onStop 也不要再试
        long lastTry = Math.max(sp.getLong(P_AUTO_UPLOAD_AT, 0L), sp.getLong(P_AUTO_ATTEMPT_AT, 0L));
        if (now - lastTry < UPLOAD_MIN_MS) return;
        sp.edit().putLong(P_AUTO_ATTEMPT_AT, now).apply();
        final boolean withKeys = CloudBackup.includeKeys(app);
        Thread thread = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String json = CloudBackup.buildJson(app, withKeys);
                    uploadSaved(app, json);
                    long now = System.currentTimeMillis();
                    prefs(app).edit()
                        .putString(P_AUTO_STAMP, stamp)
                        .putString(P_AUTO_HASH, sha256(json))
                        .putLong(P_AUTO_UPLOAD_AT, now)
                        .putString(P_AUTO_LOCAL_AT, CloudBackup.timeText(now))
                        .putString(P_AUTO_STATE, "已自动上传 · " + CloudBackup.timeText(now))
                        .remove(P_AUTO_BACKOFF_UNTIL)
                        .commit();
                    markSynced(app);
                } catch (Exception ignored) {}
            }
        });
        thread.setDaemon(true);
        thread.start();
    }
}

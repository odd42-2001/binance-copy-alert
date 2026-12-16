package com.April.binancecopyalert;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import org.json.JSONObject;

/**
 * 云备份 · 换机迁移：把跟单员、设置、本机成交档案、持仓快照、自动跟单台账打成一份 JSON。
 *
 * - 备份文件可经系统文件选择器存到云盘/本地文件，也可以压缩成「备份口令」放剪贴板发到另一台手机。
 * - 恢复时覆盖本机的跟单员、设置与档案；备份里含 API Key（明文、可选）时重新用本机 Keystore 加密保存。
 * - 不会备份设备相关/瞬时状态（价格缓存、运行状态、云端文件 URI、Keystore 密文）。
 */
final class CloudBackup {
    static final String FORMAT = "binance-copy-alert-backup";
    static final int FORMAT_VERSION = 1;
    static final String PREFIX = "BCA1:";

    static final String PREF_URI = "cloud_backup_uri";
    static final String PREF_AUTO = "cloud_backup_auto";
    static final String PREF_LAST = "cloud_backup_last";
    static final String PREF_KEYS = "cloud_backup_include_keys";

    private CloudBackup() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(CopyWatchService.PREFS, Context.MODE_PRIVATE);
    }

    /** 这些键是本机瞬时状态或设备绑定数据，不进入备份。 */
    static boolean isLocalOnly(String key) {
        if (key == null) return true;
        if (key.endsWith("_enc")) return true;
        if (key.startsWith("cloud_")) return true;
        if (key.startsWith("latency_") || key.startsWith("follow_text:")) return true;
        if (key.equals("prices_cache") || key.equals("prices_cache_at")) return true;
        if (key.equals("status") || key.equals("checking") || key.equals("job_diag")) return true;
        if (key.equals("active") || key.equals("setup_done") || key.equals("target_input")) return true;
        if (key.equals("api_testnet")) return true;
        // 下架公告轮询时间每次检查都会变，不能进备份，否则本机指纹每秒都变、自动同步会不停上传。
        if (key.equals("delist_last")) return true;
        return false;
    }

    /**
     * 备份与云同步指纹共用的「稳定值」：成交快照里的 lastSuccess / lastFull 是
     * 轮询进度时间戳，每次拉取都会变；它们对换机恢复没有意义（恢复后本来就该全量拉），
     * 却会让本机指纹每秒都不同、自动同步不停上传，所以进备份前直接去掉。
     */
    static String stablePrefValue(String key, Object value) {
        if (value == null) return "";
        if (key != null && key.startsWith("snapshot:portfolio:")) {
            try {
                JSONObject snap = new JSONObject(String.valueOf(value));
                snap.remove("lastSuccess");
                snap.remove("lastFull");
                return snap.toString();
            } catch (Exception ignored) {
            }
        }
        return String.valueOf(value);
    }

    static boolean includeKeys(Context context) {
        return prefs(context).getBoolean(PREF_KEYS, true);
    }

    static String lastText(Context context) {
        return prefs(context).getString(PREF_LAST, "");
    }

    static String rememberedUri(Context context) {
        return prefs(context).getString(PREF_URI, "");
    }

    static boolean autoEnabled(Context context) {
        return prefs(context).getBoolean(PREF_AUTO, false);
    }

    static String buildJson(Context context, boolean withKeys) throws Exception {
        JSONObject root = new JSONObject();
        root.put("format", FORMAT);
        root.put("version", FORMAT_VERSION);
        root.put("exportedAt", System.currentTimeMillis());
        root.put("exportedAtText", timeText(System.currentTimeMillis()));
        root.put("appVersion", versionName(context));

        JSONObject prefsJson = new JSONObject();
        Map<String, ?> all = prefs(context).getAll();
        List<String> keys = new ArrayList<>(all.keySet());
        Collections.sort(keys);
        for (String key : keys) {
            if (isLocalOnly(key)) continue;
            Object value = all.get(key);
            JSONObject box = new JSONObject();
            if (value instanceof Boolean) {
                box.put("b", ((Boolean) value).booleanValue());
            } else if (value instanceof Integer) {
                box.put("i", ((Integer) value).intValue());
            } else if (value instanceof Long) {
                box.put("l", ((Long) value).longValue());
            } else if (value instanceof Float) {
                box.put("f", ((Float) value).doubleValue());
            } else if (value instanceof String) {
                box.put("s", stablePrefValue(key, value));
            } else {
                continue;
            }
            prefsJson.put(key, box);
        }
        root.put("prefs", prefsJson);

        JSONObject filesJson = new JSONObject();
        File filesDir = context.getFilesDir();
        if (filesDir != null) {
            addDir(filesJson, new File(filesDir, "archive"), "archive/");
            addDir(filesJson, new File(filesDir, "positions"), "positions/");
            File ledger = new File(filesDir, "follow-ledger.json");
            if (ledger.isFile()) filesJson.put("follow-ledger.json", readText(ledger));
        }
        root.put("files", filesJson);

        if (withKeys) {
            JSONObject keysJson = new JSONObject();
            for (int env = 0; env <= 2; env++) {
                String apiKey = ApiKeyStore.apiKey(context, env);
                String secret = ApiKeyStore.secret(context, env);
                if (!apiKey.isEmpty() && !secret.isEmpty()) {
                    keysJson.put(String.valueOf(env), new JSONObject().put("apiKey", apiKey).put("secret", secret));
                }
            }
            root.put("keys", keysJson);
        }
        return root.toString();
    }

    private static void addDir(JSONObject target, File dir, String prefix) throws Exception {
        if (dir == null || !dir.isDirectory()) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File file : list) {
            if (!file.isFile() || !file.getName().endsWith(".json")) continue;
            target.put(prefix + file.getName(), readText(file));
        }
    }

    private static String readText(File file) throws Exception {
        FileInputStream in = new FileInputStream(file);
        try {
            return new String(readAll(in), "UTF-8");
        } finally {
            try { in.close(); } catch (Exception ignored) {}
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = in.read(buffer)) > 0) out.write(buffer, 0, count);
        return out.toByteArray();
    }

    private static String versionName(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (Exception ignored) {
            return "";
        }
    }

    static String timeText(long millis) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        return format.format(new Date(millis));
    }

    static String fileName(long millis) {
        SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        return "binance-copy-alert-backup-" + format.format(new Date(millis)) + ".json";
    }

    static JSONObject parse(String json) throws Exception {
        if (json == null) throw new IllegalArgumentException("备份内容为空");
        String text = json.trim();
        if (text.startsWith(PREFIX)) text = unzipText(text.substring(PREFIX.length()));
        JSONObject root = new JSONObject(text);
        if (!FORMAT.equals(root.optString("format", ""))) {
            throw new IllegalArgumentException("不是币安跟单监控的备份文件");
        }
        if (root.optInt("version", 0) > FORMAT_VERSION) {
            throw new IllegalArgumentException("备份版本比当前 App 新，请先升级 App");
        }
        if (root.optJSONObject("prefs") == null) throw new IllegalArgumentException("备份缺少数据");
        return root;
    }

    /** 统计摘要：跟单员几位、档案几份、台账几条、是否含 Key。 */
    static String summary(JSONObject backup) {
        int targets = 0;
        int snapshots = 0;
        int archives = 0;
        int positions = 0;
        int ledger = 0;
        int keys = 0;
        try {
            JSONObject prefsJson = backup.optJSONObject("prefs");
            if (prefsJson != null) {
                Iterator<String> it = prefsJson.keys();
                while (it.hasNext()) {
                    String key = it.next();
                    if (key.equals("targets_v1")) {
                        JSONObject box = prefsJson.optJSONObject(key);
                        String raw = box == null ? "" : box.optString("s", "");
                        try { targets = new org.json.JSONArray(raw).length(); } catch (Exception ignored) {}
                    } else if (key.startsWith("snapshot:portfolio:")) {
                        snapshots++;
                    }
                }
            }
            JSONObject filesJson = backup.optJSONObject("files");
            if (filesJson != null) {
                Iterator<String> it = filesJson.keys();
                while (it.hasNext()) {
                    String key = it.next();
                    if (key.startsWith("archive/")) archives++;
                    else if (key.startsWith("positions/")) positions++;
                    else if (key.equals("follow-ledger.json")) {
                        try {
                            org.json.JSONArray entries = new JSONObject(filesJson.optString(key, "{}")).optJSONArray("entries");
                            ledger = entries == null ? 0 : entries.length();
                        } catch (Exception ignored) {}
                    }
                }
            }
            JSONObject keysJson = backup.optJSONObject("keys");
            if (keysJson != null) keys = keysJson.length();
        } catch (Exception ignored) {}
        String exported = backup.optString("exportedAtText", "");
        StringBuilder text = new StringBuilder();
        text.append("备份时间：").append(exported.isEmpty() ? "未知" : exported).append("\n");
        text.append("跟单员 ").append(targets).append(" 位 · 成交档案 ").append(archives)
            .append(" 份 · 持仓快照 ").append(positions).append(" 份 · 台账 ").append(ledger)
            .append(" 条 · 价格快照 ").append(snapshots).append(" 份");
        if (keys > 0) text.append("\n包含 ").append(keys).append(" 套 API Key（恢复时重新用本机密钥加密保存）");
        return text.toString();
    }

    /** 覆盖本机：清掉除本机瞬时/凭据密文以外的 prefs，写入备份内容与文件；含 Key 时重新加密保存。 */
    static void restore(Context context, String json) throws Exception {
        JSONObject root = parse(json);
        SharedPreferences sp = prefs(context);
        SharedPreferences.Editor edit = sp.edit();
        List<String> currentKeys = new ArrayList<>(sp.getAll().keySet());
        for (String key : currentKeys) {
            if (!isLocalOnly(key)) edit.remove(key);
        }
        JSONObject prefsJson = root.getJSONObject("prefs");
        Iterator<String> it = prefsJson.keys();
        while (it.hasNext()) {
            String key = it.next();
            if (isLocalOnly(key)) continue;
            JSONObject box = prefsJson.optJSONObject(key);
            if (box == null) continue;
            if (box.has("b")) edit.putBoolean(key, box.optBoolean("b"));
            else if (box.has("i")) edit.putInt(key, box.optInt("i"));
            else if (box.has("l")) edit.putLong(key, box.optLong("l"));
            else if (box.has("f")) edit.putFloat(key, (float) box.optDouble("f"));
            else edit.putString(key, box.optString("s", ""));
        }
        if (!edit.commit()) throw new IllegalStateException("写入设置失败");

        File filesDir = context.getFilesDir();
        if (filesDir != null) {
            clearJsonDir(new File(filesDir, "archive"));
            clearJsonDir(new File(filesDir, "positions"));
            JSONObject filesJson = root.optJSONObject("files");
            if (filesJson != null) {
                Iterator<String> fit = filesJson.keys();
                while (fit.hasNext()) {
                    String path = fit.next();
                    if (path.contains("..") || path.startsWith("/")) continue;
                    boolean allowed = path.startsWith("archive/") || path.startsWith("positions/")
                        || path.equals("follow-ledger.json");
                    if (!allowed) continue;
                    File target = new File(filesDir, path);
                    File parent = target.getParentFile();
                    if (parent != null && !parent.exists()) parent.mkdirs();
                    FileOutputStream out = new FileOutputStream(target);
                    try {
                        out.write(filesJson.optString(path, "").getBytes("UTF-8"));
                    } finally {
                        try { out.close(); } catch (Exception ignored) {}
                    }
                }
            }
        }

        JSONObject keysJson = root.optJSONObject("keys");
        if (keysJson != null) {
            for (int env = 0; env <= 2; env++) {
                JSONObject pair = keysJson.optJSONObject(String.valueOf(env));
                if (pair == null) continue;
                String apiKey = pair.optString("apiKey", "").trim();
                String secret = pair.optString("secret", "").trim();
                if (apiKey.isEmpty() || secret.isEmpty()) continue;
                try { ApiKeyStore.save(context, apiKey, secret, env); } catch (Exception ignored) {}
            }
        }
    }

    private static void clearJsonDir(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File file : list) {
            if (file.isFile() && (file.getName().endsWith(".json") || file.getName().endsWith(".sig"))) file.delete();
        }
    }

    /** 手机存储里的一份本地备份（MediaStore Download 或 App 专属目录里的文件）。 */
    static final class LocalBackup {
        final String name;
        final Uri uri;
        final String path;
        final long size;
        final long time;

        LocalBackup(String name, Uri uri, String path, long size, long time) {
            this.name = name;
            this.uri = uri;
            this.path = path;
            this.size = size;
            this.time = time;
        }
    }

    /**
     * 一键导出到手机存储，不用系统文件选择器：Android 10+ 经 MediaStore 写 Download/（无需权限），
     * 同时留一份在 App 专属目录 files/backup（不用权限，App 一定能读回）。
     * 返回给人看的位置（如 "Download/binance-copy-alert-backup-….json"）；全失败返回 null。
     */
    static String exportToPhoneStorage(Context context, String json) {
        String name = fileName(System.currentTimeMillis());
        byte[] data;
        try { data = json.getBytes("UTF-8"); } catch (Exception e) { return null; }
        String where = null;
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                ContentResolver resolver = context.getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                values.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/");
                Uri item = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (item != null) {
                    OutputStream out = resolver.openOutputStream(item);
                    if (out != null) {
                        try { out.write(data); out.flush(); } finally { try { out.close(); } catch (Exception ignored) {} }
                        where = "Download/" + name;
                    } else {
                        try { resolver.delete(item, null, null); } catch (Exception ignored) {}
                    }
                }
            } catch (Exception ignored) {}
        }
        try {
            File own = context.getExternalFilesDir("backup");
            if (own != null) {
                if (!own.exists()) own.mkdirs();
                File f = new File(own, name);
                FileOutputStream out = new FileOutputStream(f);
                try { out.write(data); } finally { try { out.close(); } catch (Exception ignored) {} }
                if (where == null) where = f.getAbsolutePath();
            }
        } catch (Exception ignored) {}
        if (where == null) {
            try {
                File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (dir != null && (dir.isDirectory() || dir.mkdirs())) {
                    File f = new File(dir, name);
                    FileOutputStream out = new FileOutputStream(f);
                    try { out.write(data); } finally { try { out.close(); } catch (Exception ignored) {} }
                    where = "Download/" + name;
                }
            } catch (Exception ignored) {}
        }
        if (where != null) markLast(context, System.currentTimeMillis());
        return where;
    }

    /** 列出手机存储里的备份文件：MediaStore Download + App 专属 backup 目录 + 公共 Download 直读兜底。 */
    static List<LocalBackup> listLocalBackups(Context context) {
        List<LocalBackup> out = new ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        if (Build.VERSION.SDK_INT >= 29) {
            Cursor c = null;
            try {
                ContentResolver resolver = context.getContentResolver();
                c = resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    new String[] { MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED },
                    MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?", new String[] { "binance-copy-alert-backup%" }, null);
                if (c != null) {
                    int idCol = c.getColumnIndex(MediaStore.MediaColumns._ID);
                    int nameCol = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME);
                    int sizeCol = c.getColumnIndex(MediaStore.MediaColumns.SIZE);
                    int dateCol = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED);
                    while (c.moveToNext()) {
                        String n = nameCol >= 0 ? c.getString(nameCol) : null;
                        if (n == null || !n.endsWith(".json")) continue;
                        long id = idCol >= 0 ? c.getLong(idCol) : -1;
                        Uri uri = id >= 0 ? ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id) : null;
                        long size = sizeCol >= 0 ? c.getLong(sizeCol) : 0;
                        long time = dateCol >= 0 ? c.getLong(dateCol) * 1000L : 0;
                        if (seen.add(n)) out.add(new LocalBackup(n, uri, null, size, time));
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (c != null) try { c.close(); } catch (Exception ignored) {}
            }
        }
        try {
            File own = context.getExternalFilesDir("backup");
            if (own != null && own.isDirectory()) {
                File[] list = own.listFiles();
                if (list != null) {
                    for (File f : list) {
                        if (!f.isFile() || !f.getName().endsWith(".json")) continue;
                        if (seen.add(f.getName())) out.add(new LocalBackup(f.getName(), null, f.getAbsolutePath(), f.length(), f.lastModified()));
                    }
                }
            }
        } catch (Exception ignored) {}
        try {
            File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (dir != null && dir.isDirectory()) {
                File[] list = dir.listFiles();
                if (list != null) {
                    for (File f : list) {
                        String n = f.getName();
                        if (!f.isFile() || !n.startsWith("binance-copy-alert-backup") || !n.endsWith(".json")) continue;
                        if (seen.add(n)) out.add(new LocalBackup(n, null, f.getAbsolutePath(), f.length(), f.lastModified()));
                    }
                }
            }
        } catch (Exception ignored) {}
        Collections.sort(out, new java.util.Comparator<LocalBackup>() {
            @Override public int compare(LocalBackup a, LocalBackup b) {
                return Long.compare(b.time, a.time);
            }
        });
        return out;
    }

    /** 读一份本地备份（优先能直读的文件路径，其次 MediaStore 的 content://）。 */
    static String readLocalBackup(Context context, LocalBackup file) throws Exception {
        if (file.path != null) {
            File f = new File(file.path);
            if (f.isFile()) return readText(f);
        }
        if (file.uri != null) return readFromUri(context, file.uri);
        throw new IllegalStateException("找不到备份文件");
    }

    /** 压缩成可放进剪贴板/聊天窗口的文本口令。 */
    static String toPortable(String json) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        GZIPOutputStream gzip = new GZIPOutputStream(bytes);
        gzip.write(json.getBytes("UTF-8"));
        gzip.close();
        return PREFIX + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
    }

    private static String unzipText(String base64) throws Exception {
        byte[] data = Base64.decode(base64.trim(), Base64.NO_WRAP);
        GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(data));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = gzip.read(buffer)) > 0) out.write(buffer, 0, count);
        gzip.close();
        return new String(out.toByteArray(), "UTF-8");
    }

    static boolean writeToUri(Context context, Uri uri, String json) {
        OutputStream out = null;
        try {
            ContentResolver resolver = context.getContentResolver();
            out = resolver.openOutputStream(uri, "wt");
            if (out == null) out = resolver.openOutputStream(uri);
            if (out == null) return false;
            out.write(json.getBytes("UTF-8"));
            out.flush();
            return true;
        } catch (Exception failed) {
            return false;
        } finally {
            if (out != null) try { out.close(); } catch (Exception ignored) {}
        }
    }

    static String readFromUri(Context context, Uri uri) throws Exception {
        InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) throw new IllegalStateException("打不开文件");
        try {
            return new String(readAll(in), "UTF-8");
        } finally {
            try { in.close(); } catch (Exception ignored) {}
        }
    }

    /** 记住云端文件 URI；能持久授权就返回 true。 */
    static boolean rememberUri(Context context, Uri uri, int flags) {
        boolean persisted = false;
        try {
            int take = flags & (android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                | android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            if (take != 0) {
                context.getContentResolver().takePersistableUriPermission(uri, take);
                persisted = true;
            }
        } catch (Exception ignored) {}
        prefs(context).edit()
            .putString(PREF_URI, uri.toString())
            .putBoolean(PREF_AUTO, persisted)
            .commit();
        return persisted;
    }

    static void markLast(Context context, long at) {
        prefs(context).edit().putString(PREF_LAST, timeText(at)).commit();
    }

    /** 后台自动写回上次记住的云端文件（失败不打扰）。 */
    static void autoBackup(final Context context) {
        final Context app = context.getApplicationContext();
        final SharedPreferences sp = prefs(app);
        if (!sp.getBoolean(PREF_AUTO, false)) return;
        final String uriText = sp.getString(PREF_URI, "");
        if (uriText == null || uriText.isEmpty()) return;
        final boolean withKeys = sp.getBoolean(PREF_KEYS, true);
        Thread thread = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String json = buildJson(app, withKeys);
                    if (writeToUri(app, Uri.parse(uriText), json)) markLast(app, System.currentTimeMillis());
                } catch (Exception ignored) {}
            }
        });
        thread.setDaemon(true);
        thread.start();
    }
}

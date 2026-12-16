package com.April.binancecopyalert;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import android.util.LruCache;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Verified local stock marks and public Binance coin logos. No trading transport, account settings, proxy credentials or
 * BinanceFrontRoute pool/lock are used. Every disk/network/decode operation runs off the UI thread.
 * Unknown or ambiguous instruments deliberately retain the caller's existing letter circle.
 */
final class CoinIcons implements AutoCloseable {
    static final String FRONT = "dobbmei4jnjlh.cloudfront.net";
    static final String WEB = "www.binance.com";
    static final String CDN = "bin.bnbstatic.com";
    static final String FUTURES_PATH = "/fapi/v1/exchangeInfo";
    static final String SYMBOLS_PATH = "/bapi/composite/v1/public/marketing/symbol/list";
    static final String ASSETS_PATH = "/bapi/composite/v1/public/asset/asset/get-asset-logo";
    static final int IMAGE_BYTES = 256 * 1024;
    static final int DISK_IMAGE_BYTES = 64 * 1024;
    static final int MAX_SIDE = 1024;
    static final long DAY = 86_400_000L;
    static final long METADATA_AGE = DAY;
    static final long STALE_METADATA_AGE = 7 * DAY;
    static final long IMAGE_AGE = 30 * DAY;
    static final long MISS_DELAY = 12 * 3_600_000L;
    static final long MAX_RETRY = 6 * 3_600_000L;
    private static final int MAX_PENDING = 48;
    private static final int MAX_WAITERS_PER_SYMBOL = 256;
    private static final int MAX_FAILURES = 128;
    private static final Object DISK_LOCK = new Object(); // Short cache IO only; never a network lock.
    // Generated from official/SOURCES.json, not the older cryptologos drawable set.
    private static final String BUILTINS =
        " ADA APT ARB ATOM AVAX BCH BTC ETC ETH FIL HBAR LINK LTC MATIC NEAR PEPE SEI SHIB SOL SUI TON TRX UNI XLM XMR XRP ";

    private final Context app;
    private final File cacheDir;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Object gate = new Object();
    private final Map<String, List<WeakReference<Badge>>> waiting = new HashMap<>();
    private final LruCache<String, Bitmap> memory = new LruCache<String, Bitmap>(2 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getByteCount(); }
    };
    // Local icons must not queue behind a slow network/metadata request.
    private final ThreadPoolExecutor local = worker("coin-icons-local");
    private final ThreadPoolExecutor remote = worker("coin-icons-network");
    private final LinkedHashMap<String, Failure> failures = new LinkedHashMap<>();
    private final Map<String, Long> routeRetryAt = new HashMap<>(); // Network worker only.
    private volatile boolean closed;
    private volatile Socket activeSocket;
    private boolean diskLoaded;
    private Map<String, String> metadata = new HashMap<>();
    private long metadataAt;
    private long metadataRetryAt;
    private int metadataFailures;

    CoinIcons(Context context) {
        app = context.getApplicationContext();
        cacheDir = new File(app.getCacheDir(), "binance-coin-icons-v1");
    }

    private static ThreadPoolExecutor worker(String name) {
        return new ThreadPoolExecutor(1, 1, 15, TimeUnit.SECONDS,
            new ArrayBlockingQueue<Runnable>(MAX_PENDING), runnable -> {
                Thread t = new Thread(runnable, name);
                t.setPriority(Thread.MIN_PRIORITY);
                t.setDaemon(true);
                return t;
            }, new ThreadPoolExecutor.AbortPolicy());
    }

    /** Called on the UI thread; no disk, DNS, socket or bitmap decoding here. */
    View badge(String rawSymbol, TextView existingPlaceholder) {
        String symbol = normalized(rawSymbol);
        Badge target = new Badge(existingPlaceholder.getContext(), symbol, existingPlaceholder);
        if (closed || symbol.isEmpty()) return target;
        String stock = stockDrawable(symbol);
        Bitmap ready;
        boolean submit = false;
        synchronized (gate) {
            ready = memory.get(symbol);
            if (ready == null) {
                // Old remote misses must not suppress new bundled stock icons.
                Failure failed = stock.isEmpty() ? failures.get(symbol) : null;
                if (failed != null && failed.until > System.currentTimeMillis()) return target;
                List<WeakReference<Badge>> list = waiting.get(symbol);
                if (list == null) {
                    if (waiting.size() >= MAX_PENDING) return target;
                    list = new ArrayList<>();
                    waiting.put(symbol, list);
                    submit = true;
                }
                // Cull detached/rebuilt badges instead of accumulating strong Activity references.
                for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).get() == null) list.remove(i);
                if (list.size() < MAX_WAITERS_PER_SYMBOL) list.add(new WeakReference<>(target));
            }
        }
        if (ready != null) target.show(symbol, ready);
        else if (submit) {
            try {
                boolean useRemote = stock.isEmpty() && builtinAsset(symbol).isEmpty();
                (useRemote ? remote : local).execute(() -> load(symbol, true));
            } catch (RuntimeException rejected) { finish(symbol, null); }
        }
        return target;
    }

    private static final class Badge extends FrameLayout {
        final String symbol;
        final TextView placeholder;
        final ImageView image;
        Badge(Context context, String symbol, TextView placeholder) {
            super(context);
            this.symbol = symbol;
            this.placeholder = placeholder;
            setTag(symbol);
            addView(placeholder, new FrameLayout.LayoutParams(-1, -1));
            image = new ImageView(context);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setAdjustViewBounds(false);
            image.setVisibility(View.GONE);
            addView(image, new FrameLayout.LayoutParams(-1, -1));
        }
        void show(String expectedSymbol, Bitmap bitmap) {
            if (!symbol.equals(expectedSymbol) || !expectedSymbol.equals(getTag())) return;
            image.setImageBitmap(bitmap);
            placeholder.setVisibility(View.GONE);
            image.setVisibility(View.VISIBLE);
        }
    }

    private void load(String symbol, boolean preferBuiltin) {
        Bitmap bitmap = null;
        boolean handedOff = false;
        String stock = stockDrawable(symbol);
        String builtin = stock.isEmpty() && preferBuiltin ? builtinAsset(symbol) : "";
        boolean networkTask = stock.isEmpty() && builtin.isEmpty();
        try {
            if (closed) return;
            if (!networkTask) {
                String name = stock.isEmpty() ? "bn_coin_" + builtin.toLowerCase(Locale.ROOT) : stock;
                int id = app.getResources().getIdentifier(name, "drawable", app.getPackageName());
                if (id != 0) bitmap = decodeResource(id);
                // Missing or corrupt stock art keeps the placeholder; never consult a coin registry.
                if (bitmap == null && stock.isEmpty() && !closed) {
                    // Also works if a dex-only build accidentally omitted the new resources.
                    remote.execute(() -> load(symbol, false));
                    handedOff = true;
                }
            } else {
                loadDiskState();
                synchronized (gate) {
                    Failure f = failures.get(symbol);
                    if (f != null && f.until > System.currentTimeMillis()) return;
                }
                refreshMetadata();
                if (closed) return;
                String url = metadata.get(symbol); // Exact contract identity, not a fuzzy ticker match.
                // 新上架的合约不用等满一天缓存：没命中且元数据已旧，就立刻刷一次再查。
                if (url == null && metadataAt > 0
                        && System.currentTimeMillis() - metadataAt > 3_600_000L) {
                    metadataAt = 0;
                    refreshMetadata();
                    if (closed) return;
                    url = metadata.get(symbol);
                }
                if (url == null) { fail(symbol, true); return; }
                File disk = iconFile(symbol, url);
                byte[] bytes = readFile(disk, DISK_IMAGE_BYTES, IMAGE_AGE);
                if (bytes != null) bitmap = decode(bytes, "image/png");
                if (bitmap == null) {
                    URI uri = new URI(url);
                    Response response = fetch(CDN, uri.getRawPath(), IMAGE_BYTES, true);
                    if (response.status != 200) throw new IOException("Logo HTTP " + response.status);
                    bitmap = decode(response.body, response.type);
                    if (bitmap == null) throw new IOException("Invalid/unsupported logo");
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    if (bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                            && out.size() <= DISK_IMAGE_BYTES) writeFile(disk, out.toByteArray());
                    trimDisk();
                }
                if (bitmap != null) {
                    synchronized (gate) { failures.remove(symbol); }
                    saveFailures();
                }
            }
        } catch (Exception | OutOfMemoryError failed) {
            if (!closed && networkTask) fail(symbol, false);
        } finally { if (!handedOff) finish(symbol, bitmap); }
    }

    private void finish(String symbol, Bitmap bitmap) {
        List<WeakReference<Badge>> recipients;
        synchronized (gate) {
            recipients = waiting.remove(symbol);
            if (bitmap != null && !closed) memory.put(symbol, bitmap);
        }
        if (bitmap == null || recipients == null || closed) return;
        ui.post(() -> {
            if (closed) return;
            for (WeakReference<Badge> reference : recipients) {
                Badge target = reference.get();
                if (target != null) target.show(symbol, bitmap);
            }
        });
    }

    @Override public void close() {
        closed = true;
        local.shutdownNow();
        remote.shutdownNow();
        Socket socket = activeSocket;
        if (socket != null) try { socket.close(); } catch (IOException ignored) {}
        ui.removeCallbacksAndMessages(null);
        synchronized (gate) { waiting.clear(); memory.evictAll(); failures.clear(); }
    }

    static String normalized(String value) {
        if (value == null) return "";
        String symbol = value.trim().toUpperCase(Locale.ROOT);
        // 币安偶尔用中文当交易代码（例如 牛来USDT），不能只放行 ASCII。
        return symbol.matches("[\\p{L}\\p{N}]{1,40}") ? symbol : "";
    }

    static String baseOf(String symbol) {
        String value = normalized(symbol);
        for (String quote : new String[] { "USDT", "USDC", "BUSD", "USD", "PERP" })
            if (value.length() > quote.length() && value.endsWith(quote))
                return value.substring(0, value.length() - quote.length());
        return value;
    }

    // Exact normalized TradFi contracts only, not spot/bStocks aliases. See stock15/SOURCES.json.
    private static String stockDrawable(String symbol) {
        switch (symbol) {
            case "ANTUSDT": return "stock_ant"; // Anthropic (EQUITY), never Aragon
            case "NVDAUSDT": return "stock_nvda";
            case "SOXLUSDT": return "stock_soxl"; // Direxion (issuer)
            case "MUUSDT": return "stock_mu";
            case "SNDKUSDT": return "stock_sndk";
            case "SKHYNIXUSDT": return "stock_skhynix";
            case "ZHIPUUSDT": return "stock_zhipu";
            case "MINIMAXUSDT": return "stock_minimax";
            case "XAUUSDT": return "stock_xau"; // 黄金（TradFi），不是 XAUT 代币
            case "CLUSDT": return "stock_cl"; // WTI 原油（TradFi）
            case "TSMUSDT": return "stock_tsm"; // 台积电 ADR
            case "AMDUSDT": return "stock_amd"; // AMD
            default: return "";
        }
    }

    static String builtinAsset(String symbol) {
        String base = baseOf(symbol);
        if (base.isEmpty()) return "";
        if (BUILTINS.contains(" " + base + " ")) return base;
        // 1000PEPE / 1000000MOG 这类面值合约，图标就是标的币本身。
        for (String prefix : new String[] { "1000000", "100000", "1000" }) {
            if (base.startsWith(prefix) && base.length() > prefix.length()) {
                String underlying = base.substring(prefix.length());
                if (BUILTINS.contains(" " + underlying + " ")) return underlying;
            }
        }
        return "";
    }

    /** Only the exact official CDN and known image path families; never arbitrary redirects. */
    static String safeImageUrl(String raw) {
        if (raw == null || raw.length() > 512) return "";
        try {
            URI u = new URI(raw);
            String path = u.getRawPath();
            if (!"https".equals(u.getScheme()) || !CDN.equals(u.getHost())
                    || u.getRawUserInfo() != null || u.getRawQuery() != null || u.getRawFragment() != null
                    || (u.getPort() != -1 && u.getPort() != 443) || path == null
                    || !(path.startsWith("/image/") || path.startsWith("/images/"))
                    || !path.matches("/[A-Za-z0-9_./-]+") || path.contains("..")) return "";
            return u.toASCIIString();
        } catch (Exception invalid) { return ""; }
    }

    /**
     * Futures identity is authoritative. In particular, today's ANTUSDT is EQUITY (TradFi),
     * whereas the general asset-logo registry's ANT is the old Aragon token. Never join them.
     * NVDAB/ANTB/XAUT/etc. are not aliases for NVDA/ANT/XAU. For remote metadata, non-COIN
     * contracts require an explicit logo attached to THAT exact futures record.
     */
    static Map<String, String> parseMetadata(JSONObject futures, JSONObject marketing, JSONObject assets)
            throws Exception {
        JSONArray contracts = futures.optJSONArray("symbols");
        if (contracts == null || contracts.length() == 0 || contracts.length() > 5000)
            throw new IOException("Invalid futures metadata");
        if (!"000000".equals(marketing.optString("code"))
                || !"000000".equals(assets.optString("code"))) throw new IOException("Metadata API error");
        JSONArray products = marketing.optJSONArray("data"), coins = assets.optJSONArray("data");
        if (products == null || coins == null || products.length() > 5000 || coins.length() > 6000)
            throw new IOException("Invalid logo metadata");
        Map<String, String> productLogos = new HashMap<>(), assetLogos = new HashMap<>();
        for (int i = 0; i < products.length(); i++) {
            JSONObject item = products.optJSONObject(i);
            if (item == null) continue;
            String symbol = normalized(item.optString("symbol"));
            String base = normalized(item.optString("baseAsset", item.optString("name")));
            String url = safeImageUrl(item.optString("logo"));
            if (!symbol.isEmpty() && !base.isEmpty() && base.equals(baseOf(symbol)) && !url.isEmpty())
                putUnambiguous(productLogos, symbol, url);
        }
        for (int i = 0; i < coins.length(); i++) {
            JSONObject item = coins.optJSONObject(i);
            if (item == null) continue;
            String asset = normalized(item.optString("asset"));
            String url = safeImageUrl(item.optString("pic"));
            if (!asset.isEmpty() && !url.isEmpty()) putUnambiguous(assetLogos, asset, url);
        }
        Map<String, String> result = new HashMap<>();
        java.util.Set<String> seen = new java.util.HashSet<>(), duplicate = new java.util.HashSet<>();
        for (int i = 0; i < contracts.length(); i++) {
            JSONObject item = contracts.optJSONObject(i);
            if (item != null) {
                String key = normalized(item.optString("symbol"));
                if (!seen.add(key)) duplicate.add(key);
            }
        }
        for (int i = 0; i < contracts.length(); i++) {
            JSONObject contract = contracts.optJSONObject(i);
            if (contract == null) continue;
            String symbol = normalized(contract.optString("symbol"));
            String base = normalized(contract.optString("baseAsset"));
            if (symbol.isEmpty() || base.isEmpty() || duplicate.contains(symbol) || !base.equals(baseOf(symbol))) continue;
            String url = safeImageUrl(contract.optString("logo"));
            if (url.isEmpty()) url = safeImageUrl(contract.optString("logoUrl"));
            if (url.isEmpty() && "COIN".equals(contract.optString("underlyingType"))) {
                url = productLogos.get(symbol);
                if (url == null || url.isEmpty()) url = assetLogos.get(base);
            }
            if (url != null && !url.isEmpty()) putUnambiguous(result, symbol, url);
        }
        result.values().removeAll(Collections.singleton(""));
        return result;
    }

    private static void putUnambiguous(Map<String, String> map, String key, String url) {
        String old = map.get(key);
        map.put(key, old == null || old.equals(url) ? url : "");
    }

    private void loadDiskState() {
        if (diskLoaded) return;
        diskLoaded = true;
        cacheDir.mkdirs();
        long now = System.currentTimeMillis();
        try {
            byte[] bytes = readFile(new File(cacheDir, "metadata.json"), 512 * 1024, STALE_METADATA_AGE);
            if (bytes != null) {
                JSONObject saved = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
                long at = saved.optLong("at");
                JSONObject entries = saved.optJSONObject("logos");
                if (saved.optInt("v") == 1 && at <= now && now - at <= STALE_METADATA_AGE
                        && entries != null && entries.length() <= 5000) {
                    java.util.Iterator<String> keys = entries.keys();
                    while (keys.hasNext()) {
                        String key = keys.next();
                        String url = safeImageUrl(entries.optString(key));
                        if (key.equals(normalized(key)) && !url.isEmpty()) metadata.put(key, url);
                    }
                    metadataAt = at;
                }
            }
            bytes = readFile(new File(cacheDir, "failures.json"), 48 * 1024, MISS_DELAY);
            if (bytes != null) {
                JSONObject saved = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
                JSONArray array = saved.optJSONArray("items");
                metadataRetryAt = validRetry(saved.optLong("metadataRetryAt"), now, MAX_RETRY);
                metadataFailures = Math.min(8, Math.max(0, saved.optInt("metadataFailures")));
                if (array != null) for (int i = 0; i < Math.min(array.length(), MAX_FAILURES); i++) {
                    JSONObject item = array.optJSONObject(i);
                    if (item == null) continue;
                    String key = normalized(item.optString("symbol"));
                    long until = validRetry(item.optLong("until"), now, MISS_DELAY);
                    if (!key.isEmpty() && until > now) synchronized (gate) {
                        failures.put(key, new Failure(Math.min(8, Math.max(1, item.optInt("attempt"))), until));
                    }
                }
            }
        } catch (Exception ignored) { /* Corrupt/obsolete cache is not authoritative. */ }
    }

    static long validRetry(long until, long now, long maximum) {
        return until > now && until - now <= maximum ? until : 0;
    }

    static long retryDelay(int attempts) {
        return Math.min(MAX_RETRY, 15 * 60_000L * (1L << Math.min(5, Math.max(0, attempts - 1))));
    }

    private void refreshMetadata() throws Exception {
        long now = System.currentTimeMillis();
        if (metadataAt > 0 && now - metadataAt < METADATA_AGE) return;
        if (now < metadataRetryAt) {
            if (metadataAt == 0) throw new IOException("Metadata unavailable; retry backed off");
            return;
        }
        try {
            JSONObject futures = json(FUTURES_PATH, 2 * 1024 * 1024);
            JSONObject products = json(SYMBOLS_PATH, 1536 * 1024);
            JSONObject assets = json(ASSETS_PATH, 512 * 1024);
            Map<String, String> parsed = parseMetadata(futures, products, assets);
            if (closed) return;
            metadata = parsed;
            metadataAt = now;
            metadataFailures = 0;
            metadataRetryAt = 0;
            JSONObject saved = new JSONObject();
            saved.put("v", 1); saved.put("at", now); saved.put("logos", new JSONObject(metadata));
            writeFile(new File(cacheDir, "metadata.json"), saved.toString().getBytes(StandardCharsets.UTF_8));
            saveFailures();
        } catch (Exception failure) {
            metadataFailures = Math.min(8, metadataFailures + 1);
            metadataRetryAt = now + retryDelay(metadataFailures);
            saveFailures();
            // A recent, previously validated exact mapping may still be used offline.
            if (metadata.isEmpty()) throw failure;
        }
    }

    private JSONObject json(String path, int cap) throws Exception {
        Response response = fetch(WEB, path, cap, false);
        if (response.status != 200 || !"application/json".equals(mime(response.type)))
            throw new IOException("Invalid metadata response");
        return new JSONObject(new String(response.body, StandardCharsets.UTF_8));
    }

    private static final class Failure {
        final int attempts;
        final long until;
        Failure(int attempts, long until) { this.attempts = attempts; this.until = until; }
    }

    private void fail(String symbol, boolean missing) {
        long now = System.currentTimeMillis();
        synchronized (gate) {
            Failure old = failures.remove(symbol);
            int attempt = Math.min(8, old == null ? 1 : old.attempts + 1);
            failures.put(symbol, new Failure(attempt, now + (missing ? MISS_DELAY : retryDelay(attempt))));
            while (failures.size() > MAX_FAILURES) failures.remove(failures.keySet().iterator().next());
        }
        saveFailures();
    }

    private void saveFailures() {
        if (closed) return;
        try {
            JSONObject out = new JSONObject();
            JSONArray array = new JSONArray();
            synchronized (gate) {
                for (Map.Entry<String, Failure> entry : failures.entrySet()) {
                    JSONObject item = new JSONObject();
                    item.put("symbol", entry.getKey()); item.put("attempt", entry.getValue().attempts);
                    item.put("until", entry.getValue().until); array.put(item);
                }
            }
            out.put("items", array); out.put("metadataRetryAt", metadataRetryAt);
            out.put("metadataFailures", metadataFailures);
            writeFile(new File(cacheDir, "failures.json"), out.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
    }

    private File iconFile(String symbol, String url) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest((symbol + "\n" + url)
            .getBytes(StandardCharsets.UTF_8));
        StringBuilder name = new StringBuilder();
        for (byte b : hash) name.append(String.format(Locale.ROOT, "%02x", b & 255));
        return new File(cacheDir, name + ".png");
    }

    private static byte[] readFile(File file, int cap, long age) {
        synchronized (DISK_LOCK) {
            long now = System.currentTimeMillis(), modified = file.lastModified();
            if (!file.isFile() || file.length() == 0 || file.length() > cap
                    || modified > now || now - modified > age) return null;
            try (InputStream in = new FileInputStream(file)) { return limitedRead(in, cap, Long.MAX_VALUE); }
            catch (IOException ignored) { return null; }
        }
    }

    private void writeFile(File file, byte[] bytes) {
        if (closed) return;
        synchronized (DISK_LOCK) {
            AtomicFile atomic = new AtomicFile(file);
            FileOutputStream stream = null;
            try {
                cacheDir.mkdirs(); stream = atomic.startWrite(); stream.write(bytes); atomic.finishWrite(stream);
            } catch (Exception failed) { if (stream != null) atomic.failWrite(stream); }
        }
    }

    private void trimDisk() {
        synchronized (DISK_LOCK) {
            File[] files = cacheDir.listFiles(file -> file.getName().matches("[a-f0-9]{64}\\.png"));
            if (files == null) return;
            Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
            long total = 0;
            for (int i = 0; i < files.length; i++) {
                total += files[i].length();
                if (i >= 128 || total > 8 * 1024 * 1024L
                        || System.currentTimeMillis() - files[i].lastModified() > IMAGE_AGE) files[i].delete();
            }
        }
    }

    static String mime(String value) {
        return value == null ? "" : value.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
    }

    static boolean imageSignature(byte[] data, String type) {
        String m = mime(type);
        return ("image/png".equals(m) || "image/jpeg".equals(m) || "image/webp".equals(m))
            && !actualImageType(data).isEmpty();
    }

    private static String actualImageType(byte[] data) {
        if (data == null || data.length < 12 || data.length > IMAGE_BYTES) return "";
        if (data[0] == (byte) 137 && data[1] == 80 && data[2] == 78 && data[3] == 71
                && data[4] == 13 && data[5] == 10 && data[6] == 26 && data[7] == 10) return "image/png";
        if (data[0] == (byte) 255 && data[1] == (byte) 216 && data[2] == (byte) 255) return "image/jpeg";
        if (data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') return "image/webp";
        return "";
    }

    static boolean safeBounds(int width, int height) {
        return width >= 8 && height >= 8 && width <= MAX_SIDE && height <= MAX_SIDE
            && (long) width * height <= 1_048_576 && width <= 4L * height && height <= 4L * width;
    }

    private static Bitmap decode(byte[] bytes, String type) {
        if (!imageSignature(bytes, type)) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        // The official SUI .jpg currently has image/jpeg headers but verified PNG bytes.
        // Whitelist the HTTP raster MIME, then verify the actual signature against the decoder.
        if (!safeBounds(bounds.outWidth, bounds.outHeight)
                || !actualImageType(bytes).equals(mime(bounds.outMimeType))) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false; opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        while (Math.max(bounds.outWidth, bounds.outHeight) / Math.max(1, opts.inSampleSize) > 192)
            opts.inSampleSize = Math.max(1, opts.inSampleSize) * 2;
        return resized(BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts));
    }

    private Bitmap decodeResource(int resource) {
        BitmapFactory.Options bounds = new BitmapFactory.Options(); bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeResource(app.getResources(), resource, bounds);
        if (!safeBounds(bounds.outWidth, bounds.outHeight)) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options(); opts.inScaled = false;
        return resized(BitmapFactory.decodeResource(app.getResources(), resource, opts));
    }

    private static Bitmap resized(Bitmap source) {
        if (source == null) return null;
        int side = Math.max(source.getWidth(), source.getHeight());
        if (side <= 192) return source;
        int width = Math.max(1, Math.round(source.getWidth() * 192f / side));
        int height = Math.max(1, Math.round(source.getHeight() * 192f / side));
        Bitmap small = Bitmap.createScaledBitmap(source, width, height, true);
        if (small != source) source.recycle();
        return small;
    }

    private Response fetch(String authority, String path, int cap, boolean image) throws IOException {
        IOException last = new IOException("Icon route cooling down");
        for (String tlsHost : new String[] { FRONT, authority }) {
            if (closed || Thread.currentThread().isInterrupted()) throw new IOException("Icons closed");
            String key = tlsHost + "/" + authority;
            long now = System.currentTimeMillis();
            Long retry = routeRetryAt.get(key);
            if (retry != null && retry > now) continue;
            try {
                Response result = wire(tlsHost, authority, path, cap, image, new SocketOwner() {
                    @Override public void opened(Socket socket) throws IOException {
                        activeSocket = socket;
                        if (closed) { socket.close(); throw new IOException("Icons closed"); }
                    }
                    @Override public void released(Socket socket) { if (activeSocket == socket) activeSocket = null; }
                });
                routeRetryAt.remove(key);
                return result;
            } catch (IOException failure) {
                last = failure;
                routeRetryAt.put(key, now + 15 * 60_000L);
            }
        }
        throw last;
    }

    interface SocketOwner {
        void opened(Socket socket) throws IOException;
        void released(Socket socket);
    }
    static final class Response {
        final int status;
        final String type;
        final byte[] body;
        Response(int status, String type, byte[] body) { this.status = status; this.type = type; this.body = body; }
    }

    /** One disposable TLS connection; endpoint identification AND the platform trust store stay on. */
    static Response wire(String tlsHost, String authority, String path, int cap, boolean image, SocketOwner owner)
            throws IOException {
        if (!(WEB.equals(authority) || CDN.equals(authority))
                || !(FRONT.equals(tlsHost) || authority.equals(tlsHost))
                || path == null || !path.matches("/[A-Za-z0-9_./-]+") || path.contains("..")
                || cap <= 0 || cap > 2 * 1024 * 1024) throw new IOException("Icon authority/path denied");
        if (WEB.equals(authority) && !(FUTURES_PATH.equals(path) || SYMBOLS_PATH.equals(path) || ASSETS_PATH.equals(path)))
            throw new IOException("Metadata path denied");
        if (CDN.equals(authority) && safeImageUrl("https://" + CDN + path).isEmpty())
            throw new IOException("Image path denied");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        Socket raw = new Socket();
        try {
            if (owner != null) owner.opened(raw);
            raw.connect(new InetSocketAddress(tlsHost, 443), 3500);
            raw.setSoTimeout(remainingMillis(deadline));
            SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            try (SSLSocket tls = (SSLSocket) factory.createSocket(raw, tlsHost, 443, true)) {
                if (owner != null) owner.opened(tls);
                SSLParameters parameters = tls.getSSLParameters();
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                parameters.setServerNames(Collections.singletonList(new SNIHostName(tlsHost)));
                tls.setSSLParameters(parameters);
                tls.setSoTimeout(remainingMillis(deadline));
                tls.startHandshake();
                String headers = "GET " + path + " HTTP/1.1\r\nHost: " + authority
                    + "\r\nAccept: " + (image ? "image/png,image/jpeg,image/webp" : "application/json")
                    + "\r\nAccept-Encoding: identity\r\nUser-Agent: BinanceCopyAlert-CoinIcons/1\r\nConnection: close\r\n\r\n";
                tls.getOutputStream().write(headers.getBytes(StandardCharsets.US_ASCII));
                tls.getOutputStream().flush();
                tls.setSoTimeout(remainingMillis(deadline));
                try {
                    return readResponse(new BufferedInputStream(tls.getInputStream(), 8192), cap, deadline);
                } finally { if (owner != null) owner.released(tls); }
            }
        } finally {
            try { raw.close(); } catch (IOException ignored) {}
            if (owner != null) owner.released(raw);
        }
    }

    private static int remainingMillis(long deadline) throws IOException {
        long remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
        if (remaining <= 0 || Thread.currentThread().isInterrupted()) throw new IOException("Icon deadline/cancelled");
        return (int) Math.max(1, Math.min(5000, remaining));
    }

    static Response readResponse(InputStream in, int cap, long deadline) throws IOException {
        String status = line(in, 4096, deadline);
        if (!status.matches("HTTP/1\\.[01] [1-5][0-9][0-9]( .*)?")) throw new IOException("Bad HTTP status");
        int code = Integer.parseInt(status.substring(9, 12));
        Map<String, String> headers = new HashMap<>();
        int bytes = status.length(), count = 0;
        for (;;) {
            String line = line(in, 4096, deadline);
            bytes += line.length() + 2;
            if (bytes > 24 * 1024 || ++count > 100) throw new IOException("HTTP header budget");
            if (line.isEmpty()) break;
            int colon = line.indexOf(':');
            if (colon < 1) throw new IOException("Bad HTTP header");
            String name = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();
            if (headers.containsKey(name) && ("content-length".equals(name) || "transfer-encoding".equals(name)
                    || "content-type".equals(name))) throw new IOException("Ambiguous HTTP framing/type");
            headers.put(name, value);
        }
        String encoding = headers.get("content-encoding");
        if (encoding != null && !"identity".equalsIgnoreCase(encoding)) throw new IOException("Compressed response denied");
        String length = headers.get("content-length"), transfer = headers.get("transfer-encoding");
        byte[] body;
        if (transfer != null) {
            if (length != null || !"chunked".equalsIgnoreCase(transfer)) throw new IOException("Bad transfer encoding");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (int chunks = 0; ; chunks++) {
                if (chunks > 8192) throw new IOException("Chunk count budget");
                String size = line(in, 128, deadline).split(";", 2)[0];
                if (!size.matches("[a-fA-F0-9]{1,8}")) throw new IOException("Bad chunk size");
                long n = Long.parseLong(size, 16);
                if (n > cap - out.size()) throw new IOException("HTTP body budget");
                if (n == 0) {
                    int trailer = 0;
                    for (;;) {
                        String tail = line(in, 4096, deadline); trailer += tail.length() + 2;
                        if (trailer > 8192) throw new IOException("Trailer budget");
                        if (tail.isEmpty()) break;
                    }
                    break;
                }
                copyExact(in, out, (int) n, deadline);
                if (!line(in, 2, deadline).isEmpty()) throw new IOException("Bad chunk terminator");
            }
            body = out.toByteArray();
        } else if (length != null) {
            if (!length.matches("[0-9]{1,10}")) throw new IOException("Bad content length");
            long n = Long.parseLong(length);
            if (n > cap) throw new IOException("HTTP body budget");
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) n);
            copyExact(in, out, (int) n, deadline); body = out.toByteArray();
        } else { body = limitedRead(in, cap, deadline); }
        return new Response(code, headers.get("content-type"), body);
    }

    private static String line(InputStream in, int max, long deadline) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        boolean cr = false;
        for (;;) {
            remainingMillis(deadline);
            int b = in.read();
            if (b < 0) throw new IOException("Truncated HTTP line");
            if (cr) {
                if (b != '\n') throw new IOException("Bad HTTP newline");
                return new String(out.toByteArray(), StandardCharsets.ISO_8859_1);
            }
            if (b == '\r') cr = true;
            else { if (b == '\n' || out.size() >= max) throw new IOException("HTTP line budget/newline"); out.write(b); }
        }
    }

    private static void copyExact(InputStream in, ByteArrayOutputStream out, int count, long deadline) throws IOException {
        byte[] buffer = new byte[8192];
        while (count > 0) {
            remainingMillis(deadline);
            int n = in.read(buffer, 0, Math.min(count, buffer.length));
            if (n < 0) throw new IOException("Truncated HTTP body");
            if (n == 0) continue;
            out.write(buffer, 0, n); count -= n;
        }
    }

    private static byte[] limitedRead(InputStream in, int cap, long deadline) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (;;) {
            if (deadline != Long.MAX_VALUE) remainingMillis(deadline);
            int n = in.read(buffer, 0, Math.min(buffer.length, cap - out.size() + 1));
            if (n < 0) return out.toByteArray();
            if (out.size() + n > cap) throw new IOException("Byte budget");
            out.write(buffer, 0, n);
        }
    }
}

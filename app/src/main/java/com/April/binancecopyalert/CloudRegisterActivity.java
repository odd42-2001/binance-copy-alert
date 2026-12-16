package com.April.binancecopyalert;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import android.webkit.CookieManager;
import android.webkit.WebView;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;

import org.json.JSONObject;

/**
 * 坚果云登录 / 注册页：在 App 内嵌的坚果云页面完成登录或注册，不跳出到外部浏览器。
 * 独立 Activity 窗口里的 WebView 才能正常弹出输入法。
 * 登录后点「我已登录 · 一键完成」：用 WebView 的登录 Cookie 自动生成应用密码，
 * 把结果返回给 MainActivity，由它完成云同步登录（用户不用手动去找应用密码）。
 */
public final class CloudRegisterActivity extends Activity {

    private static final String SIGNUP_URL = "https://www.jianguoyun.com/d/login#signup";
    private static final String COOKIE_URL = "https://www.jianguoyun.com";
    private static final String GEN_ASP_URL = "https://www.jianguoyun.com/d/ajax/userop/generateAsp";

    static final String EXTRA_EMAIL = "auto_email";
    static final String EXTRA_PWD = "auto_pwd";

    private WebView web;
    private TextView autoBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        int mode = prefs.getInt(MainActivity.PREF_THEME, MainActivity.THEME_SYSTEM);
        boolean dark = mode == MainActivity.THEME_DARK || (mode == MainActivity.THEME_SYSTEM
            && (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES);
        Miuix.dark = dark;
        int bg = Miuix.surface();
        int ink = Miuix.onSurface();
        int ink2 = Miuix.onSecondaryVariant();
        int primary = Miuix.primary();
        int soft = Miuix.secondaryVariant();

        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | (dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));

        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Miuix.haze(this));
        root.setPadding(dp(16), dp(22), dp(16), dp(14));
        setContentView(root);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = new TextView(this);
        back.setText("‹ 返回");
        back.setTextSize(15);
        back.setTextColor(ink2);
        back.setPadding(dp(2), dp(10), dp(12), dp(10));
        back.setClickable(true);
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(-2, -2));

        TextView title = new TextView(this);
        title.setText("登录 / 注册云同步账号（坚果云）");
        title.setTextSize(17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(ink);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        TextView steps = new TextView(this);
        steps.setText("1. 在上面的页面登录或注册坚果云账号（页面内嵌在 App 里，不会跳出）。\n"
            + "2. 登录后点下方「我已登录 · 一键完成」：自动生成应用密码并登录云同步，不用手动找应用密码。");
        steps.setTextSize(12);
        steps.setTextColor(ink2);
        steps.setPadding(0, dp(8), 0, dp(8));
        root.addView(steps, new LinearLayout.LayoutParams(-1, -2));

        web = new WebView(this);
        android.webkit.WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        web.setBackgroundColor(0xFFFFFFFF);
        web.setWebViewClient(new android.webkit.WebViewClient() {});
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1f));
        web.loadUrl(SIGNUP_URL);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);

        TextView reload = makeButton("刷新页面", soft, ink2);
        buttons.addView(reload, new LinearLayout.LayoutParams(0, dp(46), 1f));
        reload.setOnClickListener(v -> web.loadUrl(SIGNUP_URL));

        autoBtn = makeButton("我已登录 · 一键完成", primary, dark ? 0xFF0B0C0E : 0xFFFFFFFF);
        LinearLayout.LayoutParams ab = new LinearLayout.LayoutParams(0, dp(46), 2f);
        ab.leftMargin = dp(8);
        buttons.addView(autoBtn, ab);
        autoBtn.setOnClickListener(v -> autoFinish());

        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = dp(10);
        root.addView(buttons, bp);
    }

    @Override protected void onResume() {
        super.onResume();
        refreshAutoButton();
    }

    /** 刷新底部按钮文字：WebView 里已有坚果云登录 Cookie 时直接提示可一键完成。 */
    private void refreshAutoButton() {
        if (autoBtn == null) return;
        String cookie = CookieManager.getInstance().getCookie(COOKIE_URL);
        boolean logged = cookie != null && cookieValue(cookie, "dlr") != null;
        autoBtn.setText(logged ? "已检测到登录 · 一键完成" : "我已登录 · 一键完成");
    }

    /** 用 WebView 内的坚果云登录状态自动生成一个应用密码，然后返回给 MainActivity 完成登录。 */
    private void autoFinish() {
        if (autoBtn != null) autoBtn.setEnabled(false);
        new Thread(() -> {
            try {
                String cookie = CookieManager.getInstance().getCookie(COOKIE_URL);
                if (cookie == null || cookieValue(cookie, "dlr") == null) {
                    throw new IOException("还没检测到坚果云登录状态：请先在上面的页面登录（或注册）坚果云账号");
                }
                String email = cookieValue(cookie, "umn");
                if (email == null || email.isEmpty()) {
                    throw new IOException("没读到坚果云账号邮箱，请刷新页面后重试");
                }
                email = URLDecoder.decode(email, "UTF-8");
                String credential = generateAppPassword(cookie);
                final Intent result = new Intent();
                result.putExtra(EXTRA_EMAIL, email);
                result.putExtra(EXTRA_PWD, credential);
                runOnUiThread(() -> {
                    setResult(RESULT_OK, result);
                    finish();
                });
            } catch (Exception failed) {
                final String msg = failed.getMessage() == null
                    ? failed.getClass().getSimpleName() : failed.getMessage();
                runOnUiThread(() -> {
                    if (autoBtn != null) autoBtn.setEnabled(true);
                    Toast.makeText(CloudRegisterActivity.this, msg, Toast.LENGTH_LONG).show();
                });
            }
        }, "cloud-auto-login").start();
    }

    /** 调用坚果云网页登录态下的 generateAsp 接口生成应用密码。 */
    private String generateAppPassword(String cookie) throws Exception {
        String[] names = { "binance-copy-alert", "binance-copy-" + (1000 + (int) (Math.random() * 9000)) };
        String lastError = "生成应用密码失败";
        for (String name : names) {
            HttpURLConnection conn = (HttpURLConnection) new URL(GEN_ASP_URL).openConnection();
            try {
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(15000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                conn.setRequestProperty("Cookie", cookie);
                conn.setRequestProperty("X-Requested-With", "XMLHttpRequest");
                conn.setRequestProperty("Origin", "https://www.jianguoyun.com");
                conn.setRequestProperty("Referer", "https://www.jianguoyun.com/d/account");
                byte[] body = ("asp_name=" + URLEncoder.encode(name, "UTF-8")).getBytes("UTF-8");
                conn.setFixedLengthStreamingMode(body.length);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(body);
                }
                int code = conn.getResponseCode();
                InputStream in = code == 200 ? conn.getInputStream() : conn.getErrorStream();
                String text = readAll(in);
                if (code == 200) {
                    try {
                        JSONObject json = new JSONObject(text);
                        String credential = json.optString("credential", "");
                        if (!credential.isEmpty()) return credential;
                        lastError = "坚果云没有返回应用密码：" + shortText(text);
                    } catch (Exception parseFailed) {
                        lastError = "登录状态可能已过期，请刷新页面重新登录后再试";
                    }
                } else {
                    lastError = "生成应用密码失败（HTTP " + code + "）" + shortText(text);
                }
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException(lastError);
    }

    private static String cookieValue(String cookie, String name) {
        if (cookie == null) return null;
        for (String part : cookie.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            if (part.substring(0, eq).trim().equals(name)) return part.substring(eq + 1).trim();
        }
        return null;
    }

    private static String shortText(String text) {
        if (text == null) return "";
        String oneLine = text.replace('\n', ' ').trim();
        return oneLine.length() > 60 ? oneLine.substring(0, 60) + "…" : oneLine;
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        try {
            while ((count = in.read(buffer)) > 0) out.write(buffer, 0, count);
        } finally {
            try { in.close(); } catch (Exception ignored) {}
        }
        return new String(out.toByteArray(), "UTF-8");
    }

    private TextView makeButton(String label, int bgColor, int fgColor) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(14);
        view.setTextColor(fgColor);
        view.setGravity(Gravity.CENTER);
        view.setClickable(true);
        view.setBackground(fill(bgColor, 999));
        return view;
    }

    private android.graphics.drawable.Drawable fill(int color, float radiusDp) {
        return Miuix.squircle(color, radiusDp, this);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    public void onBackPressed() {
        finish();
    }
}

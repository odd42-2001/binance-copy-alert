// Copyright 2026, binance-copy-alert contributors
// SPDX-License-Identifier: Apache-2.0

package com.April.binancecopyalert;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Miuix（HyperOS 设计语言）主题层。
 *
 * 色值取自 compose-miuix-ui/miuix 的 lightColorScheme / darkColorScheme 默认值；
 * 形状按 miuix-squircle 的 SquircleGeometry 逐项复刻（Extension=1.1、CIRCULAR_DIAGONAL_INSET=0.29289323），
 * 因此卡片和按钮是超椭圆（squircle）而不是普通圆角矩形 —— 这是 Miuix 视觉辨识度的关键。
 *
 * 这个类不依赖 Compose：用 Android Path + Drawable 实现同样的轮廓与配色，
 * 让纯 View 的界面也能长出 Miuix 的形状。
 */
final class Miuix {

    private Miuix() {}

    // ---- miuix-squircle 常量 ----
    /** 最大圆角跨度相对 cornerRadius 的比例：1.0 = 正圆弧，1.1 = 连续曲率圆角。 */
    private static final float EXTENSION = 1.1f;
    /** 圆弧 45° 点的内缩量，用于反解平滑指数。 */
    private static final float CIRCULAR_DIAGONAL_INSET = 0.29289323f;

    // ---- Miuix 组件尺寸规格 ----
    /** CardDefaults.CornerRadius */
    /** ButtonDefaults.CornerRadius */
    /** ButtonDefaults.MinHeight */
    /** ButtonDefaults.MinWidth */
    /** ButtonDefaults.InsideMargin.horizontal */
    /** ButtonDefaults.InsideMargin.vertical */

    // ---- 色板：lightColorScheme ----
    static final int L_PRIMARY = 0xFF101214;
    static final int L_ERROR = 0xFFC2493E;
    static final int L_ERROR_CONTAINER = 0x14C2493E;
    static final int L_SECONDARY_VARIANT = 0x66FFFFFF;
    static final int L_ON_SECONDARY_VARIANT = 0xFF4A5560;
    static final int L_TERTIARY_CONTAINER = 0x14101214;
    static final int L_SURFACE = 0xFFDCE9F2;
    static final int L_ON_SURFACE = 0xFF101214;
    static final int L_ON_SURFACE_SUMMARY = 0x99000000;
    static final int L_DISABLED_ON_SURFACE = 0xFF8593A0;
    static final int L_SURFACE_CONTAINER = 0xB3FFFFFF;
    static final int L_ON_SURFACE_CONTAINER_VARIANT = 0xFF4A5560;
    static final int L_SURFACE_CONTAINER_HIGH = 0x14101214;
    static final int L_DIVIDER = 0x1A101214;

    // ---- 色板：darkColorScheme ----
    static final int D_PRIMARY = 0xFFF4F7FA;
    static final int D_ERROR = 0xFFE8948A;
    static final int D_ERROR_CONTAINER = 0x1AE8948A;
    static final int D_SECONDARY_VARIANT = 0x0FFFFFFF;
    static final int D_ON_SECONDARY_VARIANT = 0xFFA9B4BE;
    static final int D_TERTIARY_CONTAINER = 0x24FFFFFF;
    static final int D_SURFACE = 0xFF0B0C0E;
    static final int D_ON_SURFACE = 0xFFF4F7FA;
    static final int D_ON_SURFACE_SUMMARY = 0x80FFFFFF;
    static final int D_DISABLED_ON_SURFACE = 0xFF6C7780;
    static final int D_SURFACE_CONTAINER = 0x0FFFFFFF;
    static final int D_ON_SURFACE_CONTAINER_VARIANT = 0xFFA9B4BE;
    static final int D_SURFACE_CONTAINER_HIGH = 0x24FFFFFF;
    static final int D_DIVIDER = 0x14FFFFFF;

    /** 当前是否深色，由 Activity 在 onCreate 决定后写入。 */
    static boolean dark;

    /**
     * Obsidian Mist 的画布：不是纯色，而是一层垂直冷雾（顶部略亮）加两团边缘蓝灰雾。
     * 玻璃卡片靠这层雾「透」出深度；没有它，半透明白卡只是灰色贴纸。
     */
    static Drawable haze(final Context context) {
        return new Drawable() {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas canvas) {
                int w = getBounds().width();
                int h = getBounds().height();
                if (w <= 0 || h <= 0) return;
                int base = dark ? 0xFF0B0C0E : 0xFFDCE9F2;
                int top = dark ? 0xFF1B1D20 : 0xFFEEF4F8;
                int edge = dark ? 0xFF445664 : 0xFFB9CCDA;
                paint.setShader(new LinearGradient(0, 0, 0, h, top, base, Shader.TileMode.CLAMP));
                canvas.drawRect(getBounds(), paint);
                float radius = Math.max(w, h);
                paint.setShader(new RadialGradient(w * 0.10f, h * 0.06f, radius * 0.60f,
                    withAlpha(edge, dark ? 0x46 : 0x59), 0, Shader.TileMode.CLAMP));
                canvas.drawRect(getBounds(), paint);
                paint.setShader(new RadialGradient(w * 0.96f, h * 0.88f, radius * 0.66f,
                    withAlpha(edge, dark ? 0x38 : 0x4D), 0, Shader.TileMode.CLAMP));
                canvas.drawRect(getBounds(), paint);
                paint.setShader(null);
            }
            @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
            @Override public void setColorFilter(android.graphics.ColorFilter filter) {
                paint.setColorFilter(filter); invalidateSelf();
            }
            @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
        };
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    // ---- 语义色访问器：界面只认这些名字，不直接写死色值 ----
    static int primary() { return dark ? D_PRIMARY : L_PRIMARY; }
    static int error() { return dark ? D_ERROR : L_ERROR; }
    static int errorContainer() { return dark ? D_ERROR_CONTAINER : L_ERROR_CONTAINER; }
    static int secondaryVariant() { return dark ? D_SECONDARY_VARIANT : L_SECONDARY_VARIANT; }
    static int onSecondaryVariant() { return dark ? D_ON_SECONDARY_VARIANT : L_ON_SECONDARY_VARIANT; }
    static int tertiaryContainer() { return dark ? D_TERTIARY_CONTAINER : L_TERTIARY_CONTAINER; }
    static int surface() { return dark ? D_SURFACE : L_SURFACE; }
    static int onSurface() { return dark ? D_ON_SURFACE : L_ON_SURFACE; }
    static int onSurfaceSummary() { return dark ? D_ON_SURFACE_SUMMARY : L_ON_SURFACE_SUMMARY; }
    static int disabledOnSurface() { return dark ? D_DISABLED_ON_SURFACE : L_DISABLED_ON_SURFACE; }
    static int surfaceContainer() { return dark ? D_SURFACE_CONTAINER : L_SURFACE_CONTAINER; }
    static int onSurfaceContainerVariant() { return dark ? D_ON_SURFACE_CONTAINER_VARIANT : L_ON_SURFACE_CONTAINER_VARIANT; }
    static int surfaceContainerHigh() { return dark ? D_SURFACE_CONTAINER_HIGH : L_SURFACE_CONTAINER_HIGH; }
    static int dividerLine() { return dark ? D_DIVIDER : L_DIVIDER; }

    // ---- 超椭圆几何：移植 miuix-squircle SquircleGeometry ----

    /**
     * 平滑指数。在圆弧 45° 点上令隐式轮廓各项为 1/2，反解出指数。
     * scale <= 1 时退化为正圆弧（指数 0）。
     */
    private static float smoothingForScale(float scale) {
        if (scale > 1f) {
            float value = (float) (Math.log(0.5f) / Math.log1p(-CIRCULAR_DIAGONAL_INSET / scale) - 2f);
            return Math.max(0f, value);
        }
        return 0f;
    }

    /** 隐式轮廓 qx^ex + qy^ey = 1 在 q 处的另一轴坐标。 */
    private static float cornerHeight(float q, float exponent, float otherExponent) {
        if (q == 0f) return 1f;
        return (float) Math.pow(1f - Math.pow(q, exponent), 1f / otherExponent);
    }

    /** 同一轮廓在 q 处的斜率。 */
    private static float cornerSlope(float q, float height, float exponent, float otherExponent) {
        if (q == 0f) return -0f;
        return (float) (-exponent * Math.pow(q, exponent - 1f)
            / (otherExponent * Math.pow(height, otherExponent - 1f)));
    }

    /**
     * 按 Miuix 的算法把超椭圆轮廓写进 Path。
     * 每个角拆成两半，各自用 3~4 段三次贝塞尔逼近同一条隐式轮廓。
     *
     * @param w 宽（px）
     * @param h 高（px）
     * @param radius 圆角半径（px）
     */
    static void addSquircleRect(Path path, float w, float h, float radius) {
        if (w <= 0f || h <= 0f) return;
        float halfW = w * 0.5f;
        float halfH = h * 0.5f;
        float halfMin = Math.min(halfW, halfH);
        float r = Math.min(Math.max(radius, 0f), halfMin);
        if (r <= 0f) {
            path.addRect(0f, 0f, w, h, Path.Direction.CW);
            return;
        }

        float desiredSpan = r * EXTENSION;
        // 角在短轴上不能吃掉超过一半的可用空间，否则相邻角会互相顶。
        float x = Math.min(desiredSpan, r + (halfW - r) * 0.5f);
        float y = Math.min(desiredSpan, r + (halfH - r) * 0.5f);
        float smoothingX = (x == desiredSpan) ? smoothingForScale(EXTENSION) : smoothingForScale(x / r);
        float smoothingY;
        if (y == x) smoothingY = smoothingX;
        else if (y == desiredSpan) smoothingY = smoothingForScale(EXTENSION);
        else smoothingY = smoothingForScale(y / r);

        float cw = x;
        float ch = y;
        float sx = smoothingX;
        float sy = smoothingY;

        path.moveTo(cw, 0f);
        path.lineTo(w - cw, 0f);
        addCorner(path, w - cw, ch, cw, -ch, sx, sy, true);
        path.lineTo(w, h - ch);
        addCorner(path, w - cw, h - ch, cw, ch, sy, sx, false);
        path.lineTo(cw, h);
        addCorner(path, cw, h - ch, -cw, ch, sx, sy, true);
        path.lineTo(0f, ch);
        addCorner(path, cw, ch, -cw, -ch, sy, sx, false);
        path.close();
    }

    /** 一个角由两半组成，方向反向拼合，保证曲线连续。 */
    private static void addCorner(Path path, float cx, float cy,
                                  float dx, float dy,
                                  float firstSmoothing, float secondSmoothing,
                                  boolean horizontalFirst) {
        if (dx == 0f && dy == 0f) return;
        addCornerHalf(path, cx, cy, dx, dy, firstSmoothing, secondSmoothing, horizontalFirst, false);
        addCornerHalf(path, cx, cy, dx, dy, secondSmoothing, firstSmoothing, !horizontalFirst, true);
    }

    private static void addCornerHalf(Path path, float cx, float cy,
                                      float dx, float dy,
                                      float smoothing, float otherSmoothing,
                                      boolean horizontal, boolean reverse) {
        float exponent = 2f + smoothing;
        float otherExponent = 2f + otherSmoothing;
        float end = (float) Math.pow(0.5f, 1f / exponent);
        float first = end * 0.2f * Math.min(smoothing, 1f);
        int segments = (first > 0f) ? 4 : 3;

        float[] positions = new float[segments + 1];
        for (int i = 0; i <= segments; i++) {
            int step = reverse ? segments - i : i;
            if (step == 0) positions[i] = 0f;
            else if (step == segments) positions[i] = end;
            else positions[i] = first + (end - first) * (step - (segments - 3)) / 3f;
        }

        float q = positions[0];
        float v = cornerHeight(q, exponent, otherExponent);
        float slope = cornerSlope(q, v, exponent, otherExponent);

        for (int i = 1; i <= segments; i++) {
            float nextQ = positions[i];
            float nextV = cornerHeight(nextQ, exponent, otherExponent);
            float nextSlope = cornerSlope(nextQ, nextV, exponent, otherExponent);
            float handle = (nextQ - q) / 3f;
            float u1 = q + handle;
            float u2 = nextQ - handle;
            // 贴着直边的端点和它的控制点要落在同一条水平/垂直线上，曲率才为 0。
            float v1 = (smoothing > 0f && nextQ == 0f) ? nextV : v + handle * slope;
            float v2 = (smoothing > 0f && q == 0f) ? v : nextV - handle * nextSlope;
            if (horizontal) {
                path.cubicTo(cx + dx * u1, cy + dy * v1, cx + dx * u2, cy + dy * v2,
                    cx + dx * nextQ, cy + dy * nextV);
            } else {
                path.cubicTo(cx + dx * v1, cy + dy * u1, cx + dx * v2, cy + dy * u2,
                    cx + dx * nextV, cy + dy * nextQ);
            }
            q = nextQ;
            v = nextV;
            slope = nextSlope;
        }
    }

    // ---- Drawable ----

    /** 超椭圆填充：Miuix 卡片 / 按钮 / 药丸的底面。 */
    static Drawable squircle(final int color, final float radiusDp, final Context context) {
        return new SquircleDrawable(context, color, radiusDp, 0f, 0);
    }

    /**
     * 迷你延迟条：一条很短的波形，柱高就是最近几次的真实往返。
     * 圆角随界面统一走超椭圆轮廓；柱子颜色由调用方按评级给（绿/黄/红）。
     */
    static Drawable spark(final Context context, final int[] values, final int color) {
        return new Drawable() {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override public void draw(Canvas canvas) {
                if (values == null || values.length == 0) return;
                float w = getBounds().width();
                float h = getBounds().height();
                if (w <= 0f || h <= 0f) return;
                float density = context.getResources().getDisplayMetrics().density;
                int count = values.length;
                float gap = Math.max(1f, 1.5f * density);
                float barWidth = Math.max(1.5f * density, (w - gap * (count - 1)) / count);
                long peak = 1L;
                for (int value : values) if (value > peak) peak = value;
                paint.setColor(color);
                int save = canvas.save();
                canvas.translate(getBounds().left, getBounds().top);
                for (int i = 0; i < count; i++) {
                    float ratio = Math.max(0.18f, Math.min(1f, values[i] / (float) peak));
                    float barHeight = h * ratio;
                    float left = i * (barWidth + gap);
                    canvas.drawRoundRect(new RectF(left, h - barHeight, left + barWidth, h),
                        barWidth / 2f, barWidth / 2f, paint);
                }
                canvas.restoreToCount(save);
            }

            @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
            @Override public void setColorFilter(android.graphics.ColorFilter filter) {
                paint.setColorFilter(filter); invalidateSelf();
            }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    /** 超椭圆填充 + 内描边（Miuix outline 用 1dp）。 */
    static Drawable squircleStroke(final Context context, final int color,
                                   final float radiusDp, final int strokeColor) {
        return new SquircleDrawable(context, color, radiusDp, 0.75f, strokeColor);
    }

    /** Obsidian Mist: translucent smoked glass with a quiet top sheen and a 1pt rim. */
    static Drawable glass(final Context context, final int color,
                          final float radiusDp, final int rimColor) {
        return new SquircleDrawable(context, color, radiusDp, 0.85f, rimColor, true);
    }

    /** 液态玻璃：多层镜面高光 + 底部折光 + 上亮下淡的渐变描边（底部悬浮导航 / 弹窗用）。 */
    static Drawable liquidGlass(final Context context, final int color,
                                final float radiusDp, final int rimColor) {
        return new SquircleDrawable(context, color, radiusDp, 1.05f, rimColor, true, true);
    }

    /** 悬浮导航胶囊的玻璃底：很淡的冷调半透明底，透出后面的颜色再叠高光。 */
    static int navGlassFill() {
        return dark ? 0x59FFFFFF : 0x99FFFFFF;
    }

    /** 独立的液态玻璃控件（自绘）：折射弯月边 + 流动高光 + 悬浮亮边 + 柔和内阴影，底是半透明玻璃。 */
    static Drawable liquidGlassPill(final Context context) {
        return new LiquidGlassDrawable(context);
    }

    /**
     * 液态玻璃绘制：
     * 1) 超椭圆裁出胶囊轮廓；
     * 2) 半透明玻璃底（上亮下透）；
     * 3) 底部边缘一道「折射弯月」——贴着下沿的亮带，模拟光线穿过凸透镜的边缘聚光；
     * 4) 顶部偏左一团主高光 + 右下一团小高光，跟随轻微角度；
     * 5) 上沿白亮、下沿透明的渐变描边加一圈柔和外阴影（靠 elevation 在窗口层面投）。
     */
    private static final class LiquidGlassDrawable extends Drawable {
        private final Context context;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final float density;

        LiquidGlassDrawable(Context context) {
            this.context = context;
            this.density = context.getResources().getDisplayMetrics().density;
            paint.setStyle(Paint.Style.FILL);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(Math.max(1.5f, 1.1f * density));
        }

        @Override public void draw(Canvas canvas) {
            float w = getBounds().width();
            float h = getBounds().height();
            if (w <= 0f || h <= 0f) return;
            path.reset();
            addSquircleRect(path, w, h, Math.min(w, h) * 0.5f);
            int save = canvas.save();
            canvas.translate(getBounds().left, getBounds().top);
            int clip = canvas.save();
            canvas.clipPath(path);
            // 2) 玻璃底：上下两段淡色渐变，顶部更白、底部更透。
            int topCol = dark ? 0x66FFFFFF : 0xB8FFFFFF;
            int midCol = dark ? 0x40E8F1F8 : 0x8CF7FAFD;
            int botCol = dark ? 0x52D5E3EF : 0x99E3EDF6;
            paint.setShader(new LinearGradient(0f, 0f, 0f, h,
                new int[] { topCol, midCol, botCol }, new float[] { 0f, 0.55f, 1f }, Shader.TileMode.CLAMP));
            canvas.drawRect(0f, 0f, w, h, paint);
            // 3) 底部折射弯月：下沿附近一条亮带，模拟光线穿过凸透镜边缘的聚光。
            float insetY = h * 0.30f;
            paint.setShader(new RadialGradient(w * 0.5f, h * 1.12f, h * 0.95f,
                new int[] { (dark ? 0x55DCEBFF : 0x66FFFFFF), 0x00FFFFFF },
                new float[] { 0f, 1f }, Shader.TileMode.CLAMP));
            canvas.drawRect(0f, 0f, w, h, paint);
            paint.setShader(new LinearGradient(0f, h - insetY, 0f, h,
                0x00000000, dark ? 0x66BFE0FF : 0x88FFFFFF, Shader.TileMode.CLAMP));
            canvas.drawRect(0f, h - insetY, w, h, paint);
            // 4) 主高光：左上偏中一团椭圆柔光；右下一点小反光。
            paint.setShader(new RadialGradient(w * 0.30f, h * 0.12f, Math.max(w, h) * 0.62f,
                new int[] { dark ? 0x70FFFFFF : 0xE6FFFFFF, dark ? 0x20FFFFFF : 0x55FFFFFF, 0x00FFFFFF },
                new float[] { 0f, 0.45f, 1f }, Shader.TileMode.CLAMP));
            canvas.drawRect(0f, 0f, w, h * 0.75f, paint);
            paint.setShader(new RadialGradient(w * 0.86f, h * 0.86f, h * 0.55f,
                new int[] { dark ? 0x3DD0E6FF : 0x77FFFFFF, 0x00FFFFFF },
                new float[] { 0f, 1f }, Shader.TileMode.CLAMP));
            canvas.drawRect(w * 0.5f, h * 0.5f, w, h, paint);
            // 顶沿一道细亮线（镜面反射）。
            paint.setShader(new LinearGradient(0f, 0f, 0f, Math.max(2f, h * 0.22f),
                dark ? 0x88FFFFFF : 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            canvas.drawRect(w * 0.10f, Math.max(1f, 1.6f * density), w * 0.90f, Math.max(3f, h * 0.22f), paint);
            paint.setShader(null);
            canvas.restoreToCount(clip);
            // 5) 渐变描边：上亮下淡，上半圈白、下半圈融入底色。
            float inset = stroke.getStrokeWidth() * 0.5f;
            canvas.save();
            canvas.translate(inset, inset);
            Path inner = new Path();
            addSquircleRect(inner, w - inset * 2f, h - inset * 2f, Math.min(w, h) * 0.5f - inset);
            stroke.setShader(new LinearGradient(0f, 0f, 0f, h,
                dark ? 0xCCFFFFFF : 0xFFFFFFFF,
                dark ? 0x33FFFFFF : 0x40FFFFFF, Shader.TileMode.CLAMP));
            canvas.drawPath(inner, stroke);
            canvas.restore();
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            stroke.setAlpha(alpha);
            invalidateSelf();
        }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) {
            paint.setColorFilter(filter);
            stroke.setColorFilter(filter);
            invalidateSelf();
        }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private static final class SquircleDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final float radiusDp;
        private final float density;
        private final float strokeWidthDp;
        private int color;
        private final boolean glass;
        private final boolean liquid;

        SquircleDrawable(Context context, int color, float radiusDp, float strokeWidthDp, int strokeColor) {
            this(context, color, radiusDp, strokeWidthDp, strokeColor, false, false);
        }

        SquircleDrawable(Context context, int color, float radiusDp, float strokeWidthDp, int strokeColor, boolean glass) {
            this(context, color, radiusDp, strokeWidthDp, strokeColor, glass, false);
        }

        SquircleDrawable(Context context, int color, float radiusDp, float strokeWidthDp, int strokeColor,
                         boolean glass, boolean liquid) {
            this.color = color;
            this.glass = glass;
            this.liquid = liquid;
            this.radiusDp = radiusDp;
            this.strokeWidthDp = strokeWidthDp;
            this.density = context.getResources().getDisplayMetrics().density;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(Math.max(1f, strokeWidthDp * density));
            stroke.setColor(strokeColor);
        }

        @Override public void draw(Canvas canvas) {
            float w = getBounds().width();
            float h = getBounds().height();
            if (w <= 0f || h <= 0f) return;
            path.reset();
            addSquircleRect(path, w, h, radiusDp * density);
            int save = canvas.save();
            canvas.translate(getBounds().left, getBounds().top);
            paint.setColor(color);
            if (glass) {
                int alpha = color >>> 24;
                int topAlpha = Math.min(255, alpha + (dark ? 0x08 : 0x18));
                int top = (color & 0x00FFFFFF) | (topAlpha << 24);
                paint.setShader(new LinearGradient(0, 0, 0, h, top, color, Shader.TileMode.CLAMP));
            } else {
                paint.setShader(null);
            }
            canvas.drawPath(path, paint);
            paint.setShader(null);
            if (liquid) {
                // 液态玻璃：左上镜面光斑（径向高光）+ 底部折光暗带，都裁在胶囊轮廓内。
                canvas.save();
                canvas.clipPath(path);
                Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
                sheen.setShader(new RadialGradient(w * 0.22f, -h * 0.25f, Math.max(w, h) * 0.95f,
                    new int[] { dark ? 0x3DFFFFFF : 0x80FFFFFF, 0x00FFFFFF },
                    new float[] { 0f, 1f }, Shader.TileMode.CLAMP));
                canvas.drawRect(0f, 0f, w, h, sheen);
                Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
                shade.setShader(new LinearGradient(0f, h * 0.55f, 0f, h,
                    0x00000000, dark ? 0x26000000 : 0x120B1A2A, Shader.TileMode.CLAMP));
                canvas.drawRect(0f, h * 0.55f, w, h, shade);
                canvas.restore();
            }
            if (strokeWidthDp > 0f) {
                // 内描边：把描边缩进半个线宽，避免溢出边界被裁掉半条。
                float inset = stroke.getStrokeWidth() * 0.5f;
                canvas.save();
                canvas.translate(inset, inset);
                Path inner = new Path();
                addSquircleRect(inner, w - inset * 2f, h - inset * 2f, radiusDp * density - inset);
                if (liquid) {
                    stroke.setShader(new LinearGradient(0f, 0f, 0f, h,
                        dark ? 0x99FFFFFF : 0xFFFFFFFF,
                        dark ? 0x1FFFFFFF : 0x33FFFFFF, Shader.TileMode.CLAMP));
                }
                canvas.drawPath(inner, stroke);
                canvas.restore();
            }
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            stroke.setAlpha(alpha);
            invalidateSelf();
        }

        @Override public void setColorFilter(android.graphics.ColorFilter filter) {
            paint.setColorFilter(filter);
            stroke.setColorFilter(filter);
            invalidateSelf();
        }

        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

}

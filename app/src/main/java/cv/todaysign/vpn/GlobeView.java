package cv.todaysign.vpn;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.Choreographer;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Photorealistic Earth (NASA Blue Marble texture, orthographic projection)
 *  that rotates to the selected/connected exit location. */
public class GlobeView extends View {

    public static class Loc {
        public final double lat, lon;
        public final String label;
        public Loc(double lat, double lon, String label) {
            this.lat = lat; this.lon = lon; this.label = label;
        }
    }

    private static final Map<String, Loc> BY_CODE = new HashMap<>();
    private static final List<Object[]> KEYWORDS = new ArrayList<>();
    static {
        add("DE", 50.11, 8.68, "Germany · Frankfurt", "germany", "frankfurt", "berlin", "deutschland");
        add("NL", 52.37, 4.90, "Netherlands · Amsterdam", "netherlands", "amsterdam", "holland");
        add("TR", 41.01, 28.98, "Turkey · Istanbul", "turkey", "istanbul", "türkiye", "turkiye");
        add("FI", 60.17, 24.94, "Finland · Helsinki", "finland", "helsinki");
        add("FR", 48.85, 2.35, "France · Paris", "france", "paris");
        add("GB", 51.51, -0.13, "United Kingdom · London", "united kingdom", "london", "england", "britain");
        add("US", 39.83, -98.58, "United States", "united states", "usa", "america");
        add("AE", 25.20, 55.27, "UAE · Dubai", "dubai", "emirates", "abu dhabi");
        add("SG", 1.35, 103.82, "Singapore", "singapore");
        add("JP", 35.68, 139.69, "Japan · Tokyo", "japan", "tokyo", "osaka");
        add("CA", 43.70, -79.38, "Canada · Toronto", "canada", "toronto", "vancouver", "montreal");
        add("SE", 59.33, 18.07, "Sweden · Stockholm", "sweden", "stockholm");
        add("CH", 47.38, 8.54, "Switzerland · Zurich", "switzerland", "zurich", "zürich");
        add("AT", 48.21, 16.37, "Austria · Vienna", "austria", "vienna", "wien");
        add("PL", 52.23, 21.01, "Poland · Warsaw", "poland", "warsaw");
        add("IR", 35.69, 51.39, "Iran · Tehran", "iran", "tehran");
        add("RU", 55.76, 37.62, "Russia · Moscow", "russia", "moscow");
        add("ES", 40.42, -3.70, "Spain · Madrid", "spain", "madrid", "barcelona");
        add("IT", 45.46, 9.19, "Italy · Milan", "italy", "milan", "rome");
        add("BE", 50.85, 4.35, "Belgium · Brussels", "belgium", "brussels");
        add("IE", 53.35, -6.26, "Ireland · Dublin", "ireland", "dublin");
        add("NO", 59.91, 10.75, "Norway · Oslo", "norway", "oslo");
        add("DK", 55.68, 12.57, "Denmark · Copenhagen", "denmark", "copenhagen");
        add("CZ", 50.08, 14.44, "Czechia · Prague", "czech", "prague");
        add("RO", 44.43, 26.10, "Romania · Bucharest", "romania", "bucharest");
        add("BG", 42.70, 23.32, "Bulgaria · Sofia", "bulgaria", "sofia");
        add("UA", 50.45, 30.52, "Ukraine · Kyiv", "ukraine", "kyiv", "kiev");
        add("HK", 22.32, 114.17, "Hong Kong", "hong kong");
        add("TW", 25.03, 121.57, "Taiwan · Taipei", "taiwan", "taipei");
        add("KR", 37.57, 126.98, "South Korea · Seoul", "korea", "seoul");
        add("IN", 19.08, 72.88, "India · Mumbai", "india", "mumbai", "delhi");
        add("AU", -33.87, 151.21, "Australia · Sydney", "australia", "sydney", "melbourne");
        add("BR", -23.55, -46.63, "Brazil · São Paulo", "brazil", "sao paulo", "são paulo");
        add("ZA", -26.20, 28.05, "South Africa · Johannesburg", "south africa", "johannesburg");
        add("EG", 30.04, 31.24, "Egypt · Cairo", "egypt", "cairo");
        add("IL", 32.09, 34.78, "Israel · Tel Aviv", "israel", "tel aviv");
        add("SA", 24.71, 46.68, "Saudi Arabia · Riyadh", "saudi", "riyadh");
        add("QA", 25.29, 51.53, "Qatar · Doha", "qatar", "doha");
        add("KW", 29.38, 47.99, "Kuwait", "kuwait");
        add("OM", 23.59, 58.41, "Oman · Muscat", "oman", "muscat");
        add("BH", 26.23, 50.59, "Bahrain", "bahrain");
        add("PK", 24.86, 67.00, "Pakistan · Karachi", "pakistan", "karachi");
        add("ID", -6.21, 106.85, "Indonesia · Jakarta", "indonesia", "jakarta");
        add("MY", 3.14, 101.69, "Malaysia · Kuala Lumpur", "malaysia", "kuala lumpur");
        add("TH", 13.76, 100.50, "Thailand · Bangkok", "thailand", "bangkok");
        add("VN", 21.03, 105.85, "Vietnam · Hanoi", "vietnam", "hanoi");
        add("PH", 14.60, 120.98, "Philippines · Manila", "philippines", "manila");
        add("NZ", -36.85, 174.76, "New Zealand · Auckland", "new zealand", "auckland");
        add("AR", -34.60, -58.38, "Argentina · Buenos Aires", "argentina", "buenos aires");
        add("CL", -33.45, -70.67, "Chile · Santiago", "chile", "santiago");
        add("GR", 37.98, 23.73, "Greece · Athens", "greece", "athens");
        add("PT", 38.72, -9.14, "Portugal · Lisbon", "portugal", "lisbon");
        add("HU", 47.50, 19.04, "Hungary · Budapest", "hungary", "budapest");
        add("LT", 54.69, 25.28, "Lithuania · Vilnius", "lithuania", "vilnius");
        add("LV", 56.95, 24.11, "Latvia · Riga", "latvia", "riga");
        add("EE", 59.44, 24.75, "Estonia · Tallinn", "estonia", "tallinn");
        add("IS", 64.15, -21.94, "Iceland · Reykjavik", "iceland", "reykjavik");
        add("GE", 41.72, 44.78, "Georgia · Tbilisi", "georgia", "tbilisi");
        add("AM", 40.19, 44.51, "Armenia · Yerevan", "armenia", "yerevan");
        add("AZ", 40.41, 49.87, "Azerbaijan · Baku", "azerbaijan", "baku");
        add("KZ", 43.24, 76.89, "Kazakhstan · Almaty", "kazakhstan", "almaty");
        // US cities override the generic US location (checked first: longer list order below)
        city("new york", 40.71, -74.01, "United States · New York");
        city("los angeles", 34.05, -118.24, "United States · Los Angeles");
        city("dallas", 32.78, -96.80, "United States · Dallas");
        city("chicago", 41.88, -87.63, "United States · Chicago");
        city("miami", 25.76, -80.19, "United States · Miami");
        city("san jose", 37.34, -121.89, "United States · San Jose");
        city("seattle", 47.61, -122.33, "United States · Seattle");
        city("ashburn", 39.04, -77.49, "United States · Ashburn");
        city("phoenix", 33.45, -112.07, "United States · Phoenix");
        city("denver", 39.74, -104.99, "United States · Denver");
    }

    private static void add(String code, double lat, double lon, String label, String... keys) {
        Loc loc = new Loc(lat, lon, label);
        BY_CODE.put(code, loc);
        for (String k : keys) KEYWORDS.add(new Object[]{k, loc});
    }

    private static void city(String key, double lat, double lon, String label) {
        KEYWORDS.add(0, new Object[]{key, new Loc(lat, lon, label)});
    }

    /** Detect location from flag emoji first, then country/city keywords in the name. */
    public static Loc detect(String serverName) {
        if (serverName == null) return null;
        // Flag emoji = two regional-indicator symbols -> ISO country code.
        int[] cps = serverName.codePoints().toArray();
        for (int i = 0; i + 1 < cps.length; i++) {
            if (cps[i] >= 0x1F1E6 && cps[i] <= 0x1F1FF
                    && cps[i + 1] >= 0x1F1E6 && cps[i + 1] <= 0x1F1FF) {
                String code = "" + (char) ('A' + cps[i] - 0x1F1E6) + (char) ('A' + cps[i + 1] - 0x1F1E6);
                Loc loc = BY_CODE.get(code);
                if (loc != null) {
                    // A city keyword can refine the flag location (e.g. US cities).
                    String lower = serverName.toLowerCase(Locale.US);
                    for (Object[] e : KEYWORDS) {
                        Loc l = (Loc) e[1];
                        if (lower.contains((String) e[0])
                                && l.label.startsWith(loc.label.split(" ·")[0])
                                && l.label.contains("·")) return l;
                    }
                    return loc;
                }
            }
        }
        String lower = " " + serverName.toLowerCase(Locale.US) + " ";
        for (Object[] e : KEYWORDS)
            if (lower.contains((String) e[0])) return (Loc) e[1];
        // Bare country code as a separate token, e.g. "DE-01" or "[NL] server".
        // Skip codes that are also common English words ("my", "in", "it", ...).
        java.util.Set<String> ambiguous = new java.util.HashSet<>(java.util.Arrays.asList(
                "my", "in", "it", "be", "no", "at", "am", "is", "do", "so", "me", "we"));
        for (String token : lower.split("[^a-z]+")) {
            if (token.length() == 2 && !ambiguous.contains(token)) {
                Loc loc = BY_CODE.get(token.toUpperCase(Locale.US));
                if (loc != null) return loc;
            }
        }
        return null;
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Path reusePath = new Path();
    private final android.graphics.RectF reuseRect = new android.graphics.RectF();
    private final float[] projBuf = new float[3];
    private double centerLat = 28, centerLon = 32;
    private Loc target;
    private boolean connected;
    private ValueAnimator animator;
    private long pulseStart = System.currentTimeMillis();
    private long lastFrameNanos;
    private long lastInvalidateMs;

    // Home point for the route arc: the device's real location (v1.15),
    // Tehran until the real-IP lookup lands.
    private double homeLat = 35.69, homeLon = 51.39;

    /** Arc origin = real location; globe target is set via rotateTo. */
    public void setHomeLocation(double lat, double lon) {
        homeLat = lat; homeLon = lon; invalidate();
    }
    // View offset so the pin sits upper-left of centre (like the approved
    // design) and Tehran stays visible at lower right.
    private static final double VIEW_LAT_OFFSET = -13, VIEW_LON_OFFSET = 19;

    // ---- v1.10 rendering engine -------------------------------------------
    // v1.9 rendered per-pixel Math.asin/atan2 on the UI thread inside
    // onDraw, allocated a fresh int[] every frame and capped redraws with
    // postInvalidateDelayed(50) (~20fps) -> slow, laggy globe movement.
    // Now: fast atan2/asin approximations (max error ~0.01 degrees,
    // invisible), a precomputed per-pixel lookup table (view vectors,
    // shading, rim, row spans), rendering on background threads split by
    // rows, adaptive resolution (1/3 while moving, 1/2 at rest = v1.9
    // quality), reused buffers, vsync-paced Choreographer frames and no
    // allocations in onDraw. Host benchmark of the same math: ~121ms ->
    // ~4-13ms per frame.
    private static final int DENOM_MOVING = 3;
    private static final int DENOM_REST = 2;

    private static class Lut {
        int bw, bh;
        float[] nx, ny, nz, shade, rim;
        int[] x0, x1;
    }

    private static class Frame {
        int[] pixels; int bw, bh, denom;
        double lat, lon;
    }

    // Texture: full 2048x1024 for rest frames, 1024x512 while moving
    // (better cache locality; upscaled anyway).
    private volatile int[] texFull, texSmall;
    private volatile int texFullW, texSmallW;
    private volatile boolean texFailed;
    private boolean texRequested;

    private final java.util.concurrent.ExecutorService rowPool =
            java.util.concurrent.Executors.newFixedThreadPool(
                    Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors())));
    private final java.util.concurrent.ExecutorService renderThread =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicBoolean rendering =
            new java.util.concurrent.atomic.AtomicBoolean();
    private volatile double pendingLat, pendingLon;
    private volatile int pendingDenom;
    private volatile boolean hasPending;
    private volatile int viewW, viewH;
    private final Map<Integer, Lut> luts = new HashMap<>();
    private final Map<Integer, int[][]> pixelBufs = new HashMap<>();
    private final Map<Integer, Integer> pixelBufIdx = new HashMap<>();
    private volatile Frame readyFrame;
    private double lastRequestedLat = 999, lastRequestedLon = 999;
    private int lastRequestedDenom;
    private long centerStableSince;
    private double stableLat = 999, stableLon = 999;
    private long renderMsEma = -1;
    private int framesSinceLog;

    // Front bitmaps (UI thread only), one per quality.
    private Bitmap frontMoving, frontRest;
    private double frontLat = 999, frontLon = 999;
    private int frontDenom;

    private RadialGradient bgGradient;
    private int bgW, bgH;
    private float[] starX, starY, starR;
    private int[] starColor;
    private boolean frameCallbackPosted;
    private final Choreographer.FrameCallback frameCallback =
            new Choreographer.FrameCallback() {
                @Override public void doFrame(long frameTimeNanos) {
                    frameCallbackPosted = false;
                    if (!isAttachedToWindow()) return;
                    if (!isShown()) {
                        // Tab hidden: pause; poll cheaply to resume.
                        postDelayed(resumeRunnable, 400);
                        return;
                    }
                    stepFrame(frameTimeNanos);
                    postFrameCallback();
                }
            };
    private final Runnable resumeRunnable = new Runnable() {
        @Override public void run() {
            if (isAttachedToWindow()) postFrameCallback();
        }
    };

    public GlobeView(Context ctx) { super(ctx); }

    public void setConnected(boolean c) {
        if (connected != c) {
            connected = c;
            if (c && target != null) rotateTo(target, true);
            invalidate();
        }
    }

    public void rotateTo(Loc loc) { rotateTo(loc, false); }

    private void rotateTo(Loc loc, boolean force) {
        if (loc == null) { target = null; invalidate(); return; }
        if (!force && target != null && target.lat == loc.lat && target.lon == loc.lon) return;
        target = loc;
        final double fromLat = centerLat, fromLon = centerLon;
        double toLonRaw = loc.lon + VIEW_LON_OFFSET;
        double dLon = ((toLonRaw - fromLon + 540) % 360) - 180;
        final double toLat = Math.max(-50, Math.min(62, loc.lat + VIEW_LAT_OFFSET));
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(1400);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            centerLat = fromLat + (toLat - fromLat) * f;
            centerLon = fromLon + dLon * f;
        });
        animator.start();
        postFrameCallback();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        pulseStart = System.currentTimeMillis();
        lastFrameNanos = 0;
        ensureTexture();
        postFrameCallback();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (animator != null) animator.cancel();
        removeCallbacks(resumeRunnable);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        viewW = w; viewH = h;
        lastRequestedLat = 999; // force re-render at new size
        frontDenom = 0;
    }

    private void postFrameCallback() {
        if (!frameCallbackPosted && isAttachedToWindow()) {
            frameCallbackPosted = true;
            Choreographer.getInstance().postFrameCallback(frameCallback);
        }
    }

    /** One vsync tick: advance idle rotation, request globe frames as
     *  needed, redraw overlay (pin pulse / arc). */
    private void stepFrame(long frameTimeNanos) {
        long dtMs = lastFrameNanos == 0 ? 16
                : Math.min(250, (frameTimeNanos - lastFrameNanos) / 1000000);
        lastFrameNanos = frameTimeNanos;
        boolean animating = animator != null && animator.isRunning();
        if (!connected && !animating && target == null) centerLon += dtMs * 0.0016; // idle spin only with no known location

        boolean moving = animating || (!connected && target == null);
        if (Math.abs(centerLat - stableLat) > 0.01
                || Math.abs(centerLon - stableLon) > 0.01) {
            stableLat = centerLat; stableLon = centerLon;
            centerStableSince = System.currentTimeMillis();
        }
        boolean settled = !moving
                && System.currentTimeMillis() - centerStableSince > 150;
        int denom = settled ? DENOM_REST : DENOM_MOVING;
        if (viewW > 0 && (denom != lastRequestedDenom
                || Math.abs(centerLat - lastRequestedLat) > 0.02
                || Math.abs(centerLon - lastRequestedLon) > 0.02)) {
            lastRequestedLat = centerLat; lastRequestedLon = centerLon;
            lastRequestedDenom = denom;
            requestRender(centerLat, centerLon, denom);
        }
        // Overlay redraw: every vsync while moving; ~30fps for the pin
        // pulse once settled. The globe bitmap itself is only re-rendered
        // on the background threads.
        long nowMs = System.currentTimeMillis();
        if (!settled || nowMs - lastInvalidateMs >= 33) {
            lastInvalidateMs = nowMs;
            invalidate();
        }
    }

    private void ensureTexture() {
        if (texRequested) return;
        texRequested = true;
        renderThread.execute(() -> {
            try {
                Bitmap bmp = BitmapFactory.decodeStream(
                        getContext().getAssets().open("earth.jpg"));
                if (bmp != null) {
                    int w = bmp.getWidth(), h = bmp.getHeight();
                    int[] full = new int[w * h];
                    bmp.getPixels(full, 0, w, 0, 0, w, h);
                    Bitmap small = Bitmap.createScaledBitmap(bmp, w / 2, h / 2, true);
                    int[] sm = new int[(w / 2) * (h / 2)];
                    small.getPixels(sm, 0, w / 2, 0, 0, w / 2, h / 2);
                    small.recycle();
                    bmp.recycle();
                    texSmallW = w / 2;
                    texFullW = w;
                    texSmall = sm;
                    texFull = full;
                    // Force a fresh render now that texture exists.
                    lastRequestedLat = 999;
                    post(() -> { lastRequestedLat = 999; invalidate(); });
                } else texFailed = true;
            } catch (Exception e) {
                texFailed = true;
            }
        });
    }

    private void requestRender(double lat, double lon, int denom) {
        pendingLat = lat; pendingLon = lon; pendingDenom = denom;
        hasPending = true;
        if (rendering.compareAndSet(false, true)) {
            renderThread.execute(this::renderLoop);
        }
    }

    private void renderLoop() {
        try {
            while (hasPending) {
                hasPending = false;
                double lat = pendingLat, lon = pendingLon;
                int denom = pendingDenom;
                int w = viewW, h = viewH;
                if (w <= 0 || h <= 0 || texSmall == null) continue;
                long t0 = System.nanoTime();
                Frame f = renderGlobe(w, h, lat, lon, denom);
                long ms = (System.nanoTime() - t0) / 1000000;
                renderMsEma = renderMsEma < 0 ? ms : (renderMsEma * 3 + ms) / 4;
                if (++framesSinceLog >= 120) {
                    framesSinceLog = 0;
                    AppLog.add("Globe render ~" + renderMsEma + " ms/frame (1/"
                            + denom + " res, background)");
                }
                if (f != null) {
                    readyFrame = f;
                    post(this::consumeReadyFrame);
                }
            }
        } finally {
            rendering.set(false);
            if (hasPending && rendering.compareAndSet(false, true))
                renderThread.execute(this::renderLoop);
        }
    }

    /** UI thread: upload the finished frame into the front bitmap. */
    private void consumeReadyFrame() {
        Frame f = readyFrame;
        if (f == null) return;
        readyFrame = null;
        Bitmap bmp = f.denom == DENOM_REST ? frontRest : frontMoving;
        if (bmp == null || bmp.getWidth() != f.bw || bmp.getHeight() != f.bh) {
            if (bmp != null) bmp.recycle();
            bmp = Bitmap.createBitmap(f.bw, f.bh, Bitmap.Config.ARGB_8888);
            if (f.denom == DENOM_REST) frontRest = bmp; else frontMoving = bmp;
        }
        bmp.setPixels(f.pixels, 0, f.bw, 0, 0, f.bw, f.bh);
        frontLat = f.lat; frontLon = f.lon; frontDenom = f.denom;
        invalidate();
    }

    private Lut lutFor(int w, int h, int denom) {
        Lut lut = luts.get(denom);
        int bw = Math.max(2, w / denom), bh = Math.max(2, h / denom);
        if (lut != null && lut.bw == bw && lut.bh == bh) return lut;
        lut = new Lut();
        lut.bw = bw; lut.bh = bh;
        int n = bw * bh;
        lut.nx = new float[n]; lut.ny = new float[n]; lut.nz = new float[n];
        lut.shade = new float[n]; lut.rim = new float[n];
        lut.x0 = new int[bh]; lut.x1 = new int[bh];
        double cx = w * 0.60 / denom, cy = h * 0.46 / denom, r = w * 0.80 / denom;
        // Light from upper-left-front (ny is up-positive).
        double lx = -0.45, ly = 0.55, lz = 0.71;
        for (int y = 0; y < bh; y++) {
            double ny = (cy - y) / r;
            int start = bw, end = -1;
            for (int x = 0; x < bw; x++) {
                double nx = (x - cx) / r;
                double d2 = nx * nx + ny * ny;
                int i = y * bw + x;
                if (d2 > 1.0) {
                    double d = Math.sqrt(d2);
                    if (d < 1.06) { // atmosphere halo
                        lut.nz[i] = -1;
                        lut.shade[i] = (float) (90 * (1.06 - d) / 0.06);
                        if (x < start) start = x;
                        end = x;
                    }
                    continue;
                }
                double nz = Math.sqrt(1.0 - d2);
                lut.nx[i] = (float) nx; lut.ny[i] = (float) ny; lut.nz[i] = (float) nz;
                double diffuse = Math.max(0.0, nx * lx + ny * ly + nz * lz);
                double shade = 0.42 + 0.68 * Math.min(1.0, diffuse);
                double limb = 0.72 + 0.28 * nz;
                lut.shade[i] = (float) (shade * limb);
                lut.rim[i] = nz < 0.28 ? (float) ((0.28 - nz) / 0.28 * 0.45) : 0f;
                if (x < start) start = x;
                end = x;
            }
            lut.x0[y] = end < 0 ? 0 : start;
            lut.x1[y] = end;
        }
        luts.put(denom, lut);
        return lut;
    }

    private Frame renderGlobe(int w, int h, double cLat, double cLon, int denom) {
        boolean rest = denom == DENOM_REST;
        int[] tex = rest ? texFull : texSmall;
        if (tex == null) tex = texSmall;
        if (tex == null) return null;
        int texW = rest && texFull != null ? texFullW : texSmallW;
        int texH = texW / 2;
        Lut lut = lutFor(w, h, denom);
        int[][] pool = pixelBufs.get(denom);
        if (pool == null || pool[0].length != lut.bw * lut.bh) {
            pool = new int[3][lut.bw * lut.bh];
            pixelBufs.put(denom, pool);
            pixelBufIdx.put(denom, 0);
        }
        int idx = (pixelBufIdx.get(denom) + 1) % 3;
        pixelBufIdx.put(denom, idx);
        int[] out = pool[idx]; // no clear: static geometry, disc/halo always overwritten
        final int[] pixels = out;
        final int[] texture = tex;
        final int tw = texW, th = texH;
        float lat0 = (float) Math.toRadians(cLat);
        float lon0 = (float) Math.toRadians(cLon);
        float sinLat0 = (float) Math.sin(lat0), cosLat0 = (float) Math.cos(lat0);
        int threads = Math.max(2, Math.min(4,
                Runtime.getRuntime().availableProcessors()));
        java.util.concurrent.CountDownLatch latch =
                new java.util.concurrent.CountDownLatch(threads);
        for (int t = 0; t < threads; t++) {
            final int y0 = lut.bh * t / threads, y1 = lut.bh * (t + 1) / threads;
            rowPool.execute(() -> {
                renderRows(lut, pixels, texture, tw, th,
                        sinLat0, cosLat0, lon0, y0, y1);
                latch.countDown();
            });
        }
        try { latch.await(); } catch (InterruptedException e) { return null; }
        Frame f = new Frame();
        f.pixels = pixels; f.bw = lut.bw; f.bh = lut.bh; f.denom = denom;
        f.lat = cLat; f.lon = cLon;
        return f;
    }

    private static void renderRows(Lut lut, int[] out, int[] tex, int texW, int texH,
                                   float sinLat0, float cosLat0, float lon0,
                                   int y0, int y1) {
        final float invPi = (float) (1.0 / Math.PI);
        final float inv2Pi = (float) (1.0 / (2.0 * Math.PI));
        float[] nxA = lut.nx, nyA = lut.ny, nzA = lut.nz;
        float[] shadeA = lut.shade, rimA = lut.rim;
        for (int y = y0; y < y1; y++) {
            int base = y * lut.bw;
            int xEnd = lut.x1[y];
            for (int x = lut.x0[y]; x <= xEnd; x++) {
                int i = base + x;
                float nz = nzA[i];
                if (nz < 0) { // atmosphere halo
                    out[i] = (((int) shadeA[i]) << 24) | (110 << 16) | (170 << 8) | 255;
                    continue;
                }
                float nx = nxA[i], ny = nyA[i];
                float a = ny * cosLat0 + nz * sinLat0;
                if (a > 1f) a = 1f; else if (a < -1f) a = -1f;
                float lat = fastAsin(a);
                float lonOff = fastAtan2(nx, nz * cosLat0 - ny * sinLat0);
                float u = (lon0 + lonOff) * inv2Pi + 0.5f;
                u -= (float) Math.floor(u);
                float v = 0.5f - lat * invPi;
                int tx = (int) (u * texW);
                if (tx >= texW) tx = texW - 1;
                int ty = (int) (v * texH);
                if (ty < 0) ty = 0; else if (ty >= texH) ty = texH - 1;
                int c = tex[ty * texW + tx];
                float f = shadeA[i];
                int rr = (int) (((c >> 16) & 255) * f);
                int gg = (int) (((c >> 8) & 255) * f);
                int bb = (int) ((c & 255) * f);
                if (rr > 255) rr = 255;
                if (gg > 255) gg = 255;
                if (bb > 255) bb = 255;
                float t = rimA[i];
                if (t > 0) {
                    rr += (int) ((120 - rr) * t);
                    gg += (int) ((185 - gg) * t);
                    bb += (int) ((255 - bb) * t);
                }
                out[i] = (255 << 24) | (rr << 16) | (gg << 8) | bb;
            }
        }
    }

    /** Fast atan2 approximation, max error ~0.0002 rad (0.01°). */
    static float fastAtan2(float y, float x) {
        float ax = Math.abs(x), ay = Math.abs(y);
        if (ax == 0f && ay == 0f) return 0f;
        float a = Math.min(ax, ay) / Math.max(ax, ay);
        float s = a * a;
        float r = ((-0.0464964749f * s + 0.15931422f) * s - 0.327622764f) * s * a + a;
        if (ay > ax) r = 1.57079637f - r;
        if (x < 0) r = 3.14159274f - r;
        if (y < 0) r = -r;
        return r;
    }

    static float fastAsin(float x) {
        return fastAtan2(x, (float) Math.sqrt(Math.max(0f, 1f - x * x)));
    }

    // Globe geometry: big sphere cropped by the screen edges.
    private float globeCx() { return getWidth() * 0.60f; }
    private float globeCy() { return getHeight() * 0.46f; }
    private float globeR() { return getWidth() * 0.80f; }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float density = getResources().getDisplayMetrics().density;

        // Deep-space background (gradient cached per size).
        if (bgGradient == null || bgW != w || bgH != h) {
            bgW = w; bgH = h;
            bgGradient = new RadialGradient(w * 0.72f, h * 0.1f, w * 1.25f,
                    new int[]{Color.parseColor("#10244D"), Color.parseColor("#050B1C"),
                            Color.parseColor("#02050F")},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
            buildStars(w, h);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(bgGradient);
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        drawStars(canvas);

        float cx = globeCx(), cy = globeCy(), r = globeR();
        Bitmap front = frontDenom == DENOM_REST && frontRest != null
                ? frontRest : frontMoving;
        if (front != null) {
            reuseRect.set(0, 0, w, h);
            canvas.drawBitmap(front, null, reuseRect, bitmapPaint);
        } else {
            paint.setColor(Color.parseColor("#173E7A"));
            canvas.drawCircle(cx, cy, r, paint);
        }

        if (target != null) {
            double lat0 = Math.toRadians(centerLat), lon0 = Math.toRadians(centerLon);
            if (connected) drawRouteArc(canvas, cx, cy, r, lat0, lon0, density);
            drawPin(canvas, cx, cy, r, lat0, lon0,
                    System.currentTimeMillis(), density);
        }
    }

    private void buildStars(int w, int h) {
        starX = new float[90]; starY = new float[90];
        starR = new float[90]; starColor = new int[90];
        for (int i = 0; i < 90; i++) {
            int seed = (int) (i * 2654435761L >>> 8);
            starX[i] = ((seed * 37) % 1000) / 1000f * w;
            starY[i] = ((seed * 91) % 1000) / 1000f * h;
            starColor[i] = Color.argb(40 + (seed % 90), 255, 255, 255);
            starR[i] = (seed % 3 == 0) ? 1.8f : 1.1f;
        }
    }

    private void drawStars(Canvas canvas) {
        if (starX == null) return;
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < starX.length; i++) {
            paint.setColor(starColor[i]);
            canvas.drawCircle(starX[i], starY[i], starR[i], paint);
        }
    }

    private void drawPin(Canvas canvas, float cx, float cy, float r,
                         double lat0, double lon0, long now, float density) {
        if (!project(target.lat, target.lon, lat0, lon0, cx, cy, r)) return;
        float x = projBuf[0], y = projBuf[1];
        for (int ring = 0; ring < 2; ring++) {
            float phase = ((now - pulseStart + ring * 900) % 1800) / 1800f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.6f * density);
            paint.setColor(Color.argb((int) (110 * (1 - phase)), 255, 255, 255));
            canvas.drawCircle(x, y, (10 + phase * 34) * density, paint);
        }
        float pinR = 13 * density, pinH = 34 * density;
        reusePath.reset();
        reusePath.moveTo(x, y);
        reusePath.cubicTo(x - pinR, y - pinH * 0.45f, x - pinR, y - pinH, x, y - pinH);
        reusePath.cubicTo(x + pinR, y - pinH, x + pinR, y - pinH * 0.45f, x, y);
        reusePath.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(90, 0, 0, 0));
        canvas.save();
        canvas.translate(0, 3 * density);
        canvas.drawPath(reusePath, paint);
        canvas.restore();
        paint.setColor(Color.WHITE);
        canvas.drawPath(reusePath, paint);
        paint.setColor(Color.parseColor("#14181D"));
        canvas.drawCircle(x, y - pinH + pinR, 5.2f * density, paint);
    }

    /** Thin white great-circle arc from the real location to the exit. */
    private void drawRouteArc(Canvas canvas, float cx, float cy, float r,
                              double lat0, double lon0, float density) {
        double[] a = toVec(homeLat, homeLon);
        double[] b = toVec(target.lat, target.lon);
        double omega = Math.acos(clamp(
                a[0] * b[0] + a[1] * b[1] + a[2] * b[2], -1, 1));
        if (omega < 0.03) return;
        int steps = 64;
        reusePath.reset();
        boolean started = false;
        double so = Math.sin(omega);
        for (int i = 0; i <= steps; i++) {
            double f = (double) i / steps;
            double lift = 1.0 + 0.05 * Math.sin(Math.PI * f);
            double ka = Math.sin((1 - f) * omega) / so;
            double kb = Math.sin(f * omega) / so;
            double px = ka * a[0] + kb * b[0];
            double py = ka * a[1] + kb * b[1];
            double pz = ka * a[2] + kb * b[2];
            double lat = Math.toDegrees(Math.asin(clamp(pz, -1, 1)));
            double lon = Math.toDegrees(Math.atan2(py, px));
            if (!project(lat, lon, lat0, lon0, cx, cy, r * (float) lift)) {
                started = false;
                continue;
            }
            if (!started) { reusePath.moveTo(projBuf[0], projBuf[1]); started = true; }
            else reusePath.lineTo(projBuf[0], projBuf[1]);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f * density);
        paint.setColor(Color.argb(225, 255, 255, 255));
        canvas.drawPath(reusePath, paint);
        if (project(homeLat, homeLon, lat0, lon0, cx, cy, r)) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(70, 255, 255, 255));
            canvas.drawCircle(projBuf[0], projBuf[1], 9 * density, paint);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(projBuf[0], projBuf[1], 4 * density, paint);
        }
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static double[] toVec(double lat, double lon) {
        double phi = Math.toRadians(lat), lam = Math.toRadians(lon);
        return new double[]{Math.cos(phi) * Math.cos(lam),
                Math.cos(phi) * Math.sin(lam), Math.sin(phi)};
    }

    private boolean project(double lat, double lon, double lat0, double lon0,
                            float cx, float cy, float r) {
        double phi = Math.toRadians(lat), dLon = Math.toRadians(lon) - lon0;
        double cosc = Math.sin(lat0) * Math.sin(phi)
                + Math.cos(lat0) * Math.cos(phi) * Math.cos(dLon);
        if (cosc <= 0.02) return false;
        double x = Math.cos(phi) * Math.sin(dLon);
        double y = Math.cos(lat0) * Math.sin(phi)
                - Math.sin(lat0) * Math.cos(phi) * Math.cos(dLon);
        projBuf[0] = cx + (float) (x * r);
        projBuf[1] = cy - (float) (y * r);
        projBuf[2] = (float) cosc;
        return true;
    }
}

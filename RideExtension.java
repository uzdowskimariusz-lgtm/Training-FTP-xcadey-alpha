package com.xcadey.template;

import com.xcadey.sdk.*;
import java.io.File;
import java.util.List;

public final class RideExtension extends XcadeyExtension {
    private List<FitWorkout.Step> steps;
    private long loaded;
    private int last = -1;
    private XcadeySystem system;
    private volatile boolean paused;
    private final java.util.concurrent.atomic.AtomicInteger jump =
            new java.util.concurrent.atomic.AtomicInteger();
    private double pausedAt = -1, offset, previous;

    @Override protected String extensionId() { return "fit-workout"; }

    @Override public void onCreate() {
        super.onCreate();
        system = new XcadeySystem(this);
        system.connect(new XcadeySystem.Listener() {
            @Override public void onStatus(XcadeySystem.Status status) {}
            @Override public void onRideState(RideState state) {}
        });
    }

    @Override public void onDestroy() {
        system.disconnect();
        super.onDestroy();
    }

    /** Plik skopiowany przez USB ma pierwszeństwo, jeśli jest nowszy. */
    static File workoutFile(android.content.Context c) {
        File usb = new File(c.getExternalFilesDir(null), "workout.fit");
        File own = new File(c.getFilesDir(), "workout.fit");
        return usb.lastModified() > own.lastModified() ? usb : own;
    }

    @Override
    protected FieldValue evaluateField(String id, RideMetrics metrics, FieldViewConfig config) {
        Double elapsed = metrics.get(RideMetrics.Metric.ELAPSED_SECONDS);
        if (id.equals("screen") && config.isPreview()) return message("Ekran treningu", config);
        if (config.isPreview()) return text(id.equals("target") ? "336-356W" : "4:12");
        File file = workoutFile(this);
        if (file.lastModified() != loaded) {
            loaded = file.lastModified();
            last = -1;
            jump.set(0);
            paused = false;
            pausedAt = -1;
            offset = 0;
            try { steps = FitWorkout.read(file); } catch (Exception e) { steps = null; }
        }
        if (steps == null) return id.equals("screen") ? message("Brak pliku", config) : text("Brak pliku");
        if (elapsed == null) return id.equals("screen") ? message("Start jazdy", config) : text("Start jazdy");
        long t = (long) (trainingSeconds(elapsed) * 1000), from = 0;
        t = applyJump(t);
        for (int i = 0; i < steps.size(); i++) {
            FitWorkout.Step s = steps.get(i);
            if (s.open || t < from + s.ms) {
                if (i != last) {
                    if (last >= 0) new android.os.Handler(android.os.Looper.getMainLooper())
                            .post(() -> announce(s));
                    last = i;
                }
                if (id.equals("target")) return text(paused ? "PAUZA" : s.target());
                long left = s.open ? (t - from) / 1000 : (from + s.ms - t + 999) / 1000;
                if (id.equals("screen")) return screen(i, t, left, metrics, config);
                return text((i + 1) + "/" + steps.size() + " "
                        + String.format("%d:%02d", left / 60, left % 60));
            }
            from += s.ms;
        }
        return id.equals("screen") ? message("Koniec", config) : text("Koniec");
    }

    private android.widget.RemoteViews views(FieldViewConfig c) {
        android.widget.RemoteViews v = new android.widget.RemoteViews(getPackageName(), R.layout.screen);
        int h = c.heightPx(), w = c.widthPx();
        size(v, R.id.power, Math.min(h * .19f, w * .34f));
        size(v, R.id.goal, Math.min(h * .065f, w * .09f));
        size(v, R.id.left, Math.min(h * .12f, w * .17f));
        size(v, R.id.next1, Math.min(h * .055f, w * .08f));
        size(v, R.id.next2, Math.min(h * .055f, w * .08f));
        return v;
    }

    private static void size(android.widget.RemoteViews v, int id, float px) {
        v.setTextViewTextSize(id, android.util.TypedValue.COMPLEX_UNIT_PX, px);
    }

    private FieldValue message(String s, FieldViewConfig c) {
        android.widget.RemoteViews v = views(c);
        v.setTextViewText(R.id.goal, s);
        return FieldValue.graphic(v);
    }

    private FieldValue screen(int i, long t, long left, RideMetrics metrics, FieldViewConfig c) {
        FitWorkout.Step s = steps.get(i);
        android.widget.RemoteViews v = views(c);
        Double p = metrics.get(RideMetrics.Metric.POWER_3S_WATTS);
        v.setTextViewText(R.id.power, p == null ? "--" : String.valueOf(Math.round(p)));
        if (p != null && s.low > 1000) {
            int color = p < s.low - 1000 ? 0xFF1565C0 : p > s.high - 1000 ? 0xFFC62828 : 0xFF00873C;
            v.setTextColor(R.id.power, color);
        }
        v.setTextViewText(R.id.goal, (paused ? "PAUZA" : "Cel " + s.target()) + "  \u00b7  " + (i + 1) + "/" + steps.size());
        v.setTextViewText(R.id.left, clock(left));
        v.setImageViewBitmap(R.id.chart, chart(i, t));
        v.setTextViewText(R.id.next1, next(i + 1));
        v.setTextViewText(R.id.next2, next(i + 2));
        return FieldValue.graphic(v);
    }

    private static String clock(long s) { return String.format("%d:%02d", s / 60, s % 60); }

    private String next(int i) {
        if (i >= steps.size()) return "";
        FitWorkout.Step s = steps.get(i);
        return (s.open ? "otwarty" : clock(s.ms / 1000)) + "   " + s.target();
    }

    /** Mały bitmap RGB_565, żeby zmieścić się w limicie 64 KiB. */
    private android.graphics.Bitmap chart(int current, long t) {
        int w = 240, h = 90;
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.RGB_565);
        android.graphics.Canvas canvas = new android.graphics.Canvas(b);
        canvas.drawColor(0xFFFFFFFF);
        android.graphics.Paint paint = new android.graphics.Paint();
        long total = 0, max = 1;
        for (FitWorkout.Step s : steps) {
            total += s.ms;
            max = Math.max(max, s.high - 1000);
        }
        if (total == 0) return b;
        long from = 0;
        for (int i = 0; i < steps.size(); i++) {
            FitWorkout.Step s = steps.get(i);
            float tall = s.high > 1000 ? (s.high - 1000) * (h - 4f) / max : h * .25f;
            paint.setColor(i == current ? 0xFF00A650 : i < current ? 0xFFBDBDBD : 0xFF1E88E5);
            canvas.drawRect(from * w / (float) total, h - tall,
                    Math.max((from + s.ms) * w / (float) total - 1, from * w / (float) total + 1), h, paint);
            from += s.ms;
        }
        paint.setColor(0xFF000000);
        float x = Math.min(t * w / (float) total, w - 2);
        canvas.drawRect(x, 0, x + 2, h, paint);
        return b;
    }

    /** Przesuwa trening na początek poprzedniego lub następnego interwału. */
    private synchronized long applyJump(long t) {
        int by = jump.getAndSet(0);
        if (by == 0) return t;
        int current = 0;
        long start = 0;
        while (current < steps.size() - 1 && !steps.get(current).open
                && t >= start + steps.get(current).ms) start += steps.get(current++).ms;
        int wanted = Math.max(0, Math.min(steps.size() - 1, current + by));
        if (wanted == current && by > 0) return t; // ostatni krok
        long target = 0;
        for (int i = 0; i < wanted; i++) target += steps.get(i).ms;
        offset += (t - target) / 1000.0;
        return target;
    }

    /** Czas treningu = czas jazdy minus pauzy treningu. */
    private synchronized double trainingSeconds(double elapsed) {
        if (elapsed < previous) { // nowa jazda
            jump.set(0);
            paused = false;
            pausedAt = -1;
            offset = 0;
            last = -1;
        }
        previous = elapsed;
        if (paused && pausedAt < 0) pausedAt = elapsed;
        if (!paused && pausedAt >= 0) {
            offset += elapsed - pausedAt;
            pausedAt = -1;
        }
        return (pausedAt >= 0 ? pausedAt : elapsed) - offset;
    }

    @Override protected void onBonusAction(String actionId) {
        if ("bell".equals(actionId)) {
            system.playBeepPattern(new int[] {2600, 2100, 2600, 2100},
                    new int[] {180, 180, 180, 400}, r -> {});
            return;
        }
        if ("next".equals(actionId)) { jump.incrementAndGet(); return; }
        if ("previous".equals(actionId)) { jump.decrementAndGet(); return; }
        if (!"pause".equals(actionId)) return;
        paused = !paused;
        system.showRideAlert("pause", paused ? "Trening wstrzymany" : "Trening wznowiony",
                "Jazda nagrywa się dalej", 3000, r -> {});
    }

    private void announce(FitWorkout.Step s) {
        system.playBeepPattern(new int[] {1800, 2400}, new int[] {300, 500}, r -> {});
        system.showRideAlert("step", s.name.isEmpty() ? "Nowy krok" : s.name, s.target(), 5000, r -> {});
    }

    private static FieldValue text(String s) {
        return FieldValue.number(null,
                new NumericFieldConfig(GraphicFieldConfig.Format.NONE, s, null));
    }
}

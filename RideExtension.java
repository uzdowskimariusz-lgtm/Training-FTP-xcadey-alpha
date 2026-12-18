package com.xcadey.template;

import com.xcadey.sdk.*;
import java.io.File;
import java.util.List;

public final class RideExtension extends XcadeyExtension {
    private List<FitWorkout.Step> steps;
    private XcadeySystem system;
    private String loaded = "";
    private int index, percent = 100, beeped;
    private long time, from, left;
    private boolean paused, done, subscribed;
    private double offset, previous, power, reserve = -1;

    static String tr(String pl, String en) {
        return java.util.Locale.getDefault().getLanguage().equals("pl") ? pl : en;
    }

    static android.content.SharedPreferences prefs(android.content.Context c) {
        return c.getSharedPreferences("workout", 0);
    }

    @Override protected String extensionId() { return "fit-workout"; }

    @Override public void onCreate() {
        super.onCreate();
        system = new XcadeySystem(this);
        system.connect(new XcadeySystem.Listener() {
            @Override public void onStatus(XcadeySystem.Status status) {
                if (status != XcadeySystem.Status.READY) { subscribed = false; return; }
                if (subscribed) return;
                subscribed = true;
                system.subscribeRideMetric(RideMetrics.Metric.POWER_WATTS,
                        u -> power = u.value() == null ? 0 : u.value());
                system.subscribeRideMetric(RideMetrics.Metric.ELAPSED_SECONDS,
                        u -> { if (u.value() != null) tick(u.value()); });
            }
            @Override public void onRideState(RideState state) {}
        });
    }

    @Override public void onDestroy() {
        system.disconnect();
        super.onDestroy();
    }

    private void reset() {
        index = 0; percent = 100; beeped = 0;
        offset = 0; paused = false; done = false; time = 0; from = 0; left = 0;
    }

    private void load() {
        File f = new File(prefs(this).getString("file", ""));
        String key = f.getPath() + f.lastModified();
        if (key.equals(loaded)) return;
        loaded = key;
        reset();
        try { steps = FitWorkout.read(f); } catch (Exception e) { steps = null; }
    }

    /** Wywoływane co sekundę, także gdy pola nie są widoczne. */
    private synchronized void tick(double elapsed) {
        load();
        if (elapsed < previous) { reset(); previous = 0; reserve = -1; }
        double dt = elapsed - previous;
        previous = elapsed;
        updateReserve(Math.min(dt, 5));
        if (steps == null) return;
        if (paused) offset += dt;
        int old = index;
        locate((long) ((elapsed - offset) * 1000));
        if (paused) return;
        if (index != old) {
            beeped = 0;
            announce();
        } else if (!done && !steps.get(index).open && left <= 3 && left > 0 && left != beeped) {
            beeped = (int) left;
            system.playBeepPattern(new int[] {2000}, new int[] {150}, r -> {});
        }
    }

    private void locate(long t) {
        time = t; from = 0; done = false;
        for (index = 0; index < steps.size(); index++) {
            FitWorkout.Step s = steps.get(index);
            if (s.open || t < from + s.ms) {
                left = s.open ? (t - from) / 1000 : (from + s.ms - t + 999) / 1000;
                return;
            }
            from += s.ms;
        }
        index = steps.size() - 1;
        from -= steps.get(index).ms;
        done = true; left = 0;
    }

    private void jump(int by) {
        if (steps == null) return;
        int wanted = Math.max(0, Math.min(steps.size() - 1, index + by));
        if (by > 0 && wanted == index) return;
        long target = 0;
        for (int i = 0; i < wanted; i++) target += steps.get(i).ms;
        offset += (time - target) / 1000.0;
        boolean changed = wanted != index;
        locate(target);
        beeped = 0;
        if (changed) announce();
    }

    /** Przybliżony model W' balance: ubywa powyżej FTP, wraca poniżej. */
    private void updateReserve(double dt) {
        double ftp = prefs(this).getInt("ftp", 0), full = prefs(this).getInt("wkj", 20) * 1000.0;
        if (ftp <= 0) { reserve = -1; return; }
        if (reserve < 0) reserve = full;
        if (power > ftp) reserve -= (power - ftp) * dt;
        else reserve += (ftp - power) * (full - reserve) / full * dt;
        reserve = Math.max(0, Math.min(full, reserve));
    }

    @Override protected synchronized void onBonusAction(String id) {
        if (id.equals("bell")) {
            system.playBeepPattern(new int[] {2600, 2100, 2600, 2100},
                    new int[] {180, 180, 180, 400}, r -> {});
        } else if (id.equals("next")) jump(1);
        else if (id.equals("previous")) jump(-1);
        else if (id.equals("pause")) {
            paused = !paused;
            note(paused ? tr("Trening wstrzymany", "Workout paused") : tr("Trening wznowiony", "Workout resumed"),
                    tr("Jazda nagrywa się dalej", "The ride is still recording"));
        } else if (id.equals("harder") || id.equals("easier")) {
            percent = Math.max(70, Math.min(130, percent + (id.equals("harder") ? 5 : -5)));
            note(tr("Intensywność ", "Intensity ") + percent + "%", steps == null ? "" : target(steps.get(index)));
        }
    }

    private void note(String title, String detail) {
        system.showRideAlert("note", title, detail, 3000, r -> {});
    }

    private void announce() {
        FitWorkout.Step s = steps.get(index);
        system.perform(RideAction.MARK_LAP, r -> {});
        system.playBeepPattern(new int[] {1800, 2400}, new int[] {300, 500}, r -> {});
        system.showRideAlert("step", s.name.isEmpty() ? tr("Nowy krok", "New step") : s.name,
                target(s), 5000, r -> {});
    }

    private long scaled(long v) {
        if (v > 1000) return Math.round((v - 1000) * percent / 100.0) + 1000;
        return Math.round(v * percent / 100.0);
    }

    private String target(FitWorkout.Step s) {
        FitWorkout.Step c = new FitWorkout.Step();
        c.low = scaled(s.low);
        c.high = scaled(s.high);
        return c.low > 0 ? c.target() : tr("bez celu", "no target");
    }

    @Override
    protected synchronized FieldValue evaluateField(String id, RideMetrics metrics, FieldViewConfig config) {
        load();
        if (id.equals("reserve")) {
            if (prefs(this).getInt("ftp", 0) <= 0) return text(tr("Ustaw FTP", "Set FTP"));
            double full = prefs(this).getInt("wkj", 20) * 1000.0;
            return text((reserve < 0 ? 100 : Math.round(reserve * 100 / full)) + "%");
        }
        if (id.equals("cadhr")) {
            Double c = metrics.get(RideMetrics.Metric.CADENCE_RPM);
            Double h = metrics.get(RideMetrics.Metric.HEART_RATE_BPM);
            return text((c == null ? "--" : Math.round(c)) + " rpm  " + (h == null ? "--" : Math.round(h)) + " bpm");
        }
        String problem = steps == null ? tr("Brak treningu", "No workout") : done ? tr("Koniec", "Done") : null;
        if (problem != null) return id.equals("screen") ? message(problem, config) : text(problem);
        if (id.equals("remaining")) {
            long total = 0;
            for (FitWorkout.Step s : steps) total += s.ms;
            long sec = Math.max(0, (total - time + 999) / 1000);
            return text(String.format("%d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60));
        }
        FitWorkout.Step s = steps.get(index);
        if (id.equals("target")) return text(paused ? tr("PAUZA", "PAUSED") : target(s));
        if (id.equals("screen")) return screen(metrics, config);
        return text((index + 1) + "/" + steps.size() + " " + clock(left));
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

    private FieldValue screen(RideMetrics metrics, FieldViewConfig c) {
        FitWorkout.Step s = steps.get(index);
        android.widget.RemoteViews v = views(c);
        Double p = metrics.get(RideMetrics.Metric.POWER_3S_WATTS);
        v.setTextViewText(R.id.power, p == null ? "--" : String.valueOf(Math.round(p)));
        if (p != null && s.low > 1000) v.setTextColor(R.id.power,
                p < scaled(s.low) - 1000 ? 0xFF1565C0 : p > scaled(s.high) - 1000 ? 0xFFC62828 : 0xFF00873C);
        v.setTextViewText(R.id.goal, (paused ? tr("PAUZA", "PAUSED") : tr("Cel ", "Target ") + target(s))
                + "  \u00b7  " + (index + 1) + "/" + steps.size());
        v.setTextViewText(R.id.left, clock(left));
        v.setImageViewBitmap(R.id.chart, chart(index, time));
        v.setTextViewText(R.id.next1, next(index + 1));
        v.setTextViewText(R.id.next2, next(index + 2));
        return FieldValue.graphic(v);
    }

    private static String clock(long s) { return String.format("%d:%02d", s / 60, s % 60); }

    private String next(int i) {
        if (i >= steps.size()) return "";
        FitWorkout.Step s = steps.get(i);
        return (s.open ? tr("otwarty", "open") : clock(s.ms / 1000)) + "   " + target(s);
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

    private static FieldValue text(String s) {
        return FieldValue.number(null,
                new NumericFieldConfig(GraphicFieldConfig.Format.NONE, s, null));
    }
}

package com.xcadey.template;

import com.xcadey.sdk.*;
import java.io.File;
import java.util.List;

public final class RideExtension extends XcadeyExtension {
    private List<FitWorkout.Step> steps;
    private long loaded;
    private int last = -1;
    private XcadeySystem system;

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
        if (config.isPreview()) return text(id.equals("target") ? "336-356W" : "4:12");
        File file = workoutFile(this);
        if (file.lastModified() != loaded) {
            loaded = file.lastModified();
            last = -1;
            try { steps = FitWorkout.read(file); } catch (Exception e) { steps = null; }
        }
        if (steps == null) return text("Brak pliku");
        if (elapsed == null) return text("Start jazdy");
        long t = (long) (elapsed * 1000), from = 0;
        for (int i = 0; i < steps.size(); i++) {
            FitWorkout.Step s = steps.get(i);
            if (s.open || t < from + s.ms) {
                if (i != last) {
                    if (last >= 0) new android.os.Handler(android.os.Looper.getMainLooper())
                            .post(() -> announce(s));
                    last = i;
                }
                if (id.equals("target")) return text(s.target());
                long left = s.open ? (t - from) / 1000 : (from + s.ms - t + 999) / 1000;
                return text((i + 1) + "/" + steps.size() + " "
                        + String.format("%d:%02d", left / 60, left % 60));
            }
            from += s.ms;
        }
        return text("Koniec");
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

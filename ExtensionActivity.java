package com.xcadey.template;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.nio.file.*;

public final class ExtensionActivity extends Activity {
    private TextView info;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(32, 32, 32, 32);
        Button pick = new Button(this);
        pick.setText("Wybierz plik FIT");
        pick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try { startActivityForResult(i, 1); }
            catch (Exception e) { info.setText("Brak wyboru plików. Skopiuj plik przez USB jako:\n"
                    + new File(getExternalFilesDir(null), "workout.fit")); }
        });
        info = new TextView(this);
        box.addView(pick);
        box.addView(info);
        setContentView(box);
        show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null) return;
        try (InputStream in = getContentResolver().openInputStream(data.getData())) {
            File tmp = new File(getCacheDir(), "new.fit");
            Files.copy(in, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
            FitWorkout.read(tmp);
            File own = new File(getFilesDir(), "workout.fit");
            Files.copy(tmp.toPath(), own.toPath(), StandardCopyOption.REPLACE_EXISTING);
            own.setLastModified(System.currentTimeMillis());
            show();
        } catch (Exception e) { info.setText("Błąd: " + e.getMessage()); }
    }

    private void show() {
        try {
            StringBuilder s = new StringBuilder();
            for (FitWorkout.Step step : FitWorkout.read(RideExtension.workoutFile(this)))
                s.append(step.open ? "otwarty" : step.ms / 60000.0 + " min")
                        .append("  ").append(step.target()).append('\n');
            info.setText(s);
        } catch (Exception e) { info.setText("Nie wczytano treningu"); }
    }
}

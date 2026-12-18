package com.xcadey.template;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.widget.*;
import java.io.*;
import java.nio.file.*;
import static com.xcadey.template.RideExtension.tr;

public final class ExtensionActivity extends Activity {
    private LinearLayout box;

    @Override protected void onResume() {
        super.onResume();
        show("");
    }

    private void show(String error) {
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(32, 32, 32, 32);
        File dir = getExternalFilesDir(null);
        label(error);
        label(tr("Wybrany trening: ", "Selected workout: ")
                + new File(RideExtension.prefs(this).getString("file", "-")).getName());
        File[] files = dir.listFiles((d, n) -> n.toLowerCase().endsWith(".fit"));
        if (files != null) for (File f : files) button(f.getName(), () -> {
            try {
                FitWorkout.read(f);
                RideExtension.prefs(this).edit().putString("file", f.getPath()).apply();
                show("");
            } catch (Exception e) { show(e.getMessage()); }
        });
        button(tr("Dodaj plik FIT", "Add FIT file"), () -> {
            try {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1);
            } catch (Exception e) {
                show(tr("Skopiuj pliki przez USB do:\n", "Copy files over USB to:\n") + dir);
            }
        });
        EditText ftp = input("FTP (W)", "ftp", 0);
        EditText wkj = input("W\u2032 (kJ)", "wkj", 20);
        button(tr("Zapisz FTP i W\u2032", "Save FTP and W\u2032"), () -> {
            try {
                RideExtension.prefs(this).edit()
                        .putInt("ftp", Integer.parseInt(ftp.getText().toString()))
                        .putInt("wkj", Math.max(5, Integer.parseInt(wkj.getText().toString()))).apply();
                show(tr("Zapisano", "Saved"));
            } catch (NumberFormatException e) { show(tr("Wpisz liczby", "Enter numbers")); }
        });
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        setContentView(scroll);
    }

    private void label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        box.addView(t);
    }

    private void button(String s, Runnable action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(s);
        b.setOnClickListener(v -> action.run());
        box.addView(b);
    }

    private EditText input(String name, String key, int fallback) {
        label(name);
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setText(String.valueOf(RideExtension.prefs(this).getInt(key, fallback)));
        box.addView(e);
        return e;
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null) return;
        try (InputStream in = getContentResolver().openInputStream(data.getData())) {
            File f = new File(getExternalFilesDir(null), "import-" + System.currentTimeMillis() + ".fit");
            try (android.database.Cursor c = getContentResolver().query(data.getData(), null, null, null, null)) {
                if (c != null && c.moveToFirst()) f = new File(getExternalFilesDir(null),
                        new File(c.getString(c.getColumnIndexOrThrow("_display_name"))).getName());
            }
            Files.copy(in, f.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) { show(e.getMessage()); }
    }
}

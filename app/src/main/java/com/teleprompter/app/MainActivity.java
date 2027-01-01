package com.teleprompter.app;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private EditText script;
    private SeekBar speed;
    private SeekBar size;
    private CheckBox mirror;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("tp", MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        script = new EditText(this);
        script.setHint("Tulis atau tempel naskah di sini...");
        script.setGravity(Gravity.TOP);
        script.setText(prefs.getString("text", ""));
        root.addView(script, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        speed = slider(root, "Kecepatan", 190, prefs.getInt("speed", 30));
        size = slider(root, "Ukuran huruf", 40, prefs.getInt("size", 10));

        mirror = new CheckBox(this);
        mirror.setText("Mode cermin");
        mirror.setChecked(prefs.getBoolean("mirror", false));
        root.addView(mirror);

        Button start = new Button(this);
        start.setText("Tampilkan teks melayang");
        start.setOnClickListener(v -> startOverlay());
        root.addView(start);

        setContentView(root);
    }

    private SeekBar slider(LinearLayout root, String label, int max, int value) {
        TextView title = new TextView(this);
        title.setText(label);
        root.addView(title);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max);
        bar.setProgress(value);
        root.addView(bar);
        return bar;
    }

    private void save() {
        prefs.edit()
                .putString("text", script.getText().toString())
                .putInt("speed", speed.getProgress())
                .putInt("size", size.getProgress())
                .putBoolean("mirror", mirror.isChecked())
                .apply();
    }

    @Override
    protected void onPause() {
        super.onPause();
        save();
    }

    private void startOverlay() {
        if (script.getText().toString().trim().isEmpty()) {
            Toast.makeText(this, "Naskah masih kosong", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izinkan 'Tampil di atas aplikasi lain', lalu kembali", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        save();
        startForegroundService(new Intent(this, OverlayService.class));
        Toast.makeText(this, "Sekarang buka aplikasi kamera", Toast.LENGTH_LONG).show();
        moveTaskToBack(true);
    }
}

package com.teleprompter.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.Choreographer;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class OverlayService extends Service implements Choreographer.FrameCallback {
    private WindowManager windows;
    private WindowManager.LayoutParams params;
    private LinearLayout panel;
    private ScrollView scroll;
    private TextView play;
    private LinearLayout bar;
    private int sizeLevel;     // 0 = tipis, 1 = sedang, 2 = lebar
    private boolean running;
    private float position;
    private long lastFrame;
    private int speed;
    private RotateLayout frame;
    private TextView text;
    private OrientationEventListener sensor;
    private int deviceDegrees; // arah HP menurut sensor: 0, 90, 180, 270
    private int angle;         // putaran panel terhadap layar

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        goForeground();
        removePanel();
        showPanel();
        return START_NOT_STICKY;
    }

    private void goForeground() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(
                new NotificationChannel("tp", "Teleprompter", NotificationManager.IMPORTANCE_LOW));
        Notification note = new Notification.Builder(this, "tp")
                .setContentTitle("Teleprompter aktif")
                .setSmallIcon(R.drawable.ic_app)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, note);
        }
    }

    private void showPanel() {
        SharedPreferences prefs = getSharedPreferences("tp", MODE_PRIVATE);
        speed = 10 + prefs.getInt("speed", 30);
        sizeLevel = prefs.getInt("panel", 0);
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.argb(100, 0, 0, 0));

        TextView handle = new TextView(this);
        handle.setText("≡ Geser");
        handle.setTextColor(Color.LTGRAY);
        handle.setGravity(Gravity.CENTER);
        handle.setPadding(0, dp(6), 0, dp(6));
        handle.setOnTouchListener(new View.OnTouchListener() {
            private float startX;
            private float startY;
            private int startOffset;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                boolean sideways = angle % 180 != 0;
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    startX = event.getRawX();
                    startY = event.getRawY();
                    startOffset = sideways ? params.x : params.y;
                } else if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    // Jarak dihitung dari tepi layar tempat panel menempel
                    float moved = sideways ? event.getRawX() - startX : event.getRawY() - startY;
                    if (angle == 90 || angle == 180) {
                        moved = -moved;
                    }
                    int offset = Math.max(0, startOffset + (int) moved);
                    if (sideways) {
                        params.x = offset;
                    } else {
                        params.y = offset;
                    }
                    windows.updateViewLayout(frame, params);
                }
                return true;
            }
        });
        scroll = new ScrollView(this);
        text = new TextView(this);
        text.setText(prefs.getString("text", ""));
        text.setTextColor(Color.WHITE);
        text.setShadowLayer(6, 0, 0, Color.BLACK);
        text.setLineSpacing(0, 0.95f);
        text.setOnClickListener(v -> setRunning(!running));
        text.setTextSize(20 + prefs.getInt("size", 10));
        text.setGravity(Gravity.CENTER_HORIZONTAL);
        scroll.addView(text);
        if (prefs.getBoolean("mirror", false)) {
            scroll.setScaleX(-1);
        }
        panel.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        bar = new LinearLayout(this);
        bar.setBackgroundColor(Color.argb(150, 0, 0, 0));
        bar.addView(handle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2));
        play = button(bar, "▶", v -> setRunning(!running));
        button(bar, "−", v -> speed = Math.max(10, speed - 5));
        button(bar, "+", v -> speed = Math.min(200, speed + 5));
        button(bar, "↺", v -> {
            setRunning(false);
            scroll.scrollTo(0, 0);
        });
        button(bar, "⤢", v -> {
            sizeLevel = (sizeLevel + 1) % 3;
            prefs.edit().putInt("panel", sizeLevel).apply();
            update();
        });
        button(bar, "✕", v -> stopSelf());
        panel.addView(bar);

        params = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT);
        windows = getSystemService(WindowManager.class);
        frame = new RotateLayout(this);
        frame.addView(panel);
        applyRotation();
        windows.addView(frame, params);

        sensor = new OrientationEventListener(this) {
            @Override
            public void onOrientationChanged(int degrees) {
                if (degrees == ORIENTATION_UNKNOWN) {
                    return; // HP mendatar: pertahankan arah terakhir
                }
                int nearest = ((degrees + 45) / 90 * 90) % 360;
                int distance = Math.abs(degrees - nearest);
                distance = Math.min(distance, 360 - distance);
                // Abaikan posisi serong supaya panel tidak bolak-balik
                if (distance <= 30 && nearest != deviceDegrees) {
                    deviceDegrees = nearest;
                    update();
                }
            }
        };
        sensor.enable();
    }

    /** Mengatur ukuran, posisi, dan putaran panel sesuai arah HP dan layar. */
    private void applyRotation() {
        Display display = getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        DisplayMetrics screen = new DisplayMetrics();
        display.getRealMetrics(screen);
        int rotation = display.getRotation();
        int shown = rotation == Surface.ROTATION_90 ? 90
                : rotation == Surface.ROTATION_180 ? 180
                : rotation == Surface.ROTATION_270 ? 270 : 0;
        int next = (720 - deviceDegrees - shown) % 360;
        if (next != angle) {
            angle = next;
            params.x = 0;
            params.y = 0;
        }

        boolean sideways = angle % 180 != 0;
        // Bagian layar yang dipakai panel untuk ukuran tipis, sedang, lebar
        float[] sideShares = {0.26f, 0.34f, 0.44f};
        float[] flatShares = {0.18f, 0.25f, 0.35f};
        int thickness = sideways
                ? (int) (screen.widthPixels * sideShares[sizeLevel])
                : (int) (screen.heightPixels * flatShares[sizeLevel]);
        params.width = sideways ? thickness : ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = sideways ? (int) (screen.heightPixels * 0.75f) : thickness;
        params.gravity = angle == 0 ? Gravity.TOP
                : angle == 180 ? Gravity.BOTTOM
                : angle == 270 ? Gravity.LEFT : Gravity.RIGHT;
        // Ruang kosong di bawah supaya baris terakhir bisa naik ke atas
        text.setPadding(dp(8), dp(4), dp(8), thickness);
        frame.setAngle(angle);
    }

    private void update() {
        if (frame != null) {
            applyRotation();
            windows.updateViewLayout(frame, params);
        }
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        update();
    }

    private TextView button(LinearLayout bar, String label, View.OnClickListener action) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextColor(Color.WHITE);
        button.setTextSize(18);
        button.setGravity(Gravity.CENTER);
        button.setPadding(0, dp(4), 0, dp(4));
        button.setOnClickListener(action);
        bar.addView(button, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return button;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private void setRunning(boolean on) {
        running = on;
        play.setText(on ? "❚❚" : "▶");
        // Selama teks berjalan tombol disembunyikan; ketuk teks untuk jeda
        bar.setVisibility(on ? View.GONE : View.VISIBLE);
        Choreographer.getInstance().removeFrameCallback(this);
        if (on) {
            position = scroll.getScrollY();
            lastFrame = 0;
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    @Override
    public void doFrame(long now) {
        if (!running) {
            return;
        }
        if (lastFrame != 0) {
            // Teks digeser dengan jari: lanjutkan dari posisi baru
            if (Math.abs(scroll.getScrollY() - position) > 3) {
                position = scroll.getScrollY();
            }
            float density = getResources().getDisplayMetrics().density;
            position += speed * density * Math.min(now - lastFrame, 100_000_000L) / 1e9f;
            scroll.scrollTo(0, (int) position);
            int end = scroll.getChildAt(0).getHeight() - scroll.getHeight();
            if (position >= end) {
                setRunning(false);
                return;
            }
        }
        lastFrame = now;
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void removePanel() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
        if (sensor != null) {
            sensor.disable();
            sensor = null;
        }
        if (frame != null) {
            windows.removeView(frame);
            frame = null;
        }
    }

    @Override
    public void onDestroy() {
        removePanel();
        super.onDestroy();
    }
}

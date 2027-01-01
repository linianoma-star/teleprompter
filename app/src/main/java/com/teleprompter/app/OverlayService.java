package com.teleprompter.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class OverlayService extends Service implements Choreographer.FrameCallback {
    private WindowManager windows;
    private WindowManager.LayoutParams params;
    private LinearLayout panel;
    private ScrollView scroll;
    private Button play;
    private boolean running;
    private float position;
    private long lastFrame;
    private int speed;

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
        DisplayMetrics screen = getResources().getDisplayMetrics();
        int height = (int) (screen.heightPixels * 0.35f);

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.argb(170, 0, 0, 0));

        TextView handle = new TextView(this);
        handle.setText("≡  Geser di sini");
        handle.setTextColor(Color.LTGRAY);
        handle.setGravity(Gravity.CENTER);
        handle.setPadding(0, 16, 0, 16);
        handle.setOnTouchListener(new View.OnTouchListener() {
            private float startY;
            private int startTop;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    startY = event.getRawY();
                    startTop = params.y;
                } else if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    params.y = Math.max(0, startTop + (int) (event.getRawY() - startY));
                    windows.updateViewLayout(panel, params);
                }
                return true;
            }
        });
        panel.addView(handle);

        scroll = new ScrollView(this);
        TextView text = new TextView(this);
        text.setText(prefs.getString("text", ""));
        text.setTextColor(Color.WHITE);
        text.setTextSize(20 + prefs.getInt("size", 10));
        text.setGravity(Gravity.CENTER_HORIZONTAL);
        // Ruang kosong di bawah supaya baris terakhir bisa naik ke atas
        text.setPadding(24, 24, 24, height);
        scroll.addView(text);
        if (prefs.getBoolean("mirror", false)) {
            scroll.setScaleX(-1);
        }
        panel.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout bar = new LinearLayout(this);
        play = button(bar, "▶", v -> setRunning(!running));
        button(bar, "−", v -> speed = Math.max(10, speed - 5));
        button(bar, "+", v -> speed = Math.min(200, speed + 5));
        button(bar, "Ulang", v -> {
            setRunning(false);
            scroll.scrollTo(0, 0);
        });
        button(bar, "✕", v -> stopSelf());
        panel.addView(bar);

        params = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                height,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP;
        windows = getSystemService(WindowManager.class);
        windows.addView(panel, params);
    }

    private Button button(LinearLayout bar, String label, View.OnClickListener action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(action);
        bar.addView(button, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return button;
    }

    private void setRunning(boolean on) {
        running = on;
        play.setText(on ? "❚❚" : "▶");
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
        if (panel != null) {
            windows.removeView(panel);
            panel = null;
        }
    }

    @Override
    public void onDestroy() {
        removePanel();
        super.onDestroy();
    }
}

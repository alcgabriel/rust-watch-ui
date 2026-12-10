package com.example.rustwatch;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import java.nio.ByteBuffer;
import java.util.Calendar;

public class MainActivity extends Activity implements SurfaceHolder.Callback, SensorEventListener {

    static {
        System.loadLibrary("rust_watch");
    }

    private static native void renderFrame(
            ByteBuffer buffer, int width, int height,
            int hour, int minute, int second, int battery,
            int heartRate, int recording, int elapsedSec, int logCount,
            int[] hrHistory, int hrHistoryLen);

    private static native int onSwipe(int dir);

    private SurfaceView surfaceView;
    private SurfaceHolder holder;
    private Bitmap bitmap;
    private ByteBuffer buffer;
    private int width = 360;
    private int height = 360;
    private boolean running = false;

    private SensorManager sensorManager;
    private Sensor hrSensor;
    private int liveHeartRate = -1;
    private int currentPage = 0;
    private float downX = 0f;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable frameLoop = new Runnable() {
        @Override
        public void run() {
            if (!running || holder == null) return;
            drawOnce();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensorManager != null) {
            hrSensor = sensorManager.getDefaultSensor(Sensor.TYPE_HEART_RATE);
        }

        surfaceView = new SurfaceView(this) {
            @Override
            public boolean onTouchEvent(MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    downX = event.getX();
                    return true;
                }
                if (event.getAction() == MotionEvent.ACTION_UP) {
                    float dx = event.getX() - downX;
                    if (Math.abs(dx) > 50) {
                        currentPage = onSwipe(dx < 0 ? 1 : -1);
                        updateHrSensor();
                        drawOnce();
                        return true;
                    }
                    if (currentPage == 1 && event.getY() > height * 0.62f) {
                        toggleRecording();
                        drawOnce();
                        return true;
                    }
                }
                return super.onTouchEvent(event);
            }
        };
        surfaceView.getHolder().addCallback(this);
        setContentView(surfaceView);
    }

    private void toggleRecording() {
        Intent svc = new Intent(this, MonitorService.class);
        if (MonitorService.isRecording) {
            stopService(svc);
        } else {
            startForegroundService(svc);
        }
    }

    private void updateHrSensor() {
        if (sensorManager == null || hrSensor == null) return;
        if (running && currentPage == 1 && !MonitorService.isRecording) {
            sensorManager.registerListener(this, hrSensor, SensorManager.SENSOR_DELAY_NORMAL);
        } else {
            sensorManager.unregisterListener(this);
            liveHeartRate = -1;
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_HEART_RATE && event.values.length > 0) {
            int bpm = Math.round(event.values[0]);
            if (bpm > 0) {
                liveHeartRate = bpm;
                drawOnce();
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        this.holder = holder;
        running = true;
        updateHrSensor();
        handler.post(frameLoop);
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        this.width = width;
        this.height = height;
        if (bitmap != null) bitmap.recycle();
        bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        buffer = ByteBuffer.allocateDirect(width * height * 4);
        drawOnce();
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        running = false;
        updateHrSensor();
        handler.removeCallbacks(frameLoop);
        if (bitmap != null) {
            bitmap.recycle();
            bitmap = null;
        }
        buffer = null;
        this.holder = null;
    }

    private void drawOnce() {
        if (bitmap == null || buffer == null || holder == null) return;
        Calendar cal = Calendar.getInstance();
        BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
        int bat = bm != null ? bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) : -1;

        boolean rec = MonitorService.isRecording;
        int bpm = rec ? MonitorService.lastBpm : liveHeartRate;
        int elapsed = rec ? (int) ((System.currentTimeMillis() - MonitorService.startTimeMs) / 1000L) : 0;

        renderFrame(
                buffer, width, height,
                cal.get(Calendar.HOUR_OF_DAY),
                cal.get(Calendar.MINUTE),
                cal.get(Calendar.SECOND),
                bat,
                bpm,
                rec ? 1 : 0,
                elapsed,
                MonitorService.sampleCount,
                MonitorService.history,
                MonitorService.historyCount
        );
        buffer.rewind();
        bitmap.copyPixelsFromBuffer(buffer);
        Canvas canvas = holder.lockCanvas();
        if (canvas != null) {
            try {
                canvas.drawColor(Color.BLACK);
                canvas.drawBitmap(bitmap, 0, 0, null);
            } finally {
                holder.unlockCanvasAndPost(canvas);
            }
        }
    }
}

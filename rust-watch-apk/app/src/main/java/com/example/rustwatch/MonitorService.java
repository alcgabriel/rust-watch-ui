package com.example.rustwatch;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Background body-monitor logger using Eco periodic HR sampling (20s ON every 2 min)
 * plus hardware step counter, appending CSV rows to /sdcard/body_log.csv.
 */
public class MonitorService extends Service implements SensorEventListener {

    private static final String CHANNEL_ID = "body_monitor";
    private static final long WINDOW_ON_MS = 20_000L;
    private static final long CYCLE_PERIOD_MS = 120_000L;

    public static volatile boolean isRecording = false;
    public static volatile int lastBpm = -1;
    public static volatile int lastSteps = 0;
    public static volatile int sampleCount = 0;
    public static volatile long startTimeMs = 0L;
    public static final int MAX_HISTORY = 30;
    public static final int[] history = new int[MAX_HISTORY];
    public static volatile int historyCount = 0;

    private SensorManager sensorManager;
    private Sensor hrSensor;
    private Sensor stepSensor;
    private boolean hrActive = false;
    private int bestBpmInWindow = -1;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat isoFmt =
            new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);

    private final Runnable startWindow = new Runnable() {
        @Override
        public void run() {
            if (!isRecording) return;
            enableHr(true);
            handler.postDelayed(stopWindow, WINDOW_ON_MS);
            handler.postDelayed(this, CYCLE_PERIOD_MS);
        }
    };

    private final Runnable stopWindow = () -> {
        logSample(bestBpmInWindow);
        bestBpmInWindow = -1;
        enableHr(false);
    };

    @Override
    public void onCreate() {
        super.onCreate();
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensorManager != null) {
            hrSensor = sensorManager.getDefaultSensor(Sensor.TYPE_HEART_RATE);
            stepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!isRecording) {
            isRecording = true;
            sampleCount = 0;
            historyCount = 0;
            lastBpm = -1;
            bestBpmInWindow = -1;
            startTimeMs = System.currentTimeMillis();
            startForeground(1, buildNotification());
            if (sensorManager != null && stepSensor != null) {
                sensorManager.registerListener(this, stepSensor, SensorManager.SENSOR_DELAY_NORMAL);
            }
            handler.post(startWindow);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        isRecording = false;
        handler.removeCallbacks(startWindow);
        handler.removeCallbacks(stopWindow);
        enableHr(false);
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void enableHr(boolean on) {
        if (sensorManager == null || hrSensor == null) return;
        if (on && !hrActive) {
            hrActive = true;
            sensorManager.registerListener(this, hrSensor, SensorManager.SENSOR_DELAY_NORMAL);
        } else if (!on && hrActive) {
            hrActive = false;
            sensorManager.unregisterListener(this, hrSensor);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        int type = event.sensor.getType();
        if (type == Sensor.TYPE_HEART_RATE && event.values.length > 0) {
            int bpm = Math.round(event.values[0]);
            if (bpm > 0) {
                lastBpm = bpm;
                bestBpmInWindow = bpm;
            }
        } else if (type == Sensor.TYPE_STEP_COUNTER && event.values.length > 0) {
            lastSteps = Math.round(event.values[0]);
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private void logSample(int bpm) {
        if (bpm > 0) {
            if (historyCount < MAX_HISTORY) {
                history[historyCount++] = bpm;
            } else {
                System.arraycopy(history, 1, history, 0, MAX_HISTORY - 1);
                history[MAX_HISTORY - 1] = bpm;
            }
        }
        BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
        int bat = bm != null ? bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) : -1;

        File file = new File(Environment.getExternalStorageDirectory(), "body_log.csv");
        boolean writeHeader = !file.exists() || file.length() == 0;
        try (FileWriter fw = new FileWriter(file, true)) {
            if (writeHeader) {
                fw.write("timestamp,bpm,steps,battery_pct\n");
            }
            fw.write(isoFmt.format(new Date()) + "," + bpm + "," + lastSteps + "," + bat + "\n");
            sampleCount++;
        } catch (Exception ignored) {
        }
    }

    private Notification buildNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Body Monitor", NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
        return new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Body Monitor")
                .setContentText("Recording heart rate & steps")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setOngoing(true)
                .build();
    }
}

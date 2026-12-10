package com.example.rustwatch;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import java.nio.ByteBuffer;
import java.util.Calendar;

public class MainActivity extends Activity implements SurfaceHolder.Callback {

    static {
        System.loadLibrary("rust_watch");
    }

    private static native void renderFrame(
            ByteBuffer buffer, int width, int height,
            int hour, int minute, int second, int battery);

    private static native void onTap(int x, int y);

    private SurfaceView surfaceView;
    private SurfaceHolder holder;
    private Bitmap bitmap;
    private ByteBuffer buffer;
    private int width = 360;
    private int height = 360;
    private boolean running = false;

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
        surfaceView = new SurfaceView(this) {
            @Override
            public boolean onTouchEvent(MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_UP) {
                    onTap((int) event.getX(), (int) event.getY());
                    drawOnce();
                    return true;
                }
                return event.getAction() == MotionEvent.ACTION_DOWN || super.onTouchEvent(event);
            }
        };
        surfaceView.getHolder().addCallback(this);
        setContentView(surfaceView);
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        this.holder = holder;
        running = true;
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

        renderFrame(
                buffer, width, height,
                cal.get(Calendar.HOUR_OF_DAY),
                cal.get(Calendar.MINUTE),
                cal.get(Calendar.SECOND),
                bat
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

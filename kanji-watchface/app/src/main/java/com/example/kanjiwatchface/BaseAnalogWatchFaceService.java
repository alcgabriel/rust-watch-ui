package com.example.kanjiwatchface;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.support.wearable.watchface.CanvasWatchFaceService;
import android.support.wearable.watchface.WatchFaceStyle;
import android.view.SurfaceHolder;

import java.util.Calendar;

/** Shared analog watch face renderer with a drawable background and outlined hands. */
public abstract class BaseAnalogWatchFaceService extends CanvasWatchFaceService {

    protected abstract int getBackgroundResId();

    @Override
    public Engine onCreateEngine() {
        return new Engine();
    }

    private class Engine extends CanvasWatchFaceService.Engine {
        private final Calendar calendar = Calendar.getInstance();
        private final Handler tickHandler = new Handler(Looper.getMainLooper());
        private final Runnable tickRunnable = new Runnable() {
            @Override
            public void run() {
                invalidate();
                if (isVisible() && !ambient) {
                    long delay = 1000L - (System.currentTimeMillis() % 1000L);
                    tickHandler.postDelayed(this, delay);
                }
            }
        };

        private Bitmap rawBg;
        private Bitmap scaledBg;
        private Paint bgPaint;
        private Paint handOutlinePaint;
        private Paint hourHandPaint;
        private Paint minuteHandPaint;
        private Paint secondHandPaint;
        private Paint centerCapPaint;

        private boolean ambient;

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            setWatchFaceStyle(new WatchFaceStyle.Builder(BaseAnalogWatchFaceService.this).build());

            rawBg = BitmapFactory.decodeResource(getResources(), getBackgroundResId());
            bgPaint = new Paint(Paint.FILTER_BITMAP_FLAG);

            handOutlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            handOutlinePaint.setColor(Color.WHITE);
            handOutlinePaint.setStrokeCap(Paint.Cap.ROUND);

            hourHandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            hourHandPaint.setColor(Color.parseColor("#181818"));
            hourHandPaint.setStrokeCap(Paint.Cap.ROUND);
            hourHandPaint.setStrokeWidth(10f);

            minuteHandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            minuteHandPaint.setColor(Color.parseColor("#181818"));
            minuteHandPaint.setStrokeCap(Paint.Cap.ROUND);
            minuteHandPaint.setStrokeWidth(7f);

            secondHandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            secondHandPaint.setColor(Color.parseColor("#E53935"));
            secondHandPaint.setStrokeCap(Paint.Cap.ROUND);
            secondHandPaint.setStrokeWidth(3.5f);

            centerCapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            centerCapPaint.setColor(Color.parseColor("#181818"));
        }

        @Override
        public void onDestroy() {
            tickHandler.removeCallbacks(tickRunnable);
            if (scaledBg != null && scaledBg != rawBg) {
                scaledBg.recycle();
            }
            if (rawBg != null) {
                rawBg.recycle();
            }
            super.onDestroy();
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            super.onSurfaceChanged(holder, format, width, height);
            if (rawBg != null && width > 0 && height > 0) {
                if (scaledBg != null && scaledBg != rawBg) {
                    scaledBg.recycle();
                }
                scaledBg = Bitmap.createScaledBitmap(rawBg, width, height, true);
            }
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            super.onVisibilityChanged(visible);
            updateTimer();
        }

        @Override
        public void onAmbientModeChanged(boolean inAmbientMode) {
            super.onAmbientModeChanged(inAmbientMode);
            if (ambient != inAmbientMode) {
                ambient = inAmbientMode;
                hourHandPaint.setColor(inAmbientMode ? Color.LTGRAY : Color.parseColor("#181818"));
                minuteHandPaint.setColor(inAmbientMode ? Color.WHITE : Color.parseColor("#181818"));
                updateTimer();
                invalidate();
            }
        }

        @Override
        public void onTimeTick() {
            super.onTimeTick();
            invalidate();
        }

        private void updateTimer() {
            tickHandler.removeCallbacks(tickRunnable);
            if (isVisible() && !ambient) {
                tickHandler.post(tickRunnable);
            }
        }

        @Override
        public void onDraw(Canvas canvas, Rect bounds) {
            calendar.setTimeInMillis(System.currentTimeMillis());

            if (ambient || scaledBg == null) {
                canvas.drawColor(Color.BLACK);
            } else {
                canvas.drawBitmap(scaledBg, 0, 0, bgPaint);
            }

            float cx = bounds.exactCenterX();
            float cy = bounds.exactCenterY();
            float radius = Math.min(bounds.width(), bounds.height()) / 2f;

            float seconds = calendar.get(Calendar.SECOND);
            float minutes = calendar.get(Calendar.MINUTE) + seconds / 60f;
            float hours = calendar.get(Calendar.HOUR) + minutes / 60f;

            float hourLen = radius * 0.48f;
            float minLen = radius * 0.72f;
            float secLen = radius * 0.82f;

            drawHand(canvas, cx, cy, hours * 30f, hourLen, hourHandPaint, !ambient, 14f);
            drawHand(canvas, cx, cy, minutes * 6f, minLen, minuteHandPaint, !ambient, 11f);

            if (!ambient) {
                drawHand(canvas, cx, cy, seconds * 6f, secLen, secondHandPaint, false, 0f);
                canvas.drawCircle(cx, cy, 8f, handOutlinePaint);
                canvas.drawCircle(cx, cy, 5.5f, centerCapPaint);
            } else {
                canvas.drawCircle(cx, cy, 5f, minuteHandPaint);
            }
        }

        private void drawHand(Canvas canvas, float cx, float cy, float degrees, float length,
                              Paint paint, boolean drawOutline, float outlineWidth) {
            double rad = Math.toRadians(degrees - 90.0);
            float endX = cx + (float) (Math.cos(rad) * length);
            float endY = cy + (float) (Math.sin(rad) * length);
            if (drawOutline) {
                handOutlinePaint.setStrokeWidth(outlineWidth);
                canvas.drawLine(cx, cy, endX, endY, handOutlinePaint);
            }
            canvas.drawLine(cx, cy, endX, endY, paint);
        }
    }
}

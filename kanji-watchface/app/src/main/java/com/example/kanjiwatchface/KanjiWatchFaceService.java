package com.example.kanjiwatchface;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Environment;
import android.support.wearable.watchface.CanvasWatchFaceService;
import android.support.wearable.watchface.WatchFaceStyle;
import android.view.SurfaceHolder;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

public class KanjiWatchFaceService extends CanvasWatchFaceService {

    private static final String[] KANJI_DIGITS = {
            "", "一", "二", "三", "四", "五", "六", "七", "八", "九"
    };

    private static final String[] KANJI_HOURS = {
            "十二時", "一時", "二時", "三時", "四時", "五時",
            "六時", "七時", "八時", "九時", "十時", "十一時"
    };

    private static final int CORAL = Color.parseColor("#FF8A65");

    private static class Word {
        final String kanji;
        final String kana;
        final String meaning;

        Word(String kanji, String kana, String meaning) {
            this.kanji = kanji;
            this.kana = kana;
            this.meaning = meaning;
        }
    }

    @Override
    public Engine onCreateEngine() {
        return new Engine();
    }

    private class Engine extends CanvasWatchFaceService.Engine {
        private final Calendar calendar = Calendar.getInstance();

        private final List<Word> words = new ArrayList<>();
        private int wordIndex = 0;
        private int lastHour = -1;
        private long lastWakeAdvanceMs = 0L;

        private Paint hourPaint;
        private Paint minLeftPaint;
        private Paint minRightPaint;
        private Paint vocabTitlePaint;
        private Paint vocabMeaningPaint;

        private boolean ambient;

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);

            setWatchFaceStyle(new WatchFaceStyle.Builder(KanjiWatchFaceService.this)
                    .setAcceptsTapEvents(true)
                    .build());

            hourPaint = makePaint(CORAL, 58f, true, Paint.Align.LEFT);
            minLeftPaint = makePaint(Color.WHITE, 58f, true, Paint.Align.LEFT);
            minRightPaint = makePaint(Color.WHITE, 58f, true, Paint.Align.RIGHT);
            vocabTitlePaint = makePaint(Color.parseColor("#80CBC4"), 24f, true, Paint.Align.CENTER);
            vocabMeaningPaint = makePaint(Color.parseColor("#BBBBBB"), 20f, false, Paint.Align.CENTER);

            loadWords();
        }

        private Paint makePaint(int color, float size, boolean bold, Paint.Align align) {
            Paint p = new Paint();
            p.setColor(color);
            p.setTextSize(size);
            p.setAntiAlias(true);
            p.setTextAlign(align);
            p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            return p;
        }

        private void loadWords() {
            words.clear();
            File external = new File(Environment.getExternalStorageDirectory(), "kanji_words.tsv");
            if (external.exists() && external.canRead()) {
                try (InputStream is = new FileInputStream(external)) {
                    readStream(is);
                } catch (Exception ignored) {
                }
            }
            if (words.isEmpty()) {
                try (InputStream is = getAssets().open("words.tsv")) {
                    readStream(is);
                } catch (Exception ignored) {
                }
            }
            if (words.isEmpty()) {
                words.add(new Word("日本語", "にほんご", "Japanese"));
            } else {
                Collections.shuffle(words);
            }
        }

        private void readStream(InputStream is) throws Exception {
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] parts = line.split("\t", 3);
                if (parts.length >= 3) {
                    words.add(new Word(parts[0].trim(), parts[1].trim(), parts[2].trim()));
                } else if (parts.length == 2) {
                    words.add(new Word(parts[0].trim(), "", parts[1].trim()));
                }
            }
        }

        private void advanceOnWake() {
            long now = System.currentTimeMillis();
            if (!words.isEmpty() && now - lastWakeAdvanceMs > 1000L) {
                wordIndex = (wordIndex + 1) % words.size();
                lastWakeAdvanceMs = now;
            }
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            super.onVisibilityChanged(visible);
            if (visible) {
                advanceOnWake();
                invalidate();
            }
        }

        @Override
        public void onAmbientModeChanged(boolean inAmbientMode) {
            super.onAmbientModeChanged(inAmbientMode);
            if (ambient != inAmbientMode) {
                ambient = inAmbientMode;
                if (!inAmbientMode) {
                    advanceOnWake();
                }
                hourPaint.setAntiAlias(!inAmbientMode);
                minLeftPaint.setAntiAlias(!inAmbientMode);
                minRightPaint.setAntiAlias(!inAmbientMode);
                hourPaint.setColor(inAmbientMode ? Color.LTGRAY : CORAL);
                vocabTitlePaint.setColor(inAmbientMode ? Color.GRAY : Color.parseColor("#80CBC4"));
                invalidate();
            }
        }

        @Override
        public void onTimeTick() {
            super.onTimeTick();
            calendar.setTimeInMillis(System.currentTimeMillis());
            int hour = calendar.get(Calendar.HOUR_OF_DAY);
            if (lastHour != -1 && hour != lastHour && !words.isEmpty()) {
                wordIndex = (wordIndex + 1) % words.size();
            }
            lastHour = hour;
            invalidate();
        }

        @Override
        public void onTapCommand(int tapType, int x, int y, long eventTime) {
            if (tapType == TAP_TYPE_TAP && !words.isEmpty()) {
                wordIndex = (wordIndex + 1) % words.size();
                invalidate();
            }
        }

        @Override
        public void onDraw(Canvas canvas, Rect bounds) {
            calendar.setTimeInMillis(System.currentTimeMillis());
            int hour24 = calendar.get(Calendar.HOUR_OF_DAY);
            int hour12 = calendar.get(Calendar.HOUR); // 0..11
            int minute = calendar.get(Calendar.MINUTE);
            if (lastHour == -1) lastHour = hour24;

            canvas.drawColor(Color.BLACK);

            float w = bounds.width();
            float h = bounds.height();
            float cx = bounds.exactCenterX();
            float leftX = w * 0.16f;
            float rightX = w * 0.84f;

            // 1. Hour in coral, left-aligned (e.g. 三時)
            String hourStr = KANJI_HOURS[hour12];
            canvas.drawText(hourStr, leftX, h * 0.28f, hourPaint);

            // 2 & 3. Minutes split cleanly like "Twenty" / "Six"
            String line2 = "";
            String line3 = "";
            if (minute == 0) {
                line3 = "ちょうど";
            } else if (minute < 10) {
                line3 = KANJI_DIGITS[minute] + "分";
            } else {
                int tens = minute / 10;
                int ones = minute % 10;
                String tensStr = (tens == 1 ? "" : KANJI_DIGITS[tens]) + "十";
                if (ones == 0) {
                    line2 = tensStr + "分";
                } else {
                    line2 = tensStr;
                    line3 = KANJI_DIGITS[ones] + "分";
                }
            }

            if (!line2.isEmpty()) {
                canvas.drawText(line2, leftX, h * 0.44f, minLeftPaint);
            }
            if (!line3.isEmpty()) {
                canvas.drawText(line3, rightX, h * 0.60f, minRightPaint);
            }

            // 4. Vocab word cleanly at the bottom (no counter)
            Word word = words.get(wordIndex % words.size());
            String header = word.kana.isEmpty() ? word.kanji : (word.kanji + " · " + word.kana);
            canvas.drawText(header, cx, h * 0.77f, vocabTitlePaint);
            if (!ambient) {
                drawCenteredWrapped(canvas, word.meaning, cx, h * 0.85f, w * 0.68f, vocabMeaningPaint);
            }
        }

        private void drawCenteredWrapped(Canvas canvas, String text, float cx, float startY, float maxWidth, Paint paint) {
            if (paint.measureText(text) <= maxWidth) {
                canvas.drawText(text, cx, startY, paint);
                return;
            }
            String[] tokens = text.split(" ");
            StringBuilder line = new StringBuilder();
            float y = startY;
            float lineHeight = paint.getTextSize() * 1.2f;
            for (String tok : tokens) {
                String test = line.length() == 0 ? tok : line + " " + tok;
                if (paint.measureText(test) > maxWidth && line.length() > 0) {
                    canvas.drawText(line.toString(), cx, y, paint);
                    line = new StringBuilder(tok);
                    y += lineHeight;
                } else {
                    line = new StringBuilder(test);
                }
            }
            if (line.length() > 0) {
                canvas.drawText(line.toString(), cx, y, paint);
            }
        }
    }
}

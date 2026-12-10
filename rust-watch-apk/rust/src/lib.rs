use jni::objects::{JByteBuffer, JClass, JIntArray};
use jni::sys::jint;
use jni::JNIEnv;
use std::io::Cursor;
use std::sync::atomic::{AtomicI32, Ordering};
use std::sync::{Mutex, OnceLock};
use tiny_skia::{Color, LineCap, Paint, PathBuilder, Pixmap, PixmapPaint, Rect, Stroke, Transform};

static PAGE: AtomicI32 = AtomicI32::new(0);
static BG_CACHE: OnceLock<Mutex<Option<(u32, u32, Pixmap)>>> = OnceLock::new();

const DIAL_PNG: &[u8] = include_bytes!("../assets/waves_bg.png");

fn get_or_scale_bg(width: u32, height: u32) -> Option<Pixmap> {
    let lock = BG_CACHE.get_or_init(|| Mutex::new(None));
    let mut guard = lock.lock().ok()?;
    if let Some((cw, ch, ref pix)) = *guard {
        if cw == width && ch == height {
            return Some(pix.clone());
        }
    }

    let decoder = png::Decoder::new(Cursor::new(DIAL_PNG));
    let mut reader = decoder.read_info().ok()?;
    let mut raw = vec![0; reader.output_buffer_size()];
    let info = reader.next_frame(&mut raw).ok()?;
    let src_bytes = &raw[..info.buffer_size()];

    let mut src_pix = Pixmap::new(info.width, info.height)?;
    let dst = src_pix.data_mut();
    match info.color_type {
        png::ColorType::Rgba => {
            for (d, s) in dst.chunks_exact_mut(4).zip(src_bytes.chunks_exact(4)) {
                let a = s[3] as u16;
                d[0] = ((s[0] as u16 * a) / 255) as u8;
                d[1] = ((s[1] as u16 * a) / 255) as u8;
                d[2] = ((s[2] as u16 * a) / 255) as u8;
                d[3] = s[3];
            }
        }
        png::ColorType::Rgb => {
            for (d, s) in dst.chunks_exact_mut(4).zip(src_bytes.chunks_exact(3)) {
                d[0] = s[0];
                d[1] = s[1];
                d[2] = s[2];
                d[3] = 255;
            }
        }
        _ => return None,
    }

    let mut scaled = Pixmap::new(width, height)?;
    scaled.fill(Color::BLACK);
    let sx = width as f32 / info.width as f32;
    let sy = height as f32 / info.height as f32;
    scaled.draw_pixmap(
        0,
        0,
        src_pix.as_ref(),
        &PixmapPaint {
            quality: tiny_skia::FilterQuality::Bilinear,
            ..PixmapPaint::default()
        },
        Transform::from_scale(sx, sy),
        None,
    );

    *guard = Some((width, height, scaled.clone()));
    Some(scaled)
}

fn draw_hand(
    pixmap: &mut Pixmap,
    cx: f32,
    cy: f32,
    degrees: f32,
    length: f32,
    width: f32,
    color: Color,
    outline: Option<(f32, Color)>,
) {
    let rad = (degrees - 90.0).to_radians();
    let ex = cx + rad.cos() * length;
    let ey = cy + rad.sin() * length;

    let mut pb = PathBuilder::new();
    pb.move_to(cx, cy);
    pb.line_to(ex, ey);
    let Some(path) = pb.finish() else {
        return;
    };

    if let Some((ow, oc)) = outline {
        let mut p = Paint::default();
        p.set_color(oc);
        p.anti_alias = true;
        let stroke = Stroke {
            width: ow,
            line_cap: LineCap::Round,
            ..Stroke::default()
        };
        pixmap.stroke_path(&path, &p, &stroke, Transform::identity(), None);
    }

    let mut p = Paint::default();
    p.set_color(color);
    p.anti_alias = true;
    let stroke = Stroke {
        width,
        line_cap: LineCap::Round,
        ..Stroke::default()
    };
    pixmap.stroke_path(&path, &p, &stroke, Transform::identity(), None);
}

fn draw_circle(pixmap: &mut Pixmap, cx: f32, cy: f32, r: f32, color: Color) {
    if let Some(path) = PathBuilder::from_circle(cx, cy, r) {
        let mut p = Paint::default();
        p.set_color(color);
        p.anti_alias = true;
        pixmap.fill_path(&path, &p, tiny_skia::FillRule::Winding, Transform::identity(), None);
    }
}

fn glyph(ch: char) -> [u8; 7] {
    match ch {
        '0' => [0x0E, 0x11, 0x13, 0x15, 0x19, 0x11, 0x0E],
        '1' => [0x04, 0x0C, 0x04, 0x04, 0x04, 0x04, 0x0E],
        '2' => [0x0E, 0x11, 0x01, 0x02, 0x04, 0x08, 0x1F],
        '3' => [0x1F, 0x02, 0x04, 0x02, 0x01, 0x11, 0x0E],
        '4' => [0x02, 0x06, 0x0A, 0x12, 0x1F, 0x02, 0x02],
        '5' => [0x1F, 0x10, 0x1E, 0x01, 0x01, 0x11, 0x0E],
        '6' => [0x06, 0x08, 0x10, 0x1E, 0x11, 0x11, 0x0E],
        '7' => [0x1F, 0x01, 0x02, 0x04, 0x08, 0x08, 0x08],
        '8' => [0x0E, 0x11, 0x11, 0x0E, 0x11, 0x11, 0x0E],
        '9' => [0x0E, 0x11, 0x11, 0x0F, 0x01, 0x02, 0x0C],
        ':' => [0x00, 0x04, 0x04, 0x00, 0x04, 0x04, 0x00],
        '%' => [0x18, 0x19, 0x02, 0x04, 0x08, 0x13, 0x03],
        '-' => [0x00, 0x00, 0x00, 0x1F, 0x00, 0x00, 0x00],
        'A' => [0x0E, 0x11, 0x11, 0x1F, 0x11, 0x11, 0x11],
        'B' => [0x1E, 0x11, 0x11, 0x1E, 0x11, 0x11, 0x1E],
        'C' => [0x0E, 0x11, 0x10, 0x10, 0x10, 0x11, 0x0E],
        'E' => [0x1F, 0x10, 0x10, 0x1E, 0x10, 0x10, 0x1F],
        'G' => [0x0E, 0x11, 0x10, 0x17, 0x11, 0x11, 0x0F],
        'L' => [0x10, 0x10, 0x10, 0x10, 0x10, 0x10, 0x1F],
        'M' => [0x11, 0x1B, 0x15, 0x15, 0x11, 0x11, 0x11],
        'O' => [0x0E, 0x11, 0x11, 0x11, 0x11, 0x11, 0x0E],
        'P' => [0x1E, 0x11, 0x11, 0x1E, 0x10, 0x10, 0x10],
        'R' => [0x1E, 0x11, 0x11, 0x1E, 0x14, 0x12, 0x11],
        'S' => [0x0F, 0x10, 0x10, 0x0E, 0x01, 0x01, 0x1E],
        'T' => [0x1F, 0x04, 0x04, 0x04, 0x04, 0x04, 0x04],
        _ => [0; 7],
    }
}

#[inline]
fn put_px(buf: &mut [u8], w: i32, h: i32, x: i32, y: i32, r: u8, g: u8, b: u8) {
    if x < 0 || y < 0 || x >= w || y >= h {
        return;
    }
    let idx = ((y as usize) * (w as usize) + (x as usize)) * 4;
    buf[idx] = r;
    buf[idx + 1] = g;
    buf[idx + 2] = b;
    buf[idx + 3] = 0xFF;
}

fn draw_text(buf: &mut [u8], w: i32, h: i32, text: &str, cx: i32, y0: i32, scale: i32, r: u8, g: u8, b: u8) {
    let char_w = 6 * scale;
    let total_w = (text.chars().count() as i32) * char_w - scale;
    let mut x = cx - total_w / 2;
    for ch in text.chars() {
        for (row, bits) in glyph(ch).iter().enumerate() {
            for col in 0..5 {
                if (bits >> (4 - col)) & 1 == 1 {
                    for dy in 0..scale {
                        for dx in 0..scale {
                            put_px(buf, w, h, x + col * scale + dx, y0 + (row as i32) * scale + dy, r, g, b);
                        }
                    }
                }
            }
        }
        x += char_w;
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_rustwatch_MainActivity_onSwipe(
    _env: JNIEnv,
    _cls: JClass,
    dir: jint,
) -> jint {
    let cur = PAGE.load(Ordering::Relaxed);
    let next = (cur + if dir >= 0 { 1 } else { -1 }).rem_euclid(2);
    PAGE.store(next, Ordering::Relaxed);
    next
}

fn draw_hr_graph(pixmap: &mut Pixmap, w: f32, h: f32, pts: &[i32]) {
    let gx0 = w * 0.14;
    let gx1 = w * 0.86;
    let gy0 = h * 0.44;
    let gy1 = h * 0.63;

    // Subtle baseline
    let mut base_pb = PathBuilder::new();
    base_pb.move_to(gx0, gy1);
    base_pb.line_to(gx1, gy1);
    if let Some(base_path) = base_pb.finish() {
        let mut gp = Paint::default();
        gp.set_color(Color::from_rgba8(55, 55, 55, 255));
        pixmap.stroke_path(
            &base_path,
            &gp,
            &Stroke { width: 1.5, ..Stroke::default() },
            Transform::identity(),
            None,
        );
    }

    if pts.is_empty() {
        return;
    }

    let min_v = (*pts.iter().min().unwrap_or(&60) - 5).max(30) as f32;
    let max_v = (*pts.iter().max().unwrap_or(&120) + 5).max(min_v as i32 + 10) as f32;
    let span = (max_v - min_v).max(1.0);
    let gw = gx1 - gx0;
    let gh = gy1 - gy0;

    let mut pb = PathBuilder::new();
    let mut coords = Vec::with_capacity(pts.len());
    for (i, &bpm) in pts.iter().enumerate() {
        let x = if pts.len() == 1 {
            (gx0 + gx1) * 0.5
        } else {
            gx0 + (i as f32 / (pts.len() - 1) as f32) * gw
        };
        let norm = ((bpm as f32 - min_v) / span).clamp(0.0, 1.0);
        let y = gy1 - norm * gh;
        coords.push((x, y));
        if i == 0 {
            pb.move_to(x, y);
        } else {
            pb.line_to(x, y);
        }
    }

    if pts.len() >= 2 {
        if let Some(path) = pb.finish() {
            let mut lp = Paint::default();
            lp.set_color(Color::from_rgba8(229, 57, 53, 255));
            lp.anti_alias = true;
            pixmap.stroke_path(
                &path,
                &lp,
                &Stroke {
                    width: 3.0,
                    line_cap: LineCap::Round,
                    ..Stroke::default()
                },
                Transform::identity(),
                None,
            );
        }
    }

    let dot_col = Color::from_rgba8(255, 138, 101, 255);
    for (x, y) in coords {
        draw_circle(pixmap, x, y, 3.5, dot_col);
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_rustwatch_MainActivity_renderFrame(
    env: JNIEnv,
    _cls: JClass,
    buffer: JByteBuffer,
    width: jint,
    height: jint,
    hour: jint,
    minute: jint,
    second: jint,
    battery: jint,
    heart_rate: jint,
    recording: jint,
    elapsed_sec: jint,
    log_count: jint,
    hr_history: JIntArray,
    hr_history_len: jint,
) {
    let Ok(addr) = env.get_direct_buffer_address(&buffer) else {
        return;
    };
    let Ok(cap) = env.get_direct_buffer_capacity(&buffer) else {
        return;
    };
    let len = (width as usize) * (height as usize) * 4;
    if cap < len {
        return;
    }
    let buf = unsafe { std::slice::from_raw_parts_mut(addr, len) };

    let w = width.max(1) as u32;
    let h = height.max(1) as u32;

    let page = PAGE.load(Ordering::Relaxed).rem_euclid(2);
    if page == 1 {
        let mut pix = Pixmap::new(w, h).unwrap();
        pix.fill(Color::BLACK);

        let n = hr_history_len.clamp(0, 30) as usize;
        let mut pts = vec![0i32; n];
        if n > 0 {
            let _ = env.get_int_array_region(&hr_history, 0, &mut pts);
        }
        draw_hr_graph(&mut pix, w as f32, h as f32, &pts);

        // Button pill at bottom
        if let Some(rect) = Rect::from_xywh(
            (w as f32) * 0.25,
            (h as f32) * 0.72,
            (w as f32) * 0.50,
            (h as f32) * 0.15,
        ) {
            let mut p = Paint::default();
            p.set_color(if recording != 0 {
                Color::from_rgba8(60, 60, 60, 255)
            } else {
                Color::from_rgba8(210, 45, 45, 255)
            });
            pix.fill_rect(rect, &p, Transform::identity(), None);
        }

        buf.copy_from_slice(pix.data());

        let time_str = format!("{:02}:{:02}", hour.clamp(0, 23), minute.clamp(0, 59));
        draw_text(buf, width, height, &time_str, width / 2, height / 10, 3, 0x88, 0x88, 0x88);

        let hr_str = if heart_rate > 0 {
            format!("{} BPM", heart_rate)
        } else {
            "-- BPM".to_string()
        };
        draw_text(buf, width, height, &hr_str, width / 2, height / 5 + 8, 5, 0xE5, 0x39, 0x35);

        if recording != 0 {
            let mins = elapsed_sec.max(0) / 60;
            let secs = elapsed_sec.max(0) % 60;
            let rec_str = format!("REC {:02}:{:02} {}L", mins, secs, log_count.max(0));
            draw_text(buf, width, height, &rec_str, width / 2, (height * 65) / 100, 2, 0x80, 0xCB, 0xC4);
        } else if battery >= 0 {
            let bat_str = format!("BAT {}%", battery.min(100));
            draw_text(buf, width, height, &bat_str, width / 2, (height * 65) / 100, 2, 0x80, 0xCB, 0xC4);
        }

        let btn_label = if recording != 0 { "STOP" } else { "REC" };
        draw_text(buf, width, height, btn_label, width / 2, (height * 77) / 100, 4, 0xFF, 0xFF, 0xFF);
        return;
    }

    let mut pixmap = get_or_scale_bg(w, h).unwrap_or_else(|| {
        let mut p = Pixmap::new(w, h).unwrap();
        p.fill(Color::BLACK);
        p
    });

    let cx = w as f32 / 2.0;
    let cy = h as f32 / 2.0;
    let radius = w.min(h) as f32 / 2.0;

    let sec = second.clamp(0, 59) as f32;
    let min = minute.clamp(0, 59) as f32 + sec / 60.0;
    let hr = (hour % 12) as f32 + min / 60.0;

    let hand_dark = Color::from_rgba8(18, 18, 18, 255);
    let hand_red = Color::from_rgba8(229, 57, 53, 255);

    draw_hand(&mut pixmap, cx, cy, hr * 30.0, radius * 0.48, 10.0, Color::WHITE, Some((14.0, hand_dark)));
    draw_hand(&mut pixmap, cx, cy, min * 6.0, radius * 0.72, 7.0, Color::WHITE, Some((11.0, hand_dark)));
    draw_hand(&mut pixmap, cx, cy, sec * 6.0, radius * 0.80, 3.5, hand_red, None);

    draw_circle(&mut pixmap, cx, cy, 8.0, hand_dark);
    draw_circle(&mut pixmap, cx, cy, 5.5, Color::WHITE);

    buf.copy_from_slice(pixmap.data());
}

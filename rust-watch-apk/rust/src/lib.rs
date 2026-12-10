use jni::objects::{JByteBuffer, JClass};
use jni::sys::jint;
use jni::JNIEnv;
use std::sync::atomic::{AtomicU32, Ordering};

static MODE: AtomicU32 = AtomicU32::new(0);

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
        'R' => [0x1E, 0x11, 0x11, 0x1E, 0x14, 0x12, 0x11],
        'U' => [0x11, 0x11, 0x11, 0x11, 0x11, 0x11, 0x0E],
        'S' => [0x0F, 0x10, 0x10, 0x0E, 0x01, 0x01, 0x1E],
        'T' => [0x1F, 0x04, 0x04, 0x04, 0x04, 0x04, 0x04],
        'B' => [0x1E, 0x11, 0x11, 0x1E, 0x11, 0x11, 0x1E],
        'A' => [0x0E, 0x11, 0x11, 0x1F, 0x11, 0x11, 0x11],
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

fn draw_char(buf: &mut [u8], w: i32, h: i32, ch: char, x0: i32, y0: i32, scale: i32, r: u8, g: u8, b: u8) {
    let rows = glyph(ch);
    for (row, bits) in rows.iter().enumerate() {
        for col in 0..5 {
            if (bits >> (4 - col)) & 1 == 1 {
                for dy in 0..scale {
                    for dx in 0..scale {
                        put_px(buf, w, h, x0 + col * scale + dx, y0 + (row as i32) * scale + dy, r, g, b);
                    }
                }
            }
        }
    }
}

fn draw_text(buf: &mut [u8], w: i32, h: i32, text: &str, cx: i32, y0: i32, scale: i32, r: u8, g: u8, b: u8) {
    let char_w = 6 * scale;
    let total_w = (text.chars().count() as i32) * char_w - scale;
    let mut x = cx - total_w / 2;
    for ch in text.chars() {
        draw_char(buf, w, h, ch, x, y0, scale, r, g, b);
        x += char_w;
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_rustwatch_MainActivity_onTap(
    _env: JNIEnv,
    _cls: JClass,
    _x: jint,
    _y: jint,
) {
    MODE.fetch_add(1, Ordering::Relaxed);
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

    // Clear to OPAQUE black (A = 0xFF) so previous frames never bleed through!
    for px in buf.chunks_exact_mut(4) {
        px[0] = 0;
        px[1] = 0;
        px[2] = 0;
        px[3] = 0xFF;
    }

    let mode = MODE.load(Ordering::Relaxed) % 3;
    let (ar, ag, ab) = match mode {
        0 => (0xFF, 0x8A, 0x65), // coral
        1 => (0x80, 0xCB, 0xC4), // cyan
        _ => (0xCE, 0x93, 0xD8), // purple
    };

    draw_text(buf, width, height, "RUST", width / 2, height / 4 - 16, 4, ar, ag, ab);

    let time_str = format!("{:02}:{:02}", hour.clamp(0, 23), minute.clamp(0, 59));
    draw_text(buf, width, height, &time_str, width / 2, height / 2 - 24, 8, 0xFF, 0xFF, 0xFF);

    let sec_str = format!(":{:02}", second.clamp(0, 59));
    draw_text(buf, width, height, &sec_str, width / 2, (height * 2) / 3 + 6, 4, 0x88, 0x88, 0x88);

    if battery >= 0 {
        let bat_str = format!("BAT {}%", battery.min(100));
        draw_text(buf, width, height, &bat_str, width / 2, (height * 4) / 5 + 8, 3, ar, ag, ab);
    }
}

// Port of BoxBlur from VulkanMod by xCollateral and contributors, LGPL-3.0-only.
// https://github.com/xCollateral/VulkanMod/blob/dev/src/main/java/net/vulkanmod/render/chunk/build/color/BoxBlur.java
use jni::objects::{JClass, JIntArray};
use jni::sys::{jboolean, jint, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

fn horizontal(src: &[i32], dst: &mut [i32], y0: usize, width: usize, radius: usize) {
    let total = width + radius * 2;
    let div = (radius * 2 + 1) as i32;
    for y in y0..total {
        let (mut r, mut g, mut b) = (0, 0, 0);
        let accum = |c: i32| ((c >> 16) & 255, (c >> 8) & 255, c & 255);
        for x in 0..2 * radius + 1 {
            let (rr, gg, bb) = accum(src[x + y * total]); r += rr; g += gg; b += bb;
        }
        let pack = |r: i32, g: i32, b: i32| -> i32 {
            (0xff000000u32 | (((r / div) as u32 & 255) << 16) | (((g / div) as u32 & 255) << 8) | ((b / div) as u32 & 255)) as i32
        };
        dst[y + radius * total] = pack(r, g, b);
        for x in radius + 1..radius + width {
            let (rr, gg, bb) = accum(src[x - radius - 1 + y * total]); r -= rr; g -= gg; b -= bb;
            let (rr, gg, bb) = accum(src[x + radius + y * total]); r += rr; g += gg; b += bb;
            dst[y + x * total] = pack(r, g, b);
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_ru_apks_vulkanrust_NativeBlur_blurNative(
    env: JNIEnv, _class: JClass, buffer: JIntArray, temp: JIntArray, width: jint, radius: jint
) -> jboolean {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| -> jni::errors::Result<bool> {
        if !(1..=4096).contains(&width) || !(0..=256).contains(&radius) { return Ok(false); }
        let n = (width as usize + 2 * radius as usize).pow(2);
        if env.get_array_length(&buffer)? < n as i32 || env.get_array_length(&temp)? < n as i32 { return Ok(false); }
        let mut a = vec![0; n]; let mut b = vec![0; n];
        env.get_int_array_region(&buffer, 0, &mut a)?;
        env.get_int_array_region(&temp, 0, &mut b)?;
        horizontal(&a, &mut b, 0, width as usize, radius as usize);
        horizontal(&b, &mut a, radius as usize, width as usize, radius as usize);
        env.set_int_array_region(&temp, 0, &b)?;
        env.set_int_array_region(&buffer, 0, &a)?;
        Ok(true)
    }));
    if matches!(result, Ok(Ok(true))) { JNI_TRUE } else { JNI_FALSE }
}

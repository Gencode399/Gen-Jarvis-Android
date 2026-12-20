use std::ffi::CStr;
use std::os::raw::c_char;

/// Deterministic local search ranking shared by the TV launcher and Rust tests.
pub fn search_score(query: &str, label: &str) -> i32 {
    let q = query.trim().to_lowercase();
    let value = label.trim().to_lowercase();
    if q.is_empty() || value.is_empty() { return 0; }
    if value == q { return 1000; }
    if value.starts_with(&q) { return 800 - value.chars().count().min(200) as i32; }
    match value.find(&q) {
        Some(index) => 500 - index.min(400) as i32,
        None => {
            let mut score = 0;
            let mut at = 0;
            for ch in q.chars() {
                if let Some(offset) = value[at..].find(ch) {
                    score += 40 - (offset.min(39) as i32);
                    at += offset + ch.len_utf8();
                } else { return 0; }
            }
            score.max(1)
        }
    }
}

pub fn profile_accent(profile: i32) -> u32 {
    match profile { 1 => 0xFF71B7D0, 2 => 0xFFB79BDD, _ => 0xFFE5B85C }
}

pub fn tile_scale_percent(focused: bool) -> i32 { if focused { 107 } else { 100 } }

fn c_string(ptr: *const c_char) -> Option<String> {
    if ptr.is_null() { return None; }
    // The caller must pass a valid NUL-terminated UTF-8 string for the duration of this call.
    unsafe { CStr::from_ptr(ptr).to_str().ok().map(str::to_owned) }
}

#[no_mangle]
pub extern "C" fn gentv_core_version() -> u32 { 27_000_001 }

#[no_mangle]
pub unsafe extern "C" fn gentv_search_score(query: *const c_char, label: *const c_char) -> i32 {
    let Some(query) = c_string(query) else { return 0; };
    let Some(label) = c_string(label) else { return 0; };
    search_score(&query, &label)
}

#[no_mangle]
pub extern "C" fn gentv_profile_accent(profile: i32) -> u32 { profile_accent(profile) }

#[no_mangle]
pub extern "C" fn gentv_tile_scale_percent(focused: u8) -> i32 { tile_scale_percent(focused != 0) }

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn search_prioritizes_exact_and_prefix_matches() {
        assert!(search_score("jarvis", "Jarvis") > search_score("jar", "Gen Jarvis"));
        assert!(search_score("gen", "Gen Jarvis") > search_score("gen", "My Gen App"));
    }

    #[test]
    fn search_returns_zero_when_no_match() {
        assert_eq!(search_score("xyz", "Gen TV OS"), 0);
        assert_eq!(search_score("", "anything"), 0);
    }

    #[test]
    fn profile_theme_is_stable() {
        assert_eq!(profile_accent(0), 0xFFE5B85C);
        assert_ne!(profile_accent(1), profile_accent(2));
    }

    #[test]
    fn focused_tiles_have_a_small_scale_increase() {
        assert_eq!(tile_scale_percent(true), 107);
        assert_eq!(tile_scale_percent(false), 100);
    }
}

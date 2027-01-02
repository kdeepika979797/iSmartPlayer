#!/usr/bin/env python3
"""
Idempotent patch for pinned dkaraush/tinyasr (commit 82df8aaa266baacd80f54f80459028dd24e55b31)
adding per-instance `tinyasr_file_set_vad_thresholds(f, vad_on, vad_off)` so music-mode lyrics
can lower Silero VAD hysteresis thresholds without mutating shared `Models`.
"""
import sys
from pathlib import Path

root = Path(sys.argv[1])

def patch_file(rel: str, replacements: list[tuple[str, str]]) -> None:
    p = root / rel
    text = p.read_text(encoding="utf-8")
    for old, new in replacements:
        if new in text:
            continue
        if old not in text:
            raise RuntimeError(f"Expected anchor not found in {rel}:\n{old}")
        text = text.replace(old, new, 1)
    p.write_text(text, encoding="utf-8")
    print(f"Patched {rel}")

patch_file("src/file.rs", [
    (
        "    ctx_graph: Option<crate::context::ContextGraph>, // context biasing\n    eof: bool,",
        "    ctx_graph: Option<crate::context::ContextGraph>, // context biasing\n    vad_override: Option<(f32, f32)>,\n    eof: bool,",
    ),
    (
        "            ctx_graph: None, eof: false,",
        "            ctx_graph: None, vad_override: None, eof: false,",
    ),
    (
        "    /// Bias beam search toward explicit hotword phrases.",
        """    /// Override Silero VAD hysteresis thresholds for this transcription instance (pass < 0 to reset).
    pub fn set_vad_thresholds(&mut self, vad_on: f32, vad_off: f32) {
        if vad_on < 0.0 || vad_off < 0.0 || !vad_on.is_finite() || !vad_off.is_finite() {
            self.vad_override = None;
        } else {
            let on = vad_on.clamp(0.0, 1.0);
            let off = vad_off.clamp(0.0, on);
            self.vad_override = Some((on, off));
        }
    }

    /// Bias beam search toward explicit hotword phrases.""",
    ),
    (
        "let (vad_on, vad_off) = (self.m.asr.vad_on, self.m.asr.vad_off);",
        "let (vad_on, vad_off) = self.vad_override.unwrap_or((self.m.asr.vad_on, self.m.asr.vad_off));",
    ),
])

patch_file("src/ffi.rs", [
    (
        "#[unsafe(no_mangle)]\npub unsafe extern \"C\" fn tinyasr_file_free(f: *mut CFile) {",
        """#[unsafe(no_mangle)]
pub unsafe extern "C" fn tinyasr_file_set_vad_thresholds(f: *mut CFile, vad_on: f32, vad_off: f32) {
    // SAFETY: f is null or came from tinyasr_file_new.
    if let Some(f) = unsafe { f.as_mut() } {
        f.f.set_vad_thresholds(vad_on, vad_off);
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn tinyasr_file_free(f: *mut CFile) {""",
    ),
])

patch_file("include/tinyasr.h", [
    (
        "void tinyasr_file_free(tinyasr_file *f);",
        "void tinyasr_file_set_vad_thresholds(tinyasr_file *f, float vad_on, float vad_off);\nvoid tinyasr_file_free(tinyasr_file *f);",
    ),
])

print("TinyASR VAD patch applied cleanly.")

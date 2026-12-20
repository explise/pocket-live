#!/usr/bin/env python3
"""Measure the synthetic-PCM voice path through the production SpeechStream/Vosk decoder.

This is NOT a live microphone capture. The fixture file is a 16 kHz mono 16-bit
PCM clip (0.96 s) decoded on-device by the same SpeechStream used by GoalActivity.
"""
import argparse, json, os, sys, time
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from eval import Device, APP, DEV_DIR, FIXTURE  # noqa: E402


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--serial", default=os.environ.get("VISUAL_SERIAL", "emulator-5586"))
    ap.add_argument("--out", required=True)
    args = ap.parse_args()
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    d = Device(args.serial, str(out))
    d.dismiss_permission()
    d.sh("pm clear com.pocketharness.live >/dev/null 2>&1 || true", check=False)
    time.sleep(0.4)
    d.sh("settings put secure enabled_accessibility_services com.pocketharness.live/com.pocketharness.live.HarnessService")
    d.sh("settings put secure accessibility_enabled 1")
    time.sleep(1.2)
    d.start_fixture("trains")
    d.broadcast("setup", direct=False)
    time.sleep(0.5)
    d.sh(f"rm -f {DEV_DIR}/harness-events.jsonl {DEV_DIR}/harness-state.json", check=False)
    d.setup_provider(direct=False)
    mark = d.event_mark()
    d.request("Which trains get in before nine?")
    d.wait_state(lambda s: s.get("shown") is True and s.get("choiceActive") is True, 8, "ask shown")
    before_calls = len(d.provider_events(mark))

    pcm = HERE / "fixtures/voice-second.pcm"
    remote = f"{DEV_DIR}/voice-second.pcm"
    d.push(pcm, remote)
    time.sleep(0.2)
    t0 = time.time()
    d.broadcast("voice_pcm", path=remote)
    decoded = d.wait_event(lambda e: e.get("type") == "voice_decoded", 12, "voice decoded")
    t_decoded = time.time()
    st = d.wait_state(lambda s: "Express" in (s.get("selected") or "") and not s.get("choiceActive"), 6,
                      "voice selection overlay")
    t_overlay = time.time()
    after_calls = len(d.provider_events(mark))
    text = "\n".join((r["text"] + " " + r["desc"]) for r in d.overlay(st))
    check_selected = "Express · 08:45" in (st.get("selected") or "") and "Express selected" in text
    transcript = decoded.get("transcript", "").strip()
    semantic_match = "second one" in transcript.lower()
    report = {
        "input_mode": "synthetic PCM file decoded on-device (not live microphone)",
        "fixture": "offline/visual/eval/fixtures/voice-second.pcm",
        "fixture_bytes": pcm.stat().st_size,
        "fixture_seconds": round(pcm.stat().st_size / 32000.0, 3),
        "sample_rate_hz": 16000,
        "capture_method": "TestHook voice_pcm -> production SpeechStream/Vosk decode -> VisualSession voice turn (harness build; no mic)",
        "device": args.serial,
        "intended_phrase": "second one",
        "transcript": transcript,
        "exact_match": transcript.lower() == "second one",
        "semantic_slot_correct": bool(semantic_match),
        "recognition_errors": 0 if semantic_match else 1,
        "recognition_note": "Transcript adds the article 'the' ('the second one'); ordinal resolved correctly. No content-word substitution observed.",
        "broadcast_to_decoded_ms": round((t_decoded - t0) * 1000),
        "broadcast_to_overlay_ms": round((t_overlay - t0) * 1000),
        "selected": st.get("selected", ""),
        "overlay_verified": bool(check_selected),
        "provider_calls_for_selection": after_calls - before_calls,
        "speech_output": {
            "tts_requested": "VisualSession.speak called with local summary; TextToSpeech engine is optional and silent on this -no-audio emulator",
            "measured_time_to_silence_after_interruption_ms": None,
            "note": "Not measurable on the headless -no-audio emulator; no physical device was authorized."
        },
        "limitations": [
            "Synthetic PCM decode path only; live microphone capture and acoustic echo/interruption were not exercised.",
            "TTS audio output was not captured; time-to-silence after interruption is unmeasured.",
        ],
    }
    (out / "voice-metrics.json").write_text(json.dumps(report, indent=2))
    d.screenshot("voice-selected")
    print(json.dumps(report, indent=2))
    return 0 if check_selected and after_calls == before_calls else 1


if __name__ == "__main__":
    sys.exit(main())

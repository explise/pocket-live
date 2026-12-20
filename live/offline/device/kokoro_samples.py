"""Make local emulator speech fixtures with Kokoro v1 and kokoro-onnx.

Run with Python, numpy, scipy and kokoro-onnx installed. Pass the model
directory and an output directory outside the production Android assets.
"""
import argparse
import json
import math
from pathlib import Path

import numpy as np
from kokoro_onnx import Kokoro
from scipy.io.wavfile import write
from scipy.signal import resample_poly

COMMANDS = {
    "draft": "Draft an email from note two.",
    "keep": "Keep listening.",
    "privacy": "Stop sending my screen.",
    "select": "The second one.",
    "open": "Open draft.",
}

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("models", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--voices", nargs="+", default=["af_heart", "am_michael", "af_bella"])
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    engine = Kokoro(str(args.models / "kokoro-v1.0.onnx"), str(args.models / "voices-v1.0.bin"))
    rows = []
    for voice in args.voices:
        if voice not in engine.get_voices():
            parser.error(f"Unknown voice {voice}")
        for name, text in COMMANDS.items():
            samples, rate = engine.create(text, voice=voice, speed=1.0, lang="en-us")
            divisor = math.gcd(16000, rate)
            mono = resample_poly(samples, 16000 // divisor, rate // divisor)
            if mono.ndim != 1 or not np.isfinite(mono).all() or np.max(np.abs(mono)) < 0.01:
                raise ValueError(f"Invalid audio for {voice} {name}")
            pcm = np.pad(np.rint(mono * 32767).clip(-32768, 32767).astype("<i2"), (1600, 12000))
            stem = f"{voice}-{name}"
            pcm.tofile(args.output / (stem + ".pcm"))
            write(args.output / (stem + ".wav"), 16000, pcm)
            rows.append(dict(voice=voice, text=text, path=stem + ".pcm"))
    (args.output / "commands.json").write_text(json.dumps(rows, indent=2) + "\n")

if __name__ == "__main__":
    main()

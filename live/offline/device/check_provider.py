"""Opt-in live check. Sends one synthetic command and the public planner prompt only."""
import argparse
import http.client
import json
import os
from pathlib import Path
import subprocess
import time
import uuid

ROOT = Path(__file__).resolve().parents[2]
PROVIDERS = {
    "go": ("OPENCODE_API_KEY", "opencode.ai", "/inference/go/v1/chat/completions", "deepseek-v4.1-flash-fast"),
    "direct": ("DEEPSEEK_API_KEY", "api.deepseek.com", "/chat/completions", "deepseek-flash"),
}


def check(provider):
    variable, host, path, model = PROVIDERS[provider]
    key = os.environ.get(variable, "").strip()
    if not key:
        raise SystemExit("Missing " + variable)
    tests = ROOT / "build/tests"
    if not (tests / "com/pocketharness/live/ProviderStreamTest.class").is_file():
        raise SystemExit("Run bash offline/check.sh first")
    headers = {"Authorization": "Bearer " + key, "Content-Type": "application/json",
               "User-Agent": "PocketLive/0.80 (Android)"}
    if provider == "go":
        headers["x-opencode-session"] = str(uuid.uuid4())
    prompt = (ROOT / "apk-project/assets/planner.txt").read_text()
    data = dict(model=model, stream=True, max_tokens=450, thinking={"type": "disabled"},
                messages=[dict(role="system", content=prompt),
                          dict(role="user", content=json.dumps({"request": "Open Settings and find Display"}))])
    start = time.monotonic()
    conn = http.client.HTTPSConnection(host, timeout=15)
    try:
        conn.request("POST", path, json.dumps(data), headers)
        response = conn.getresponse()
        print(provider, "HTTP", response.status)
        if response.status != 200:
            raise SystemExit(1)
        wire = bytearray()
        first = None
        while len(wire) < 524288 and time.monotonic() - start < 30:
            line = response.readline(65537)
            if not line or len(line) > 65536:
                break
            wire.extend(line)
            if line.strip() == b"data: [DONE]":
                break
            if first is None and line.startswith(b"data:"):
                for choice in json.loads(line[5:])["choices"]:
                    if choice["delta"].get("content"):
                        first = round(1000 * (time.monotonic() - start))
        elapsed = round(1000 * (time.monotonic() - start))
    finally:
        conn.close()
    env = {k: os.environ[k] for k in ("JAVA_HOME", "PATH", "LANG") if k in os.environ}
    subprocess.run(["java", "-cp", str(tests), "com.pocketharness.live.ProviderStreamTest",
                    "--check-plan"], input=wire, env=env, timeout=10, check=True)
    print("First content (ms)", first, "Complete (ms)", elapsed)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--live", required=True, choices=PROVIDERS)
    try:
        check(parser.parse_args().live)
    except Exception as exc:
        raise SystemExit("Provider check failed (" + type(exc).__name__ + ")") from None

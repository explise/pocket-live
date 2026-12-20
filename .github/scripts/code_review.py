#!/usr/bin/env python3
"""Review a pull request diff with OpenCode Go and post/update a PR comment."""
import json
import os
import sys
import urllib.error
import urllib.request

REPO = os.environ["GITHUB_REPOSITORY"]
PR = os.environ["PR_NUMBER"]
GITHUB_TOKEN = os.environ["GITHUB_TOKEN"]
OPENCODE_API_KEY = os.environ["OPENCODE_API_KEY"]
MODEL = os.environ.get("REVIEW_MODEL", "deepseek-v4.1-flash")
MARKER = "<!-- pocket-live-code-review -->"
MAX_DIFF_CHARS = 120_000
TIMEOUT = 300

GITHUB_API = "https://api.github.com"
INFERENCE_API = "https://opencode.ai/inference/go/openai/v1/chat/completions"


def http(method, url, headers, data=None):
    raw = json.dumps(data).encode() if data is not None else None
    req = urllib.request.Request(url, data=raw, method=method, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=TIMEOUT) as resp:
            return resp.status, resp.read().decode()
    except urllib.error.HTTPError as exc:
        return exc.code, exc.read().decode()


def github(method, path, accept="application/vnd.github+json", data=None):
    status, body = http(
        method,
        GITHUB_API + path,
        {
            "Authorization": f"Bearer {GITHUB_TOKEN}",
            "Accept": accept,
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "pocket-live-code-review/1.0",
            "Content-Type": "application/json",
        },
        data,
    )
    if status >= 300:
        raise SystemExit(f"GitHub API {method} {path} failed: HTTP {status}: {body[:500]}")
    return body


def main():
    pr = json.loads(github("GET", f"/repos/{REPO}/pulls/{PR}"))
    diff = github(
        "GET",
        f"/repos/{REPO}/pulls/{PR}",
        accept="application/vnd.github.v3.diff",
    )
    if len(diff) > MAX_DIFF_CHARS:
        diff = diff[:MAX_DIFF_CHARS] + f"\n\n... [diff truncated, {len(diff)} characters total]"

    title = pr.get("title") or ""
    description = (pr.get("body") or "").strip()
    head_sha = pr.get("head", {}).get("sha", "unknown")

    payload = {
        "model": MODEL,
        "messages": [
            {
                "role": "system",
                "content": (
                    "You are a concise senior code reviewer. Review the pull request diff for "
                    "bugs, correctness issues, security problems, and concrete improvements. "
                    "Focus only on the diff. Cite file names and line numbers when possible. "
                    "If there are no significant issues, say so. Reply in Markdown and keep it "
                    "under roughly 400 words."
                ),
            },
            {
                "role": "user",
                "content": (
                    f"Pull request: {title}\n\n"
                    f"Description:\n{description or '(none)'}\n\n"
                    f"Diff:\n{diff}"
                ),
            },
        ],
    }
    status, body = http(
        "POST",
        INFERENCE_API,
        {
            "Authorization": f"Bearer {OPENCODE_API_KEY}",
            "Content-Type": "application/json",
            "User-Agent": "pocket-live-code-review/1.0",
            "x-opencode-session": f"{REPO}#pr-{PR}",
        },
        payload,
    )
    if status >= 300:
        raise SystemExit(f"OpenCode Go request failed: HTTP {status}: {body[:500]}")

    result = json.loads(body)
    try:
        review = result["choices"][0]["message"]["content"].strip()
    except (KeyError, IndexError, TypeError):
        raise SystemExit(f"Unexpected OpenCode Go response: {body[:500]}")

    comment_body = (
        f"{MARKER}\n"
        "## AI code review\n\n"
        f"{review}\n\n"
        f"<sub>Model: `{MODEL}` via OpenCode Go.</sub>"
    )

    comments = json.loads(github("GET", f"/repos/{REPO}/issues/{PR}/comments?per_page=100"))
    existing = next(
        (
            c
            for c in comments
            if (c.get("user") or {}).get("login") == "github-actions[bot]"
            and MARKER in (c.get("body") or "")
        ),
        None,
    )
    if existing:
        github(
            "PATCH",
            f"/repos/{REPO}/issues/comments/{existing['id']}",
            data={"body": comment_body},
        )
        print(f"Updated existing review comment {existing['id']} for PR #{PR} ({head_sha[:7]})")
    else:
        created = json.loads(
            github("POST", f"/repos/{REPO}/issues/{PR}/comments", data={"body": comment_body})
        )
        print(f"Created review comment {created.get('id')} for PR #{PR} ({head_sha[:7]})")


if __name__ == "__main__":
    try:
        main()
    except SystemExit:
        raise
    except Exception as exc:  # noqa: BLE001
        print(f"code review failed: {exc}", file=sys.stderr)
        sys.exit(1)

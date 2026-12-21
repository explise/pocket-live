"""Synthetic navigation benchmark. Scripted by default. Run after replay.sh on PocketLiveQA."""
import argparse
import json
import os
from pathlib import Path
import random
import re
import shlex
import time
import uuid

from live_model import BASE, LABELS, ROOT, TOOLS, adb, clean, hook, session

CASES = []
LABELS.add('Directory')
for line in Path(__file__).with_name('catalog.txt').read_text().splitlines():
    section, shelf, *records = line.split('|')
    LABELS.update([section, shelf, *records])
    CASES.extend((section, shelf, name) for name in records)
random.Random(41).shuffle(CASES)
assert len({r[2] for r in CASES}) == len(CASES) == 50


def decision(task, path):
    """Oracle for testing execution plumbing only. The live planner never gets the path."""
    for index, label in enumerate(path):
        for item in task['items']:
            if item['label'] == label and item.get('can') == 'tap':
                return dict(tool='tap', id=item['id'],
                            plan=dict(stages=['browse', 'browse', 'select', 'verify'], progress=index))
            if label == path[-1] and item['label'] == label and item['role'] == 'text':
                return dict(tool='finish', id=item['id'])
    raise ValueError('Missing navigation target')


def catalog_input(raw, goal):
    task = clean(raw, goal)
    # Reconstruct navigation history exclusively from the synthetic catalog.
    for index, entry in enumerate(raw["history"]):
        if isinstance(entry, dict):
            continue
        match = re.fullmatch(r"tap (.+) +→ (screen changed|unchanged)", entry)
        if match and match[1] in LABELS:
            task["history"][index] = "tap " + match[1] + " → " + match[2]
    plan = raw.get("plan")
    if isinstance(plan, dict):
        stages, index = plan.get("stages"), plan.get("progress")
        if (isinstance(stages, list) and len(stages) <= 5 and type(index) is int
                and 0 <= index < len(stages)
                and all(s in ("browse","search","compare","select","verify","recover") for s in stages)):
            task["plan"] = dict(stages=stages, progress=index)
    route = raw.get("previousRoute")
    if isinstance(route, list) and 0 < len(route) <= 8 and all(s in ("tap","scroll","search","search_app") for s in route):
        task["previousRoute"] = route
    return task


def request(task, sid, stats, key):
    stats['requests'] += 1
    started = time.monotonic()
    response = session.post('https://opencode.ai/inference/go/v1/chat/completions',
        headers={'Authorization': 'Bearer '+key, 'x-opencode-session': sid},
        json={'model':'deepseek-v4.1-flash-fast', 'thinking':{'type':'disabled'}, 'max_tokens':128,
              'messages':[{'role':'system','content':(ROOT/'apk-project/assets/action.txt').read_text()},
                          {'role':'user','content':json.dumps(task,ensure_ascii=False)}]},
        timeout=14, allow_redirects=False)
    stats['provider_ms'].append(round((time.monotonic() - started) * 1000))
    if response.status_code != 200:
        raise SystemExit('Stopped on provider HTTP '+str(response.status_code))
    body = response.json()
    usage = body.get('usage', {}).get('total_tokens')
    if usage is None:
        stats['tokens'] = None
    elif stats['tokens'] is not None:
        stats['tokens'] += int(usage)
    return body['choices'][0]['message']['content']


def trial(index, path, live, stats, key):
    name = path[-1]
    goal = 'Open Fixture Video and find '+name
    adb('shell','am force-stop com.pocketfixture.video')
    adb('shell','am start -W -n com.pocketfixture.video/.VideoActivity --es catalog Directory --ei seed '+str(index))
    adb('shell',': > '+BASE+'harness-events.jsonl; logcat -c')
    sid = str(uuid.uuid4())
    hook('request','--es text '+shlex.quote(goal))
    seen = set()
    deadline = time.monotonic()+75
    while time.monotonic() < deadline:
        time.sleep(.18)
        for line in adb('shell','tail -10 '+BASE+'harness-events.jsonl').splitlines():
            event = json.loads(line)
            nonce = event.get('nonce')
            if not nonce or nonce in seen or event.get('request') != goal:
                continue
            if len(seen) >= 10:
                stats["failure"] = "decision limit"
                return False
            if not re.fullmatch('[a-f0-9-]{36}',nonce):
                raise ValueError('invalid request')
            seen.add(nonce)
            task = catalog_input(event['input'],goal)
            stats['steps'] += 1
            if live:
                reply = request(task,sid,stats,key)
                try:
                    choice = json.loads(reply)
                    tool = choice.get("tool")
                    target = next((row['label'] for row in task["items"] if row["id"] == choice.get("id")), "")
                    stats["actions"].append((tool + " " + target).strip() if tool in TOOLS else "unknown")
                except (AttributeError, ValueError, TypeError):
                    stats["actions"].append("malformed")
            else:
                reply = json.dumps(decision(task,path))
            dest = BASE+'decision-'+nonce
            adb('shell','cat > '+dest+'.tmp && mv '+dest+'.tmp '+dest,data=reply.encode())
        if not seen:
            continue
        hook('state','--es nonce catalog')
        time.sleep(.16)
        state = json.loads(adb('shell','cat '+BASE+'harness-state.json'))
        panel = state.get('panel','')
        if 'On screen · '+name in panel:
            log = adb('shell','logcat -d -s FixtureVideo:I')
            return (state.get('active','').startswith('com.pocketfixture.video / ')
                    and bool(log) and log.splitlines()[-1].endswith('Destination '+name))
        if 'Cancel task' not in panel:
            return False
    return False


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--live',action='store_true')
    ap.add_argument('--limit',type=int,choices=range(1,51),default=50)
    ap.add_argument('--start', type=int, choices=range(1,51), default=1,
                    help='First task number, preserving the original seed and earlier report')
    args = ap.parse_args()
    key = os.environ.pop('OPENCODE_API_KEY', '')
    if adb('emu','avd','name').splitlines()[0]!='PocketLiveQA':
        raise SystemExit('Disposable emulator required')
    if 'new HarnessTransport()' not in (ROOT/'build/visual-harness-src/src/com/pocketharness/AppAgent.java').read_text():
        raise SystemExit('Need the scripted test harness')
    if args.live and not key:
        raise SystemExit('Missing OpenCode Go key')
    mode = 'live' if args.live else 'oracle'
    suffix = '' if args.start == 1 else '-from-' + str(args.start)
    report = ROOT/'build'/('catalog-'+mode+suffix+'.jsonl')
    adb('shell','touch '+BASE+'fixture-model')
    try:
        with report.open('w') as out:
            for i,path in enumerate(CASES[args.start-1:args.start-1+args.limit], start=args.start-1):
                stats = dict(mode=mode, target=path[-1], requests=0, tokens=0, steps=0, provider_ms=[], actions=[])
                start = time.monotonic()
                stats['verified'] = trial(i,path,args.live,stats,key)
                stats['seconds'] = round(time.monotonic()-start,3)
                logs = adb('shell','logcat -d -v raw -s FixtureVideo:I FixtureReject:I').splitlines()
                stats['destination_seen'] = 'Destination '+path[-1] in logs
                stats['rejections'] = {k:logs.count(k) for k in
                    ('invalid_action','stale','source_changed','parse','repeat') if k in logs}
                print(json.dumps(stats),file=out,flush=True)
                print(i+1,stats['verified'],path[-1],stats['seconds'],flush=True)
                if not stats['verified']:
                    hook('request',"--es text 'stop'")
                    time.sleep(.5)
    finally:
        adb('shell','rm -f '+BASE+'fixture-model')


if __name__=='__main__':
    main()

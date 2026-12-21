"""Optional live provider test after replay.sh. Only synthetic fixture items can leave the emulator."""
import json
import os
from pathlib import Path
import re
import shlex
import subprocess
import time
import uuid
import requests

ROOT = Path(__file__).resolve().parents[3]
ADB = [str(Path(os.environ['ANDROID_HOME']) / 'platform-tools/adb'), '-s', 'emulator-5586']
BASE = '/sdcard/Android/data/com.pocketharness.live/files/'
GOALS = [('Open Fixture Video and find Aurora', 'Aurora forecast'),
         ('Open Fixture Video and go to History', 'Opened History'),
         ('Open YouTube and play something', 'YouTube is playing')]
LABELS = {'Fixture Video', 'Browse', 'Ocean trailer sponsored 3 minutes', 'Subscribe',
          'Wrong path', 'Sky atlas', 'Library', 'History', 'Catalog', 'Search', 'Aurora forecast',
          'No sky data', 'Results for popular videos', 'Ocean waves 8 minutes 200 views', 'Play', 'Pause'}
TOOLS = {'ask','wait','stop','back','tap','search','search_app','scroll','finish'}
session = requests.Session()
session.trust_env = False


def adb(*args, data=None):
    return subprocess.check_output(ADB + list(args), input=data, timeout=12).decode().strip()


def hook(action, extra=''):
    adb('shell', 'am broadcast -n com.pocketharness.live/.TestHook -a com.pocketharness.live.TEST '
        '--es action ' + action + ' ' + extra)


def clean(task, goal):
    if task['request'] != goal or task['app'] not in ('YouTube', 'Fixture Video'):
        raise ValueError('Unexpected goal')
    # Reconstruct only approved fixture data. Do not forward arbitrary event metadata.
    result = dict(request=goal, app=task['app'], items=[], tools=[], history=[])
    for index, row in enumerate(task['items']):
        if row['label'] not in LABELS or row['id'] != 'n'+str(index+1):
            raise ValueError('Unexpected fixture screen')
        if row['role'] not in ('button','text','search','row') or row.get('can') not in (None,'search','tap'):
            raise ValueError('Unexpected fixture control')
        item = dict(id=row['id'], label=row['label'], role=row['role'], group='')
        if row.get('can'):
            item['can'] = row['can']
        result['items'].append(item)
    for tool in task['tools']:
        if tool not in TOOLS:
            raise ValueError('Unexpected tool')
        result['tools'].append(tool)
    # Rebuild retry guidance from the sanitized current controls only.
    if isinstance(task.get('recovery'), dict):
        hint = dict(reason="No verified progress. Replan from the current controls. Do not tap headings.")
        for tool in ('tap','search'):
            ids = [row['id'] for row in result['items'] if row.get('can') == tool][:12]
            if ids:
                hint[tool] = ids
        if 'back' in result['tools']:
            hint['back'] = 'If this branch is unrelated, go back.'
        result['recovery'] = hint
    for entry in task['history']:
        if isinstance(entry, dict):
            # Reconstruct only synthetic action outcomes. Never forward answers or arbitrary fields.
            if (entry.get('kind') not in ('OUTCOME','FAILED') or entry.get('source')!='OBSERVATION'
                    or not re.fullmatch(r'attempt[0-9]{1,3}', entry.get('key',''))
                    or type(entry.get('expires')) is not int or not 0 <= entry['expires'] < 2**63
                    or entry.get('value') not in {t+' '+v for t in TOOLS for v in ('changed','unchanged','failed')}):
                raise ValueError('Unexpected fixture history')
            result['history'].append({k:entry[k] for k in ('kind','key','value','source','expires')})
            continue
        if re.fullmatch(r'(tap (Wrong path|Library|History|Sky atlas|Ocean waves 8 minutes 200 views)|back|search Search Aurora|search_app +popular videos|wait) +→ (screen changed|unchanged)', entry):
            result['history'].append(entry)
        else:
            result['history'].append('Previous attempt failed or screen moved. Replan.')
    return result


def run(goal, expected):
    adb('shell','am force-stop com.pocketfixture.video')
    adb('shell','input keyevent HOME')
    time.sleep(1)
    hook('request','--es text '+shlex.quote(goal))
    end = time.monotonic()+70
    sid = str(uuid.uuid4())
    seen = set()
    while time.monotonic()<end:
        time.sleep(.32)
        lines = adb('shell','tail -12 '+BASE+'harness-events.jsonl')
        for line in lines.splitlines():
            event = json.loads(line)
            nonce = event.get('nonce')
            if not nonce or nonce in seen or event.get('request')!=goal:
                continue
            if not re.fullmatch('[a-f0-9-]{36}',nonce) or len(seen)>=10:
                raise ValueError('Unexpected fixture request')
            seen.add(nonce)
            task = clean(event['input'],goal)
            start = time.monotonic()
            response = session.post('https://opencode.ai/inference/go/v1/chat/completions',
                headers={'Authorization':'Bearer '+os.environ['OPENCODE_API_KEY'],'x-opencode-session':sid},
                json={'model':'deepseek-v4.1-flash-fast','thinking':{'type':'disabled'},'max_tokens':128,
                      'messages':[{'role':'system','content':(ROOT/'apk-project/assets/action.txt').read_text()},
                                  {'role':'user','content':json.dumps(task,ensure_ascii=False)}]},
                timeout=14,allow_redirects=False)
            response.raise_for_status()
            reply = response.json()['choices'][0]['message']['content']
            print(goal, round(time.monotonic()-start,2), json.loads(reply).get('tool'),flush=True)
            # The model output is stdin data only. Android validates every proposed step.
            path = BASE+'decision-'+nonce
            adb('shell','cat > '+path+'.tmp && mv '+path+'.tmp '+path,data=reply.encode())
        hook('state','--es nonce check')
        time.sleep(.25)
        state = json.loads(adb('shell','cat '+BASE+'harness-state.json'))
        if seen and expected in state.get('panel','') and state.get('active','').startswith('com.pocketfixture.video / '):
            print('Verified',expected,flush=True)
            return
        if seen and 'Cancel task' not in state.get('panel',''):
            break
    raise RuntimeError('Not verified: '+goal)


if __name__ == '__main__':
    if adb('emu','avd','name').splitlines()[0]!='PocketLiveQA':
        raise SystemExit('Disposable emulator required')
    if 'com.pocketfixture.video' not in (ROOT/'build/visual-harness-src/src/com/pocketharness/AppGoal.java').read_text():
        raise SystemExit('Build with --video-fixture')
    if not os.environ.get('OPENCODE_API_KEY'):
        raise SystemExit('OpenCode Go key required on host')
    adb('shell','touch '+BASE+'fixture-model')
    try:
        failures=[]
        for goal,expected in GOALS:
            adb('shell',': > '+BASE+'harness-events.jsonl')
            try:
                run(goal,expected)
            except RuntimeError as failure:
                failures.append(str(failure))
        if failures:
            raise RuntimeError(str(failures))
    finally:
        adb('shell','rm -f '+BASE+'fixture-model')

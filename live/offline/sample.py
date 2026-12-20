"""Generate a short test clip locally with eSpeak NG. No microphone access."""
import ctypes as c, numpy as np
from scipy.signal import resample_poly
from pathlib import Path
lib=c.CDLL('libespeak-ng.so.1')
sr=lib.espeak_Initialize(2,0,None,0)
assert sr>0
CB=c.CFUNCTYPE(c.c_int,c.POINTER(c.c_short),c.c_int,c.c_void_p)
frames=[]
@CB
def save(samples,n,events):
 if samples and n:frames.append(np.ctypeslib.as_array(samples,(n,)).copy())
 return 0
lib.espeak_SetSynthCallback(save)
lib.espeak_SetVoiceByName(b'en-us')
lib.espeak_SetParameter(1,145,0)
import wave

def render(phrase):
    frames.clear()
    lib.espeak_Synth(phrase,len(phrase)+1,0,1,0,1,None,None)
    data=resample_poly(np.concatenate(frames).astype(float),16000,sr)
    return np.pad(data,(1600,12000)).clip(-32768,32767).astype('<i2').tobytes()

root=Path(__file__).resolve().parents[1]
assets=root/'apk-project/assets'
assets.mkdir(exist_ok=True)
(assets/'check.pcm').write_bytes(render(b'open clock'))
fixtures=root/'offline/visual/eval/fixtures'
fixtures.mkdir(parents=True,exist_ok=True)
(fixtures/'voice-second.pcm').write_bytes(render(b'the second one'))
for name,phrase in [('which_one',b'Which one?'),('share_prompt',b'Share with DeepSeek?'),('draft_prompt',b'Open the draft?')]:
    with wave.open(str(root/'apk-project/res/raw'/(name+'.wav')),'wb') as audio:
        audio.setparams((1,2,16000,0,'NONE','NONE'))
        audio.writeframes(render(phrase))

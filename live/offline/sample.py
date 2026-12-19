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
phrase=b'open clock'
lib.espeak_Synth(phrase,len(phrase)+1,0,1,0,1,None,None)
data=resample_poly(np.concatenate(frames).astype(float),16000,sr)
np.pad(data,(1600,12000)).clip(-32768,32767).astype('<i2').tofile(Path(__file__).resolve().parents[1]/'apk-project/assets/check.pcm')

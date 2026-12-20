import numpy as np
from scipy.signal import butter,sosfilt
from scipy.io.wavfile import write
R=48000
rng=np.random.default_rng(31)
mix=np.zeros((R*30,2))
def add(t,x,p=0):
 i=int(t*R); n=min(len(x),len(mix)-i)
 if n>0: mix[i:i+n]+=x[:n,None]*np.sqrt([1-p,1+p])
def T(d):return np.arange(int(R*d))/R
def hz(m):return 440*2**((m-69)/12)
def bell(t,m,v=.1,d=1.8,p=0):
 a=T(d);w=2*np.pi*hz(m)*a
 x=(np.sin(w+1.35*np.sin(w*2)*np.exp(-a*18))+.26*np.sin(2.003*w)+.08*np.sin(w*4.01))*np.exp(-a*5/d)*(1-np.exp(-a*250))*v
 add(t,x,p);add(t+.375,x*.18,-p);add(t+.75,x*.09,p)
def noise(t,d,f,v,reverse=False):
 a=T(d);x=sosfilt(butter(2,f,fs=R,output='sos'),rng.normal(size=len(a)))*v*np.exp(-a*7/d)
 add(t,x[::-1] if reverse else x)
for i,notes in enumerate([[50,57,61,64,69],[47,54,57,62,66],[43,50,54,59,62],[45,52,59,61,64],[50,57,61,64,69],[47,54,57,62,66],[43,50,54,59,62],[45,52,59,61,64],[47,54,57,62,66],[43,50,54,59,62],[50,57,61,64,69],[45,52,59,61,64],[43,50,54,59,62],[45,52,59,61,64],[50,57,61,64,69]]):
 t=i*2
 a=T(3.6)
 for j,n in enumerate(notes):
  w=hz(n)*2*np.pi*a
  add(t,.033*(np.sin(w)+.6*np.sin(w*1.003))*np.sin(np.pi*a/3.6)**1.1,(-1)**j*.56)
 for k in ([0,3,5,7] if i in [0,1,5,10,13] else range(8)):
  if i==14:break
  n=notes[[1,3,2,4,3,2,4,3][k]]+12
  bell(t+k*.25,n,.036 if k%2 else .059,.95,(-1)**k*.56)
 for k in ([0] if i<2 or i in [5,10,13,14] else [0,.75,1.5]):
  a=T(.82);w=2*np.pi*a*hz(notes[0]-12)
  add(t+k,.18*(np.sin(w)+.16*np.sin(2*w))*np.exp(-a*4)*(1-np.exp(-a*60)))
for k in range(8,54):
 if k in [20,21,22,40,41,42,43,52,53]:continue
 t=k*.5;a=T(.32)
 if k%2==0 or 32<=k<40:add(t,.29*np.sin(2*np.pi*(48*a+2.3*(1-np.exp(-a*48))))*np.exp(-15*a))
 if k%2:noise(t,.19,7500,.09);bell(t,74,.032,.12)
 noise(t+.25,.11,14500,.035)
for t in [2,5,8,11,14,16,20,22,25,27.5]:
 noise(t-.55,.55,2200,.092,True);noise(t,.65,1300,.08)
for t,n in [(0,81),(.18,86),(2,81),(2.16,85),(5,78),(5.25,81),(8,78),(11,81),(11.125,86),(14,85),(16,78),(19,81),(20,86),(22,78),(24,81),(24.15,86),(27.5,81),(27.68,86),(28,90)]:
 bell(t,n,.094,2.1)
mix*=np.clip((30-np.arange(len(mix))/R)/1.2,0,1)[:,None]
write('score.wav',R,(np.tanh(mix*1.7)*31000).astype(np.int16))

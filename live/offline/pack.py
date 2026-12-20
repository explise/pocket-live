from pathlib import Path
from zipfile import ZipFile,ZIP_DEFLATED
import hashlib,sys
deps=Path(__file__).resolve().parent/'deps'
checks={'speech.zip':'30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498','jna-5.18.1.aar':'7f053e3ec99e14dd71259c82c1c8a02738d64a13c31226b2acc170f3060951e0','vosk-android-0.3.75.aar':'ab2f8b91ac8051561aa325546b35fed9a68b36b8121bac5c6fb927525c4adfad'}
urls={
    'speech.zip':'https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip',
    'jna-5.18.1.aar':'https://repo.maven.apache.org/maven2/net/java/dev/jna/jna/5.18.1/jna-5.18.1.aar',
    'vosk-android-0.3.75.aar':'https://repo.maven.apache.org/maven2/com/alphacephei/vosk-android/0.3.75/vosk-android-0.3.75.aar',
}
checks['onnxruntime-android-1.22.0.aar']='04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2'
urls['onnxruntime-android-1.22.0.aar']='https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.22.0/onnxruntime-android-1.22.0.aar'
deps.mkdir(exist_ok=True)
for name,digest in checks.items():
 if not (deps/name).exists():
  import subprocess
  tmp=deps/(name+'.part')
  subprocess.run(['curl','--fail','--location','--retry','2','--proto','=https','-o',str(tmp),urls[name]],check=True)
  if hashlib.sha256(tmp.read_bytes()).hexdigest()!=digest: raise ValueError('Checksum mismatch for '+name)
  tmp.replace(deps/name)
 p=deps/name
 if hashlib.sha256(p.read_bytes()).hexdigest()!=digest: raise ValueError(name)
 if p.suffix=='.aar':
  with ZipFile(p) as z:p.with_suffix('.jar').write_bytes(z.read('classes.jar'))
if len(sys.argv)>1:
 with ZipFile(sys.argv[1],'a') as apk:
  apk.write(deps/'speech.zip','assets/speech.zip')
  for name in ['Apache-2.0.txt','JNA-LICENSE','NOTICE.txt']:
   apk.write(deps.parent/name,'assets/'+name)
  for aar in checks:
   if aar.endswith('.aar'):
    with ZipFile(deps/aar) as z:
     for path in z.namelist():
      if path.startswith(('jni/arm64-v8a/', 'jni/armeabi-v7a/', 'jni/x86/', 'jni/x86_64/')) and path.endswith('.so'):
       apk.writestr('lib/'+path[4:],z.read(path),compress_type=ZIP_DEFLATED)

# Optional local model. A standard build works without the additional checkpoints.
if len(sys.argv)>1 and __import__('os').environ.get("BOARD_SPEECH")=="1":
 root=deps.parents[2]/'expert'
 with ZipFile(sys.argv[1],'a') as apk:
  for name in ['mel.bin','mask.txt','bpe.bin']:
   apk.write(root/'whisperapp/assets'/name,'assets/'+name)
  for name,src in [('encoder','short_int8'),('decoder','decoder_model_merged_int8')]:
   apk.write(root/'whisper/onnx'/(src+'.onnx'),'assets/'+name+'.onnx')
  apk.write(deps.parent/'speech-notice.txt','assets/speech-notice.txt')

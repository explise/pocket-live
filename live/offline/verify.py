"""Verify packaged ABIs, ELF page alignment, model and asset integrity."""
from pathlib import Path
from zipfile import ZipFile
import struct, hashlib
root=Path(__file__).resolve().parent.parent
with ZipFile(root/'PocketHarness.apk') as apk:
    assert apk.testzip() is None
    names=apk.namelist()
    assert len(set(names))==len(names)
    for abi,cpu in [('armeabi-v7a',40),('arm64-v8a',183),('x86',3),('x86_64',62)]:
        for lib in ('libvosk.so','libjnidispatch.so','libonnxruntime.so','libonnxruntime4j_jni.so'):
            data=apk.read(f'lib/{abi}/{lib}')
            assert data[:4]==b'\x7fELF' and struct.unpack_from('<H',data,18)[0]==cpu
            if abi in ('arm64-v8a','x86_64'):
                offset=struct.unpack_from('<Q',data,32)[0]
                size,num=struct.unpack_from('<HH',data,54)
                segments=[struct.unpack_from('<IIQQQQQQ',data,offset+i*size) for i in range(num)]
                loads=[s for s in segments if s[0]==1]
                assert loads and all(s[7]>=16384 and s[2]%16384==s[3]%16384 for s in loads)
        print(abi,'four native libraries verified')
    for asset in ['planner.txt','writer.txt','draw.txt','explain.txt','suggest.txt','visual.txt']:
        assert apk.read('assets/'+asset)==(root/'apk-project/assets'/asset).read_bytes()
    if (root/'apk-project/assets/english.bin').exists(): assert apk.read('assets/english.bin')==(root/'apk-project/assets/english.bin').read_bytes()
    assert hashlib.sha256(apk.read('assets/speech.zip')).hexdigest()=='30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498'
    print('64-bit 16 KB alignment and offline assets passed')

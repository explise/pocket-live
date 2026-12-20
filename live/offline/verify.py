"""Verify packaged ABIs, ELF page alignment, model and asset integrity."""
from pathlib import Path
from zipfile import ZipFile
import argparse, hashlib, os, re, struct, subprocess, sys
if not __debug__:
    raise SystemExit("Optimized Python disables verification assertions")
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("apk",type=Path,nargs="?")
mode=parser.add_mutually_exclusive_group()
mode.add_argument("--unsigned-release",action="store_true")
mode.add_argument("--release",action="store_true")
parser.add_argument("--build-tools",type=Path)
args=parser.parse_args()
root=Path(__file__).resolve().parent.parent
path=args.apk or root/'PocketHarness.apk'
if args.release or args.unsigned_release:
    sdk=Path(os.getenv("ANDROID_SDK_ROOT") or os.getenv("ANDROID_HOME") or root.parent/'toolchain/sdk')
    tools=args.build_tools or Path(os.getenv("ANDROID_BUILD_TOOLS") or sdk/'build-tools/35.0.0')
    pin=os.getenv("POCKET_RELEASE_CERT_SHA256","").replace(":","").lower()
    if not re.fullmatch("[a-f0-9]{64}",pin):
        raise SystemExit("Set POCKET_RELEASE_CERT_SHA256 to the trusted signing certificate digest")
    def output(tool,*params):
        return subprocess.check_output([str(tools/tool),*params],text=True)
    output('zipalign','-c','-P','16','4',str(path))
    if args.release:
        signatures=output('apksigner','verify','--verbose','--print-certs',str(path))
        fingerprints=re.findall(r'^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]+)$',signatures,re.M)
        if fingerprints!=[pin] or re.search(r'certificate DN:.*debug',signatures,re.I):
            raise SystemExit("Unexpected signing certificate or debug identity")
        assert re.search(r'Verified using v[23] scheme .*: true',signatures)
    info=output('aapt','dump','badging',str(path))
    assert "package: name='com.pocketharness.live' versionCode='94' versionName='0.80.0-live'" in info
    assert "sdkVersion:'24'" in info and "targetSdkVersion:'36'" in info
    manifest=output('aapt','dump','xmltree',str(path),'AndroidManifest.xml')
    for flag in ('allowBackup','debuggable','usesCleartextTraffic'):
        assert re.search(r'android:'+flag+r'\(.*?\)=\(type 0x12\)0x0$',manifest,re.M),flag
    assert 'TestHook' not in manifest and 'E: instrumentation' not in manifest
with ZipFile(path) as apk:
    assert apk.testzip() is None
    names=apk.namelist()
    assert len(set(names))==len(names)
    if args.release or args.unsigned_release:
        allowed={'check.pcm','speech.zip','Apache-2.0.txt','JNA-LICENSE','NOTICE.txt',
                 'planner.txt','writer.txt','draw.txt','explain.txt','suggest.txt','visual.txt'}
        assets={n[7:] for n in names if n.startswith('assets/')}
        assert assets==allowed,assets.symmetric_difference(allowed)
        assert [n for n in names if n.endswith('.dex')]==['classes.dex']
        dex=apk.read('classes.dex')
        assert b'/TestHook;' not in dex and b'/HarnessTransport;' not in dex
        assert not any(n.lower().endswith(('.keystore','.p12','.pem','.key','.jks','.env')) for n in names)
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

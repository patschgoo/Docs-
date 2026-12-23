#!/usr/bin/env python3
"""check.py <apk> [--write]: does the small OpenCV in the APK have every OpenCV function the app calls?
A missing one would crash the app when it is used. --write updates used.map (then run build.sh and build the APK again)."""
import glob, os, pathlib, re, subprocess, sys, tempfile, zipfile

apk = zipfile.ZipFile(sys.argv[1])
used_map = pathlib.Path(__file__).with_name('used.map')
dexdump = sorted(glob.glob(os.environ['ANDROID_HOME'] + '/build-tools/*/dexdump'))[-1]
called = set()
with tempfile.TemporaryDirectory() as tmp:
    for name in apk.namelist():
        if not name.endswith('.dex'): continue
        dump = subprocess.run([dexdump, apk.extract(name, tmp)], capture_output=True, text=True, errors='replace', check=True).stdout
        cls = method = ''
        for line in dump.splitlines():
            if m := re.search(r"Class descriptor\s*: 'L([^;]+);'", line): cls = m[1]
            elif m := re.search(r"^\s+name\s*: '([^']+)'", line): method = m[1]
            elif 'access' in line and 'NATIVE' in line and cls.startswith('org/opencv/'):
                called.add('Java_' + '_'.join(x.replace('_', '_1').replace('/', '_') for x in (cls, method)))
if not called: sys.exit('Found no OpenCV functions at all: the check itself is broken.')
if '--write' in sys.argv:
    body = ''.join(f'  {f}; {f}__*;\n' for f in sorted(called))
    used_map.write_text('{\nglobal:\n  JNI_OnLoad; JNI_OnUnload;\n' + body + 'local:\n  *;\n};\n')
    print('used.map written:', len(called), 'functions'); sys.exit()
lib = apk.read('lib/arm64-v8a/libopencv_java4.so')
missing = [f for f in sorted(called) if f.encode() + b'\0' not in lib and f.encode() + b'__' not in lib]
if missing: sys.exit('The app calls OpenCV functions that the small library lacks:\n  ' + '\n  '.join(missing) + '\nRun check.py <apk> --write, then tools/opencv/build.sh, then build again.')
print('OK: all', len(called), 'OpenCV functions the app calls are in the library;', len(lib), 'bytes')

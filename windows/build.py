import base64, os, subprocess, sys, pathlib, hashlib, zipfile, tempfile, shutil
root=pathlib.Path(__file__).resolve().parents[1]
os.chdir(root)
def read(name): return (root/'ui'/name).read_text(encoding='utf-8')
logo='data:image/svg+xml;base64,'+base64.b64encode((root/'windows/skyglide.svg').read_bytes()).decode()
doc=read('glide.html').replace('LOGO',logo).replace('/*ENGINE*/',read('engine.js')).replace('/*GLIDE*/',(root/'core/metrics.js').read_text(encoding='utf-8')+';\n'+(root/'core/routing.js').read_text(encoding='utf-8')+';\n'+read('routines.js')+';\n'+read('spending.js')+';\n'+read('desktop.js')+';\n'+read('requests.js')+';\n'+read('assisted.js')+';\n'+read('live-guide.js')+';\n'+read('tasks.js')+';\n'+(root/'core/browser.js').read_text(encoding='utf-8')+';\n'+read('gemini-preview.js')+';\n'+read('gemini-live.js')+';\n'+read('realtime.js')+';\n'+read('vendor/qrcode.js')+';\n'+read('doctor.js')+';\n'+read('glide.js'))
controller=(root/'android/src/main/assets/play.js').read_text(encoding="utf-8")
studio=(root/'android/src/main/assets/studio.html').read_text(encoding='utf-8')
assert doc.count('@@TOKEN@@')==1
pathlib.Path('windows/document.h').write_text('const char* page=R"GC('+doc+')GC";\nconst char* playController=R"PLAY('+controller+')PLAY";\nconst char* studioPage=R"STUDIO('+studio+')STUDIO";', encoding='utf-8')
pathlib.Path('windows/settings_page.h').write_text('const char* settingsPage=R"WEB('+read('providers.html')+')WEB";',encoding='utf-8')
pathlib.Path('windows/live_page.h').write_text('const char* liveVoicePage=R"LIVE('+''+')LIVE";',encoding='utf-8')
out=root/'dist'/'Windows'
out.mkdir(exist_ok=True,parents=True)
(out/'panel.html').write_text(doc,encoding='utf-8')
if '--ui' in sys.argv: sys.exit()
# The phone and update helper has no external Go dependencies.
subprocess.run(['go','build','-trimpath','-buildvcs=false','-ldflags=-s -w','-o',str(out/'SkyAccount.exe'),'.'],
               cwd=root/'windows'/'account',env=dict(os.environ, GOOS='windows',GOARCH='amd64',CGO_ENABLED='0'),check=True)
shutil.copy(pathlib.Path(subprocess.check_output(['go','env','GOROOT'],text=True).strip())/'LICENSE',out/'Go-LICENSE.txt')

with tempfile.TemporaryDirectory() as td:
    if 'WHEEL' in os.environ: wheel=pathlib.Path(os.environ['WHEEL'])
    else:
        subprocess.run([sys.executable,'-m','pip','download','webviewpy==1.5.1','--only-binary=:all:','--no-deps','-d',td],check=True)
        wheel=next(pathlib.Path(td).glob('*.whl'))
    assert hashlib.sha256(wheel.read_bytes()).hexdigest()=='7b3d6e7e089771529faea6aaf12d31883eb95800304bdb4962e194a8671ce296'
    with zipfile.ZipFile(wheel) as f:
        (out/'webview.dll').write_bytes(f.read('webviewpy/platform/win32/x64/webview.dll'))
        (out/'WebviewPy-License.txt').write_bytes(f.read('webviewpy-1.5.1.dist-info/LICENSE'))
zig=[os.environ['ZIG']] if 'ZIG' in os.environ else [sys.executable,'-m','ziglang']
subprocess.run(zig+['rc','skyglide.rc','../dist/skyglide.res'],cwd=root/'windows',check=True)
subprocess.run(zig+'c++ -std=c++17 -target x86_64-windows-gnu -Os -s -Wl,--subsystem,windows -o dist/Windows/SkyGlide.exe windows/host.cpp dist/skyglide.res -lgdiplus -lole32 -loleaut32 -luuid -lwinhttp -lcrypt32 -luser32 -lgdi32 -lshell32 -ldwmapi -lwinmm -lws2_32 -ladvapi32 -lwtsapi32'.split(),check=True)
(out/'panel.html').unlink()
(out/'host.lib').unlink(missing_ok=True)
(out/'GlideCue.exe').unlink(missing_ok=True)
for name in ['README.md','PRIVACY.md','ROADMAP.md','LICENSE','NOTICE.txt']:
    if (root/name).exists(): shutil.copy(root/name,out)
# Never package a previous recording, a local key or any unrelated build output.
with zipfile.ZipFile(root/'dist'/'SkyGlide-Windows-x64.zip','w',zipfile.ZIP_DEFLATED) as archive:
    for name in ['SkyGlide.exe','SkyAccount.exe','Go-LICENSE.txt','webview.dll','WebviewPy-License.txt','README.md','PRIVACY.md','ROADMAP.md','LICENSE','NOTICE.txt']:
        if (out/name).exists(): archive.write(out/name,'Windows/'+name)

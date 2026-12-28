#!/usr/bin/env python3
"""Reproducible Android build without Gradle; official Android tools + Eclipse ECJ.
Java runtime 17+ and Python 3 required. Network needed on the first build.
Signing material stays in .signing/ and must be retained for future updates.
"""
import argparse, concurrent.futures, hashlib, json, os, pathlib, secrets, shutil, subprocess, sys, urllib.request, zipfile
ROOT = pathlib.Path(__file__).resolve().parent
TOOL = pathlib.Path(os.environ.get('MOZHOU_TOOLS', ROOT / '.tools')).resolve()
BUILD = ROOT / 'build'
SIGN = ROOT / '.signing'
DOWNLOADS = [
 ('https://dl.google.com/android/repository/platform-35_r02.zip', 'platform.zip', 'android-35/android.jar'),
 ('https://dl.google.com/android/repository/build-tools_r35_linux.zip', 'build-tools.zip', 'android-15/lib/d8.jar'),
 ('https://repo.maven.apache.org/maven2/org/eclipse/jdt/ecj/3.39.0/ecj-3.39.0.jar', 'ecj.jar', 'ecj.jar'),
]
def run(args, **kw):
    subprocess.run([str(a) for a in args], check=True, cwd=ROOT, **kw)
def download(item):
    url,name,probe=item
    if (TOOL/probe).exists(): return
    TOOL.mkdir(parents=True, exist_ok=True)
    dest=TOOL/name
    print('Downloading',name,flush=True)
    urllib.request.urlretrieve(url,dest)
    if name.endswith('.zip'):
        with zipfile.ZipFile(dest) as z: z.extractall(TOOL)
def tools():
    with concurrent.futures.ThreadPoolExecutor(3) as ex: list(ex.map(download,DOWNLOADS))
    for name in ['aapt2','zipalign']:(TOOL/'android-15'/name).chmod(0o755)
    return TOOL/'android-15',TOOL/'android-35/android.jar',TOOL/'ecj.jar'
def main():
    parser=argparse.ArgumentParser();parser.add_argument('--version-code',type=int,default=9);parser.add_argument('--version-name',default='1.2.3');a=parser.parse_args()
    bt,android,ecj=tools()
    if BUILD.exists():shutil.rmtree(BUILD)
    for p in ['gen','classes','dex','out']:(BUILD/p).mkdir(parents=True)
    run([bt/'aapt2','compile','--dir',ROOT/'app/src/main/res','-o',BUILD/'resources.zip'])
    run([bt/'aapt2','link','-o',BUILD/'resources.apk','-I',android,'--manifest',ROOT/'app/src/main/AndroidManifest.xml','--java',BUILD/'gen',
         '--replace-version','--version-code',a.version_code,'--version-name',a.version_name,BUILD/'resources.zip'])
    sources=sorted((ROOT/'app/src/main/java').rglob('*.java'))+sorted((BUILD/'gen').rglob('*.java'))
    run(['java','-jar',ecj,'-8','-encoding','UTF-8','-warn:none','-cp',android,'-d',BUILD/'classes',*sources])
    jar=BUILD/'classes.jar'
    with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
        for p in (BUILD/'classes').rglob('*.class'):z.write(p,p.relative_to(BUILD/'classes').as_posix())
    run(['java','-cp',bt/'lib/d8.jar','com.android.tools.r8.D8','--release','--min-api','28','--lib',android,'--output',BUILD/'dex',jar])
    unsigned=BUILD/'unsigned.apk';shutil.copy(BUILD/'resources.apk',unsigned)
    with zipfile.ZipFile(unsigned,'a',zipfile.ZIP_DEFLATED) as z:
        for p in (BUILD/'dex').glob('*.dex'):z.write(p,p.name)
    aligned=BUILD/'aligned.apk';run([bt/'zipalign','-f','-p','4',unsigned,aligned])
    SIGN.mkdir(exist_ok=True);os.chmod(SIGN,0o700)
    password=SIGN/'password.txt';key=SIGN/'release.jks'
    if not key.exists():
        if not password.exists():password.write_text(secrets.token_urlsafe(32));os.chmod(password,0o600)
        run(['keytool','-genkeypair','-keystore',key,'-storetype','JKS','-storepass:file',password,'-keypass:file',password,'-alias','mozhou','-keyalg','RSA','-keysize','3072','-validity','10000','-dname','CN=MoZhou Writer, O=MoZhou, C=CN'])
        os.chmod(key,0o600)
    if not password.exists():raise SystemExit('Signing key exists but password.txt is missing; restore the private signing backup.')
    apk=BUILD/'out'/f'Mozhou-Writer-{a.version_name}.apk'
    run(['java','-jar',bt/'lib/apksigner.jar','sign','--ks',key,'--ks-key-alias','mozhou','--ks-pass','file:'+str(password),'--out',apk,aligned])
    run(['java','-jar',bt/'lib/apksigner.jar','verify','--verbose',apk])
    badging=subprocess.check_output([str(bt/'aapt2'),'dump','badging',str(apk)],text=True)
    if f"versionCode='{a.version_code}'" not in badging or f"versionName='{a.version_name}'" not in badging:
        raise SystemExit('APK manifest version does not match the release; refusing to write update metadata.')
    sha=hashlib.sha256(apk.read_bytes()).hexdigest()
    manifest={'packageName':'cn.mozhou.writer','versionCode':a.version_code,'versionName':a.version_name,'apkUrl':f'https://github.com/189412453/mozhou-writer/releases/download/v{a.version_name}/{apk.name}','sha256':sha,'changelog':'修复流式协议数据累计超过4MB导致中断的问题；正文与协议分别限额，增加有界行/事件读取；协议超限时自动切换完整响应重试，保留已完成作品，所有重试计入调用上限。'}
    (BUILD/'out/update.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    (BUILD/'out/SHA256SUMS').write_text(sha+'  '+apk.name+'\n')
    print('Built',apk,flush=True)
if __name__=='__main__':main()

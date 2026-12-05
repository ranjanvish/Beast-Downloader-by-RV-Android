import concurrent.futures, gzip, hashlib, io, json, os, posixpath, sys, tarfile, urllib.request, zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
WORK=ROOT/'work/runtime-refresh'
REPO='https://packages.termux.dev/apt/termux-main/'
ARCHES={'x86_64':'x86_64','aarch64':'arm64-v8a','arm':'armeabi-v7a','i686':'x86'}
def fetch(url):
    with urllib.request.urlopen(url,timeout=90) as r:return r.read()
def index(arch):
    path=WORK/f'Packages-{arch}.gz'
    if not path.exists():path.write_bytes(fetch(REPO+f'dists/stable/main/binary-{arch}/Packages.gz'))
    packages={}
    for block in gzip.decompress(path.read_bytes()).decode().split('\n\n'):
        fields={}
        for line in block.splitlines():
            if line and not line[0].isspace() and ': ' in line:
                k,v=line.split(': ',1);fields[k]=v
        if fields.get('Package'):packages[fields['Package']]=fields
    selected={};queue=['python','ffmpeg','quickjs-ng','ca-certificates','libcurl']
    while queue:
        name=queue.pop()
        if name in selected:continue
        if name not in packages:raise RuntimeError(f'Missing {name} for {arch}')
        p=packages[name];selected[name]=p
        for dep in p.get('Depends','').split(','):
            choices=[x.strip().split(' ')[0] for x in dep.split('|')]
            choices=[x for x in choices if x]
            if choices:queue.append(next((x for x in choices if x in packages),choices[0]))
    (WORK/f'native-lock-{arch}.json').write_text(json.dumps(selected,indent=2))
    return selected
def download(p):
    path=WORK/'packages'/p['SHA256'];path.parent.mkdir(exist_ok=True)
    if path.exists() and hashlib.sha256(path.read_bytes()).hexdigest()==p['SHA256']:return path
    for attempt in range(3):
        try:
            data=fetch(REPO+p['Filename'])
            if hashlib.sha256(data).hexdigest()!=p['SHA256']:raise RuntimeError('Package checksum mismatch: '+p['Package'])
            path.write_bytes(data);return path
        except Exception:
            if attempt==2:raise

def tarbytes(data):
    assert data[:8]==b'!<arch>\n'
    offset=8
    while offset+60<=len(data):
        name=data[offset:offset+16].decode().strip().rstrip('/');size=int(data[offset+48:offset+58]);payload=data[offset+60:offset+60+size]
        if name.startswith('data.tar'):return payload
        offset+=60+size+size%2
    raise RuntimeError('Missing package data')
def bundle(arch):
    packages=index(arch);print(arch,len(packages),'packages',flush=True)
    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:paths=list(pool.map(download,packages.values()))
    files={};links={};prefix='data/data/com.termux/files/usr/'
    for path in paths:
        with tarfile.open(fileobj=io.BytesIO(tarbytes(path.read_bytes())),mode='r:*') as tar:
            for member in tar:
                name=member.name.lstrip('./')
                if not name.startswith(prefix):continue
                name='usr/'+name[len(prefix):]
                if '..' in name.split('/'):raise RuntimeError('Unsafe archive path')
                if member.isfile():files[name]=tar.extractfile(member).read()
                elif member.issym():
                    target=member.linkname
                    if target.startswith('/data/data/com.termux/files/usr/'):target='usr/'+target.split('/usr/',1)[1]
                    else:target=posixpath.normpath(posixpath.join(posixpath.dirname(name),target))
                    if not target.startswith('usr/'):continue
                    links[name]=target
    def resolve(name,seen=None):
        if name in files:return files[name]
        seen=set() if seen is None else seen
        if name in seen or name not in links:raise RuntimeError('Unresolved link '+name)
        return resolve(links[name],seen|{name})
    abi=ARCHES[arch];jni=ROOT/'app/src/main/jniLibs'/abi;jni.mkdir(parents=True,exist_ok=True)
    for src,dst in [('python3','libpython.so'),('ffmpeg','libffmpeg.so'),('ffprobe','libffprobe.so'),('qjs','libqjs.so')]:
        data=resolve('usr/bin/'+src);assert data[:4]==b'\x7fELF';(jni/dst).write_bytes(data)
    target=ROOT/'app/src/main/assets/runtime'/f'{abi}.zip';target.parent.mkdir(parents=True,exist_ok=True)
    manifest={};written=set()
    with zipfile.ZipFile(target,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=6) as z:
        for name in sorted(set(files)|set(links)):
            islib=name.startswith('usr/lib/') and ('.so' in posixpath.basename(name))
            ispython=name.startswith('usr/lib/python3.') and not any('/'+part+'/' in name for part in ['test','tests','idlelib','ensurepip','tkinter','__pycache__']) and not name.endswith(('.a','.pyc','.pyo'))
            iscert=name.startswith('usr/etc/tls/') or name.startswith('usr/share/ca-certificates/')
            if islib or ispython or iscert:
                try:data=resolve(name)
                except RuntimeError:continue
                digest=hashlib.sha256(data).hexdigest();manifest[name]=digest
                if digest not in written:z.writestr('objects/'+digest,data);written.add(digest)
        z.writestr('manifest.json',json.dumps({'files':manifest,'versions':{n:p['Version'] for n,p in packages.items()}}))
    result={'arch':arch,'abi':abi,'sha256':hashlib.sha256(target.read_bytes()).hexdigest(),'bytes':target.stat().st_size,'versions':{n:p['Version'] for n,p in packages.items()}}
    idx=target.parent/'index.json'; pins=json.loads(idx.read_text()) if idx.exists() else {}; pins[abi]=result['sha256']; idx.write_text(json.dumps(pins,indent=2))
    (WORK/f'bundle-{arch}.json').write_text(json.dumps(result,indent=2));print(abi,'complete',result['bytes'],result['sha256'],flush=True)
if __name__=='__main__':
    WORK.mkdir(parents=True,exist_ok=True)
    for arch in sys.argv[1:] or ['x86_64']:bundle(arch)

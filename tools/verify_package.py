"""Offline APK content and corpus consistency check. Also run apksigner verify."""
from pathlib import Path
from zipfile import ZipFile
from hashlib import sha256
import csv
import json

root=Path(__file__).resolve().parent.parent
apk=root/'dist/ZhiTi-1.0.apk'
sha=sha256(apk.read_bytes()).hexdigest().upper()
assert sha==apk.with_suffix(".apk.sha256").read_text().strip()
with ZipFile(apk) as z:
    assert z.testzip() is None
    assert 'AndroidManifest.xml' in z.namelist()
    assert 'classes.dex' in z.namelist()
    assert not any(p.endswith(('.so','.p12','.jks','.keystore','.dpapi')) for p in z.namelist())
    data=json.loads(z.read('assets/bank.json'))
    assert len(data)==616 and len({q['question'] for q in data})==616
    assert len({q['chapter'] for q in data})==14
    assert [int(q['number']) for q in data]==list(range(1,617))
    assert all(q['answer'].strip() and q['question'].strip() for q in data)
    assert all(q['options'] for q in data if q['type']=='单选题')
    with (root/'examples/传感器616题.csv').open(encoding='utf-8-sig',newline='') as f:
        assert list(csv.DictReader(f))==data
    for f in (root/'app/src/main/assets').rglob('*'):
        if f.is_file():
            assert z.read(f.relative_to(root/'app/src/main').as_posix())==f.read_bytes()
    print('APK:',sha)
    print('616 questions, 14 chapters, CSV equality, dictionary assets, no native binaries or signing keys: PASS')
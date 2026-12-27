"""Create an editable Android Studio archive without machine settings or signing files."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
root=Path(__file__).resolve().parent.parent
items=['app/src','app/build.gradle','gradle/wrapper','gradle.properties','gradlew','gradlew.bat','settings.gradle','build.gradle','.gitignore','examples','tools','README.md','IMPORT.md','MAINTENANCE.md','TESTING.md','reports']
archive=root/'dist/ZhiTi-1.0-source.zip'
with ZipFile(archive,'w',compression=ZIP_DEFLATED,compresslevel=8) as z:
    for item in items:
        p=root/item
        assert p.exists(),str(p)
        for file in (sorted(p.rglob('*')) if p.is_dir() else [p]):
            if file.is_file() and '.pyc' not in file.name:
                assert not file.name.endswith(('.jks','.keystore','.dpapi','.p12','.apk'))
                z.write(file,'ZhiTi/'+file.relative_to(root).as_posix())
with ZipFile(archive) as z:
    assert z.testzip() is None
    assert 'ZhiTi/app/src/main/java/cn/xstudy/ime/Keyboard.kt' in z.namelist()
    assert 'ZhiTi/gradle/wrapper/gradle-wrapper.jar' in z.namelist()
    print(archive,len(z.namelist()),archive.stat().st_size)
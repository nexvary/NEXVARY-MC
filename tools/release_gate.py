from pathlib import Path
import hashlib,json,re,sys,xml.etree.ElementTree as ET

root=Path(__file__).resolve().parents[1]
main=root/'app/src/main'
for p in main.rglob('*.xml'):
    ET.parse(p)
manifest=(main/'AndroidManifest.xml').read_text().lower()
assert 'uses-permission' not in manifest
assert 'allowbackup="false"' in manifest and 'usescleartexttraffic="false"' in manifest
assert 'android:icon="@mipmap/ic_launcher"' in manifest
paths=[root/p for p in ('app/build.gradle','build.gradle','settings.gradle','gradle.properties')]
paths+=list(main.rglob('*.java'))+list(main.rglob('*.xml'))
blob='\n'.join(p.read_text() for p in paths).lower()
for forbidden in ('com.google.firebase','play-services','com.google.android.gms.ads','firebase-analytics','android.permission.internet','read_media_images'):
    assert forbidden not in blob,forbidden
def strings(locale):
    entries=ET.parse(main/f'res/values{locale}/strings.xml').getroot()
    values={i.attrib['name']:i.text for i in entries}
    assert len(values)==len(entries) and all(values.values())
    return values
base=strings('')
for locale in 'ar tr es de it fr ur fa ru'.split():
    translated=strings('-'+locale)
    assert translated.keys()==base.keys(),locale
    assert all(translated[k]!=v for k,v in base.items() if k!='app_name' and (locale,k)!=('fr','time')),locale
assert (root/'LICENSE').read_text().count('END OF TERMS AND CONDITIONS')==1
assert hashlib.sha256(next((root/'brand').glob('*.png')).read_bytes()).hexdigest()=='088008e02dc40972aecf91af36dd26380574a9dfe6ac40278863915babb60d21'
src=main/'java/com/nexvary/mc'
links=(src/'AppLinks.java').read_text()
about=(src/'AboutActivity.java').read_text()
for label,url in json.loads((root/'brand/Nexvary-Links.json').read_text()).items():
    key,=re.findall(r'String (\w+) = "'+re.escape(url)+'";',links)
    if label=='Email': label=url[7:]
    assert about.count(f'link("{label}",AppLinks.{key})')==1
gradle=paths[0].read_text()
code=int(re.search(r'versionCode (\d+)',gradle)[1])
name=re.search("versionName '([^']+)'",gradle)[1]
assert "applicationId 'com.nexvary.mc'" in gradle
assert (name,code)==("1.5.1",12)
assert all(x in gradle for x in ("minSdk 29","compileSdk 35","targetSdk 35"))
for arg in sys.argv[1:]:
    receipt=Path(arg)
    data=json.loads(receipt.read_text())
    assert data['applicationId']=='com.nexvary.mc' and data['variantName']==receipt.parent.name
    item,=data['elements']
    assert (item['versionName'],item['versionCode'])==(name,code)
    apk=receipt.parent/item['outputFile']
    assert apk.stat().st_size>0
    print(apk.name,hashlib.sha256(apk.read_bytes()).hexdigest())
print('PASS',name,code,len(base),'keys x 10')

# Guard the safety copy separately from translated-key coverage.
pixel_terms = dict(en="pixels", ar="البكسلات", tr="piksellerde", de="Pixeln",
                   fr="pixels", it="pixel", es="píxeles", ru="пикселях", fa="پیکسل", ur="پکسل")
for language, term in pixel_terms.items():
    copy = strings('' if language == 'en' else '-' + language)
    note = copy['deep_note']
    assert 'JPEG' in note and term in note, language
    assert len({note, copy['standard_note'], copy['partial'], copy['resource_warning']}) == 4
    assert 'hidden pixels' not in note and 'gizli pikseller' not in note
print('PASS PDF disclosure guards x 10')

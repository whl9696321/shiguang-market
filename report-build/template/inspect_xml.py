import sys, zipfile, re
p = sys.argv[1]
z = zipfile.ZipFile(p)
names = z.namelist()
print("== media ==", [n for n in names if n.startswith('word/media')])
for n in sorted(n for n in names if re.match(r'word/(header|footer)\d+\.xml', n)):
    xml = z.read(n).decode('utf-8')
    txt = re.sub(r'<[^>]+>', '|', xml)
    txt = re.sub(r'\|+', '|', txt)
    print("==", n, "len", len(xml))
    print("   textpieces:", txt[:400])
    if 'PAGE' in xml:
        m = re.search(r'<w:p[ >].*</w:p>', xml, re.S)
        print("   para xml snippet:", xml[:1500].replace('><', '>\n<')[:1500])
doc = z.read('word/document.xml').decode('utf-8')
for m in re.finditer(r'<w:sectPr[ >].*?</w:sectPr>', doc, re.S):
    print("== sectPr ==")
    print(m.group(0)[:700])

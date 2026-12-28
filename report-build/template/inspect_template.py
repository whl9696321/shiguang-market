import sys, zipfile, re
from docx import Document
from docx.shared import Pt
p = sys.argv[1]
doc = Document(p)
print("=== sections ===")
for i, s in enumerate(doc.sections):
    print("section", i, "page", s.page_width, s.page_height, "margins L/R/T/B", s.left_margin, s.right_margin, s.top_margin, s.bottom_margin, "header_dist", s.header_distance, "footer_dist", s.footer_distance, "gutter", s.gutter)
    print("  different_first_page_header_footer:", s.different_first_page_header_footer)
    for hp in s.header.paragraphs:
        print("  HEADER:", repr(hp.text), "align", hp.alignment)
        for r in hp.runs:
            print("    run:", repr(r.text[:40]), "font", r.font.name, r.font.size, "eastAsia", r._element.rPr.rFonts.get('{http://schemas.openxmlformats.org/wordprocessingml/2006/main}eastAsia') if r._element.rPr is not None and r._element.rPr.rFonts is not None else None)
    for fp in s.footer.paragraphs:
        print("  FOOTER:", repr(fp.text), "align", fp.alignment)
        fld = fp._element.findall('.//{http://schemas.openxmlformats.org/wordprocessingml/2006/main}instrText')
        print("    fields:", [f.text for f in fld])
print("=== body paragraphs ===")
for i, para in enumerate(doc.paragraphs):
    if not para.text.strip():
        continue
    runs = []
    for r in para.runs:
        rf = r._element.rPr.rFonts if (r._element.rPr is not None) else None
        ea = rf.get('{http://schemas.openxmlformats.org/wordprocessingml/2006/main}eastAsia') if rf is not None else None
        asc = rf.get('{http://schemas.openxmlformats.org/wordprocessingml/2006/main}ascii') if rf is not None else None
        sz = r.font.size.pt if r.font.size else None
        runs.append(f"[{r.text[:40]!r} font={r.font.name}/{asc}/{ea} sz={sz} b={r.bold} u={r.underline}]")
    pf = para.paragraph_format
    print(i, repr(para.text[:80]), "style=", para.style.name if para.style else None, "align=", para.alignment, "first_line=", pf.first_line_indent, "line_sp=", pf.line_spacing, "before/after=", pf.space_before, pf.space_after)
    for rr in runs:
        print("     ", rr)
print("=== tables ===", len(doc.tables))

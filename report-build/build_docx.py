# -*- coding: utf-8 -*-
"""
将 report-build/full-manuscript.md 按四川信息职业技术学院毕业设计说明书格式生成 Word 文档。
用法：python build_docx.py [--input full-manuscript.md] [--output ../拾光集市-毕业设计说明书.docx]
"""
import argparse
import os
import re
import sys
from datetime import datetime

from docx import Document
from docx.enum.section import WD_SECTION
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
PROJECT = os.path.dirname(HERE)
ASSETS_DIR = os.path.join(HERE, "assets")
DOCS_IMG_DIR = os.path.join(PROJECT, "docs", "images")

TITLE_LINE1 = "拾光集市校园二手闲置交易平台"
TITLE_LINE2 = "的设计与实现"
MAJOR = "软件技术"
HEADER_TEXT = "四川信息职业技术学院毕业设计说明书（论文）"
DATE_TEXT = "2026 年 12 月"

BLACK = RGBColor(0, 0, 0)
FONT_HEI = "黑体"
FONT_SONG = "宋体"
FONT_EN = "Times New Roman"

ASSET_MAP = {
    "arch": os.path.join(ASSETS_DIR, "fig-4-1-architecture.png"),
    "modules": os.path.join(ASSETS_DIR, "fig-4-2-modules.png"),
    "er": os.path.join(ASSETS_DIR, "fig-4-3-er.png"),
    "home": os.path.join(DOCS_IMG_DIR, "01-home.jpg"),
    "market": os.path.join(DOCS_IMG_DIR, "02-market.jpg"),
    "detail": os.path.join(DOCS_IMG_DIR, "03-detail.jpg"),
    "login": os.path.join(DOCS_IMG_DIR, "04-login.jpg"),
    "publish": os.path.join(DOCS_IMG_DIR, "05-publish.jpg"),
    "profile": os.path.join(DOCS_IMG_DIR, "06-profile.jpg"),
    "dashboard": os.path.join(DOCS_IMG_DIR, "07-dashboard.jpg"),
    "github": os.path.join(DOCS_IMG_DIR, "08-github.jpg"),
}

# ------------------------------------------------------------------ 底层工具

PPR_ORDER = [
    "pStyle", "keepNext", "keepLines", "pageBreakBefore", "framePr", "widowControl",
    "numPr", "suppressLineNumbers", "pBdr", "shd", "tabs", "suppressAutoHyphens",
    "kinsoku", "wordWrap", "overflowPunct", "topLinePunct", "autoSpaceDE", "autoSpaceDN",
    "bidi", "adjustRightInd", "snapToGrid", "spacing", "ind", "contextualSpacing",
    "mirrorIndents", "suppressOverlap", "jc", "textDirection", "textAlignment",
    "textboxTightWrap", "outlineLvl", "divId", "cnfStyle", "rPr", "sectPr", "pPrChange",
]
TBLPR_ORDER = [
    "tblStyle", "tblpPr", "tblOverlap", "bidiVisual", "tblStyleRowBandSize",
    "tblStyleColBandSize", "tblW", "jc", "tblCellSpacing", "tblInd", "tblBorders",
    "shd", "tblLayout", "tblCellMar", "tblLook", "tblCaption", "tblDescription",
]


def insert_ordered(parent, el, order):
    tag = el.tag.split("}")[1]
    idx = order.index(tag)
    for child in list(parent):
        ctag = child.tag.split("}")[1]
        if ctag in order and order.index(ctag) > idx:
            child.addprevious(el)
            return
    parent.append(el)


def set_run_font(run, east=FONT_SONG, ascii_f=FONT_EN, size=12, bold=None,
                 color=BLACK, superscript=None, underline=None):
    run.font.name = ascii_f
    rpr = run._element.get_or_add_rPr()
    rfonts = rpr.rFonts
    if rfonts is None:
        rfonts = OxmlElement("w:rFonts")
        rpr.insert(0, rfonts)
    rfonts.set(qn("w:ascii"), ascii_f)
    rfonts.set(qn("w:hAnsi"), ascii_f)
    rfonts.set(qn("w:eastAsia"), east)
    rfonts.set(qn("w:cs"), ascii_f)
    run.font.size = Pt(size)
    if bold is not None:
        run.bold = bold
    if color is not None:
        run.font.color.rgb = color
    if superscript is not None:
        run.font.superscript = superscript
    if underline is not None:
        run.underline = underline


def set_para_fmt(par, align=WD_ALIGN_PARAGRAPH.JUSTIFY, first_line_chars=200,
                 line_spacing=1.5, before=0, after=0, keep_with_next=False,
                 page_break_before=False, left_indent_cm=None, hanging_cm=None):
    pf = par.paragraph_format
    pf.alignment = align
    pf.line_spacing = line_spacing
    pf.space_before = Pt(before)
    pf.space_after = Pt(after)
    pf.keep_with_next = keep_with_next
    pf.page_break_before = page_break_before
    if left_indent_cm is not None:
        pf.left_indent = Cm(left_indent_cm)
    if hanging_cm is not None:
        pf.first_line_indent = Cm(-hanging_cm)
    elif first_line_chars:
        pf.first_line_indent = Cm(0.74)
    else:
        pf.first_line_indent = Cm(0)
    # 首行缩进 2 字符（Word 东亚版式）
    ppr = par._p.get_or_add_pPr()
    ind = ppr.find(qn("w:ind"))
    if ind is None:
        ind = OxmlElement("w:ind")
        insert_ordered(ppr, ind, PPR_ORDER)
    if first_line_chars and hanging_cm is None:
        ind.set(qn("w:firstLineChars"), str(first_line_chars))
        ind.set(qn("w:firstLine"), "480")


def add_field(paragraph, instr, placeholder="1", font_size=10.5, east=FONT_SONG):
    """在段落末尾插入一个 Word 域（begin / instrText / separate / 结果占位 / end）。"""
    r1 = paragraph.add_run()
    fc = OxmlElement("w:fldChar")
    fc.set(qn("w:fldCharType"), "begin")
    r1._r.append(fc)

    r2 = paragraph.add_run()
    it = OxmlElement("w:instrText")
    it.set(qn("xml:space"), "preserve")
    it.text = instr
    r2._r.append(it)

    r3 = paragraph.add_run()
    fc = OxmlElement("w:fldChar")
    fc.set(qn("w:fldCharType"), "separate")
    r3._r.append(fc)

    r4 = paragraph.add_run(placeholder)
    set_run_font(r4, east=east, size=font_size)

    r5 = paragraph.add_run()
    fc = OxmlElement("w:fldChar")
    fc.set(qn("w:fldCharType"), "end")
    r5._r.append(fc)
    for r in (r1, r2, r3, r5):
        set_run_font(r, east=east, size=font_size)


def setup_section(sec, fmt=None, start=None):
    sec.page_width = Cm(21.0)
    sec.page_height = Cm(29.7)
    sec.top_margin = Cm(2.54)
    sec.bottom_margin = Cm(2.54)
    sec.left_margin = Cm(3.18)
    sec.right_margin = Cm(3.18)
    sec.header_distance = Cm(1.5)
    sec.footer_distance = Cm(1.5)
    sectPr = sec._sectPr
    pgMar = sectPr.find(qn("w:pgMar"))
    if pgMar is not None:
        pgMar.set(qn("w:gutter"), "567")
    if fmt:
        old = sectPr.find(qn("w:pgNumType"))
        if old is not None:
            sectPr.remove(old)
        pg = OxmlElement("w:pgNumType")
        pg.set(qn("w:fmt"), fmt)
        pg.set(qn("w:start"), str(start))
        cols = sectPr.find(qn("w:cols"))
        if cols is not None:
            cols.addprevious(pg)
        else:
            sectPr.append(pg)


def setup_header(sec):
    hdr = sec.header
    hdr.is_linked_to_previous = False
    p = hdr.paragraphs[0]
    for r in list(p.runs):
        r._r.getparent().remove(r._r)
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.first_line_indent = Cm(0)
    p.paragraph_format.space_before = Pt(0)
    p.paragraph_format.space_after = Pt(0)
    p.paragraph_format.line_spacing = 1.0
    # 页眉下边线：0.8mm 粗线（w:sz 单位为 1/8 磅，0.8mm ≈ 2.27pt ≈ 18）
    ppr = p._p.get_or_add_pPr()
    old = ppr.find(qn("w:pBdr"))
    if old is not None:
        ppr.remove(old)
    pbdr = OxmlElement("w:pBdr")
    bottom = OxmlElement("w:bottom")
    bottom.set(qn("w:val"), "single")
    bottom.set(qn("w:sz"), "18")
    bottom.set(qn("w:space"), "1")
    bottom.set(qn("w:color"), "000000")
    pbdr.append(bottom)
    insert_ordered(ppr, pbdr, PPR_ORDER)
    r = p.add_run(HEADER_TEXT)
    set_run_font(r, east=FONT_SONG, size=10.5, color=BLACK)


def setup_footer(sec, with_prefix=False):
    ftr = sec.footer
    ftr.is_linked_to_previous = False
    p = ftr.paragraphs[0]
    for r in list(p.runs):
        r._r.getparent().remove(r._r)
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.first_line_indent = Cm(0)
    p.paragraph_format.space_before = Pt(0)
    p.paragraph_format.space_after = Pt(0)
    p.paragraph_format.line_spacing = 1.0
    if with_prefix:
        r = p.add_run("第 ")
        set_run_font(r, east=FONT_SONG, size=10.5)
        add_field(p, " PAGE  \\* MERGEFORMAT ", "1", font_size=10.5)
        r = p.add_run(" 页")
        set_run_font(r, east=FONT_SONG, size=10.5)
    else:
        add_field(p, " PAGE  \\* MERGEFORMAT ", "I", font_size=10.5)


def add_style_toc(doc):
    """定义 TOC 1/2/3 目录样式，供 Word 更新目录域时使用。"""
    styles_el = doc.styles.element
    specs = [
        ("TOC1", "toc 1", FONT_HEI, 0, 12),
        ("TOC2", "toc 2", FONT_SONG, 0.42, 12),
        ("TOC3", "toc 3", FONT_SONG, 0.85, 12),
    ]
    for sid, name, east, indent_cm, sz in specs:
        xml = (
            '<w:style xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" '
            f'w:type="paragraph" w:styleId="{sid}">'
            f'<w:name w:val="{name}"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/>'
            '<w:uiPriority w:val="39"/><w:unhideWhenUsed/>'
            '<w:pPr><w:tabs><w:tab w:val="right" w:leader="dot" w:pos="7720"/></w:tabs>'
            f'<w:spacing w:before="40" w:after="0" w:line="300" w:lineRule="auto"/>'
            f'<w:ind w:left="{int(indent_cm * 567)}" w:leftChars="0" w:firstLine="0"/></w:pPr>'
            f'<w:rPr><w:rFonts w:ascii="Times New Roman" w:hAnsi="Times New Roman" w:eastAsia="{east}"/>'
            f'<w:sz w:val="{int(sz * 2)}"/><w:szCs w:val="{int(sz * 2)}"/></w:rPr></w:style>'
        )
        from docx.oxml import parse_xml
        styles_el.append(parse_xml(xml))


# ------------------------------------------------------------------ 文档构建

class Builder:
    def __init__(self, md_path, out_path):
        self.md_path = md_path
        self.out_path = out_path
        self.doc = Document()
        self.in_refs = False
        self.heading1_count = 0      # 全文已写的 H1 数
        self.first_h1_in_main = False
        self.stats = {"chars": 0, "h1": 0, "h2": 0, "h3": 0, "tables": 0, "figs": 0, "paras": 0}
        self.used_assets = []
        self.after_table = False

    # ---------- 全局样式
    def setup_styles(self):
        doc = self.doc
        styles = doc.styles
        normal = styles["Normal"]
        normal.font.name = FONT_EN
        normal.font.size = Pt(12)
        rpr = normal.element.get_or_add_rPr()
        rf = rpr.rFonts
        if rf is None:
            rf = OxmlElement("w:rFonts")
            rpr.insert(0, rf)
        rf.set(qn("w:ascii"), FONT_EN)
        rf.set(qn("w:hAnsi"), FONT_EN)
        rf.set(qn("w:eastAsia"), FONT_SONG)
        pf = normal.paragraph_format
        pf.line_spacing = 1.5
        pf.space_before = Pt(0)
        pf.space_after = Pt(0)

        specs = [
            ("Heading 1", 18, WD_ALIGN_PARAGRAPH.CENTER, 12, 18),
            ("Heading 2", 15, WD_ALIGN_PARAGRAPH.LEFT, 12, 6),
            ("Heading 3", 14, WD_ALIGN_PARAGRAPH.LEFT, 6, 6),
        ]
        for name, size, align, before, after in specs:
            st = styles[name]
            st.font.name = FONT_EN
            st.font.size = Pt(size)
            st.font.bold = False
            st.font.italic = False
            st.font.color.rgb = BLACK
            rpr = st.element.get_or_add_rPr()
            rf = rpr.rFonts
            if rf is None:
                rf = OxmlElement("w:rFonts")
                rpr.insert(0, rf)
            rf.set(qn("w:ascii"), FONT_EN)
            rf.set(qn("w:hAnsi"), FONT_EN)
            rf.set(qn("w:eastAsia"), FONT_HEI)
            col = rpr.find(qn("w:color"))
            if col is not None:
                for a in ("themeColor", "themeShade", "themeTint"):
                    col.attrib.pop(qn("w:" + a), None)
            spf = st.paragraph_format
            spf.alignment = align
            spf.space_before = Pt(before)
            spf.space_after = Pt(after)
            spf.line_spacing = 1.5
            spf.first_line_indent = Cm(0)
            spf.keep_with_next = True

        add_style_toc(doc)

        # 打开文档时自动更新域（目录 / 页码）
        settings = doc.settings.element
        if settings.find(qn("w:updateFields")) is None:
            uf = OxmlElement("w:updateFields")
            uf.set(qn("w:val"), "true")
            settings.append(uf)

    # ---------- 扉页
    def build_cover(self):
        doc = self.doc
        sec0 = doc.sections[0]
        setup_section(sec0)

        def cover_par(text, east, size, align=WD_ALIGN_PARAGRAPH.CENTER, before=0, after=0,
                      left_indent=None, underline=False, spacing=1.0):
            p = doc.add_paragraph()
            pf = p.paragraph_format
            pf.alignment = align
            pf.first_line_indent = Cm(0)
            pf.line_spacing = spacing
            pf.space_before = Pt(before)
            pf.space_after = Pt(after)
            if left_indent is not None:
                pf.left_indent = Cm(left_indent)
            r = p.add_run(text)
            set_run_font(r, east=east, size=size, underline=underline)
            return p

        cover_par("四川信息职业技术学院", FONT_SONG, 36, before=48, after=6)
        cover_par("毕业设计说明书（论文）", FONT_HEI, 40, before=6, after=0)

        cover_par("设计（论文）题目：", FONT_HEI, 18, align=WD_ALIGN_PARAGRAPH.LEFT,
                  before=90, after=4, left_indent=0.8)
        cover_par(TITLE_LINE1, FONT_HEI, 18, before=2, after=0, underline=True)
        cover_par(TITLE_LINE2, FONT_HEI, 18, before=0, after=0, underline=True)

        rows = [
            ("专　　业：", MAJOR),
            ("班　　级：", ""),
            ("学　　号：", ""),
            ("姓　　名：", ""),
            ("指导教师：", ""),
        ]
        for i, (lab, val) in enumerate(rows):
            p = doc.add_paragraph()
            pf = p.paragraph_format
            pf.alignment = WD_ALIGN_PARAGRAPH.LEFT
            pf.first_line_indent = Cm(0)
            pf.line_spacing = 1.2
            pf.space_before = Pt(15 if i == 0 else 8)
            pf.space_after = Pt(0)
            pf.left_indent = Cm(2.0)
            r = p.add_run(lab)
            set_run_font(r, east=FONT_HEI, size=18)
            value_text = ("  " + val + "  ") if val else "　　　　　　"
            r2 = p.add_run(value_text)
            set_run_font(r2, east=FONT_HEI, size=18, underline=True)

        cover_par(DATE_TEXT, FONT_HEI, 18, before=60, after=0)

    # ---------- 目录页（front matter 标题）
    def build_toc(self):
        doc = self.doc
        p = doc.add_paragraph()
        set_para_fmt(p, align=WD_ALIGN_PARAGRAPH.CENTER, first_line_chars=0, line_spacing=1.0,
                     before=0, after=12)
        r = p.add_run("目  录")
        set_run_font(r, east=FONT_HEI, size=18)

        p2 = doc.add_paragraph()
        set_para_fmt(p2, align=WD_ALIGN_PARAGRAPH.LEFT, first_line_chars=0, line_spacing=1.5)

        def fld(kind):
            el = OxmlElement("w:fldChar")
            el.set(qn("w:fldCharType"), kind)
            return el

        r1 = p2.add_run(); r1._r.append(fld("begin"))
        r2 = p2.add_run()
        it = OxmlElement("w:instrText")
        it.set(qn("xml:space"), "preserve")
        it.text = ' TOC \\o "1-3" \\h \\z \\u '
        r2._r.append(it)
        r3 = p2.add_run(); r3._r.append(fld("separate"))
        r4 = p2.add_run("（打开文档时若提示更新域，请选择“是”，目录与页码将自动生成；也可右键此处→更新域）")
        set_run_font(r4, east=FONT_SONG, size=10.5, color=RGBColor(0x59, 0x59, 0x59))
        r5 = p2.add_run(); r5._r.append(fld("end"))

    def start_main_section(self):
        doc = self.doc
        sec = doc.add_section(WD_SECTION.NEW_PAGE)
        setup_section(sec, fmt="decimal", start=1)
        setup_header(sec)
        setup_footer(sec, with_prefix=True)

    # ---------- 标题
    def add_heading(self, level, text):
        doc = self.doc
        text = text.replace("**", "").strip()
        self.after_table = False
        p = doc.add_paragraph(style=f"Heading {level}")
        r = p.add_run(text)
        sz = {1: 18, 2: 15, 3: 14}[level]
        set_run_font(r, east=FONT_HEI, size=sz, bold=False)
        if level == 1:
            first_in_main = self.heading1_count == 0
            self.heading1_count += 1
            if first_in_main or text.startswith("第1章"):
                p.paragraph_format.page_break_before = False if (text.startswith("第1章") and first_in_main) else True
            else:
                p.paragraph_format.page_break_before = True
            # 目录之后、正文之前的“摘要”需要另起一页
            if text.replace(" ", "") in ("摘要",):
                p.paragraph_format.page_break_before = True
            self.in_refs = text.replace(" ", "") == "参考文献"
            self.stats["h1"] += 1
        elif level == 2:
            self.stats["h2"] += 1
        else:
            self.stats["h3"] += 1
        return p

    # ---------- 正文段落（含引用上标与关键词行）
    def add_body(self, text, bullet=False):
        doc = self.doc
        text = text.strip()
        if not text:
            return
        if text.startswith("关键词"):
            p = doc.add_paragraph()
            set_para_fmt(p, align=WD_ALIGN_PARAGRAPH.LEFT, first_line_chars=0, line_spacing=1.5,
                         before=12, after=0)
            self._add_runs(p, text, east=FONT_HEI, size=12, sup_cites=False)
            self.stats["paras"] += 1
            return
        p = doc.add_paragraph()
        if bullet:
            set_para_fmt(p, align=WD_ALIGN_PARAGRAPH.JUSTIFY, first_line_chars=0, line_spacing=1.5,
                         before=0, after=0, left_indent_cm=0.74, hanging_cm=0.42)
            self._add_runs(p, "• " + text, east=FONT_SONG, size=12, sup_cites=not self.in_refs)
        elif self.in_refs:
            set_para_fmt(p, align=WD_ALIGN_PARAGRAPH.JUSTIFY, first_line_chars=0, line_spacing=1.5,
                         before=0, after=0, left_indent_cm=0.85, hanging_cm=0.85)
            self._add_runs(p, text, east=FONT_SONG, size=12, sup_cites=False)
        else:
            before = 6 if self.after_table else 0
            self.after_table = False
            set_para_fmt(p, align=WD_ALIGN_PARAGRAPH.JUSTIFY, first_line_chars=200, line_spacing=1.5,
                         before=before, after=0)
            self._add_runs(p, text, east=FONT_SONG, size=12, sup_cites=True)
        self.stats["paras"] += 1

    def _add_runs(self, p, text, east=FONT_SONG, size=12, sup_cites=True, bold=False):
        text = text.replace("**", "").replace("`", "")
        # 去掉 markdown 转义反斜杠
        text = text.replace("\\", "")
        if self.in_refs:
            sup_cites = False
        if not sup_cites:
            r = p.add_run(text)
            set_run_font(r, east=east, size=size, bold=bold)
            return
        parts = re.split(r"(\[\d+(?:\s*[,，\-–—]\s*\d+)*\])", text)
        for part in parts:
            if not part:
                continue
            if re.fullmatch(r"\[\d+(?:\s*[,，\-–—]\s*\d+)*\]", part):
                r = p.add_run(part)
                set_run_font(r, east=east, size=9, superscript=True)
            else:
                r = p.add_run(part)
                set_run_font(r, east=east, size=size, bold=bold)

    # ---------- 图
    def add_figure(self, caption, key):
        doc = self.doc
        path = ASSET_MAP.get(key)
        if not path or not os.path.exists(path):
            print("[warn] 找不到图片资源:", key, path)
            return
        self.used_assets.append(key)
        self.after_table = False
        w_px, h_px = Image.open(path).size
        aspect = h_px / float(w_px)
        width_cm = 13.4
        if aspect > 1.12:
            width_cm = min(13.4, 15.5 / aspect)
        p = doc.add_paragraph()
        set_para_fmt(p, align=WD_ALIGN_PARAGRAPH.CENTER, first_line_chars=0, line_spacing=1.0,
                     before=6, after=0, keep_with_next=True)
        r = p.add_run()
        r.add_picture(path, width=Cm(width_cm))
        cap = doc.add_paragraph()
        set_para_fmt(cap, align=WD_ALIGN_PARAGRAPH.CENTER, first_line_chars=0, line_spacing=1.0,
                     before=4, after=10)
        r2 = cap.add_run(caption.strip())
        set_run_font(r2, east=FONT_SONG, size=10.5)
        self.stats["figs"] += 1

    # ---------- 表
    def add_table(self, caption, rows):
        doc = self.doc
        if not rows:
            return
        if caption:
            cp = doc.add_paragraph()
            set_para_fmt(cp, align=WD_ALIGN_PARAGRAPH.CENTER, first_line_chars=0, line_spacing=1.0,
                         before=8, after=3, keep_with_next=True)
            rc = cp.add_run(caption.strip())
            set_run_font(rc, east=FONT_SONG, size=10.5, bold=True)

        ncol = max(len(r) for r in rows)
        norm = []
        for r in rows:
            r = [c.strip() for c in r]
            if len(r) < ncol:
                r = r + [""] * (ncol - len(r))
            norm.append(r[:ncol])
        header = norm[0]
        body = norm[1:]

        table = doc.add_table(rows=len(norm), cols=ncol)
        table.alignment = WD_TABLE_ALIGNMENT.CENTER
        table.autofit = False
        tbl = table._tbl
        tblPr = tbl.tblPr

        # 表格总宽与固定布局
        for old in tblPr.findall(qn("w:tblW")):
            tblPr.remove(old)
        tblW = OxmlElement("w:tblW")
        tblW.set(qn("w:w"), "5000")
        tblW.set(qn("w:type"), "pct")
        insert_ordered(tblPr, tblW, TBLPR_ORDER)

        layout = OxmlElement("w:tblLayout")
        layout.set(qn("w:type"), "fixed")
        insert_ordered(tblPr, layout, TBLPR_ORDER)

        # 三线表边框
        borders = OxmlElement("w:tblBorders")
        for edge, val, sz in (("top", "single", "12"), ("left", "nil", "0"),
                              ("bottom", "single", "12"), ("right", "nil", "0"),
                              ("insideH", "nil", "0"), ("insideV", "nil", "0")):
            el = OxmlElement(f"w:{edge}")
            el.set(qn("w:val"), val)
            if val != "nil":
                el.set(qn("w:sz"), sz)
                el.set(qn("w:space"), "0")
                el.set(qn("w:color"), "000000")
            borders.append(el)
        for old in tblPr.findall(qn("w:tblBorders")):
            tblPr.remove(old)
        insert_ordered(tblPr, borders, TBLPR_ORDER)

        # 列宽：按内容长度分配（单位 cm，总宽 13.4cm）
        usable = 13.4
        weights = []
        for c in range(ncol):
            lens = [len(re.sub(r"\s+", "", row[c])) for row in norm if row[c]]
            mx = max(lens) if lens else 4
            weights.append(max(4.0, min(18.0, float(mx))))
        total_w = sum(weights)
        col_cm = [max(1.3, usable * w / total_w) for w in weights]
        scale = usable / sum(col_cm)
        col_cm = [w * scale for w in col_cm]
        for c in range(ncol):
            table.columns[c].width = Cm(col_cm[c])

        for ri, row in enumerate(norm):
            tr = table.rows[ri]
            trPr = tr._tr.get_or_add_trPr()
            cant = OxmlElement("w:cantSplit")
            trPr.append(cant)
            if ri == 0:
                th = OxmlElement("w:tblHeader")
                trPr.append(th)
            for ci in range(ncol):
                cell = tr.cells[ci]
                cell.width = Cm(col_cm[ci])
                # 单元格边距
                tcPr = cell._tc.get_or_add_tcPr()
                if ri == 0:
                    tcB = OxmlElement("w:tcBorders")
                    bt = OxmlElement("w:bottom")
                    bt.set(qn("w:val"), "single")
                    bt.set(qn("w:sz"), "6")
                    bt.set(qn("w:space"), "0")
                    bt.set(qn("w:color"), "000000")
                    tcB.append(bt)
                    tcPr.append(tcB)
                vAlign = OxmlElement("w:vAlign")
                vAlign.set(qn("w:val"), "center")
                tcPr.append(vAlign)
                p = cell.paragraphs[0]
                set_para_fmt(p, align=WD_ALIGN_PARAGRAPH.CENTER, first_line_chars=0,
                             line_spacing=1.0, before=1, after=1)
                p.paragraph_format.line_spacing = 1.15
                txt = row[ci].replace("**", "").replace("`", "")
                r = p.add_run(txt)
                set_run_font(r, east=FONT_SONG, size=10.5, bold=(ri == 0))
        self.stats["tables"] += 1
        self.after_table = True

    # ---------- 解析并写入
    def build(self):
        self.setup_styles()
        self.build_cover()

        sec1 = self.doc.add_section(WD_SECTION.NEW_PAGE)
        setup_section(sec1, fmt="upperRoman", start=1)
        setup_header(sec1)
        setup_footer(sec1, with_prefix=False)
        self.build_toc()

        with open(self.md_path, "r", encoding="utf-8") as f:
            raw_lines = f.read().splitlines()

        # 去掉可能存在的 BOM
        if raw_lines and raw_lines[0].startswith("\ufeff"):
            raw_lines[0] = raw_lines[0].lstrip("\ufeff")

        lines = raw_lines
        n = len(lines)
        i = 0
        in_main = False
        pending_caption = None
        text_buf = []

        def flush_par():
            nonlocal text_buf
            if text_buf:
                txt = "".join(s.strip() for s in text_buf).strip()
                if txt:
                    self.add_body(txt)
                    self.stats["chars"] += len(re.sub(r"\s+", "", txt))
                text_buf = []

        def is_block_start(s):
            t = s.strip()
            return (t.startswith("#") or t.startswith("|") or t.startswith("![")
                    or t.startswith("<!--") or t.startswith("- ") or t.startswith("* ")
                    or t in ("---", "***", "___")
                    or re.match(r"^表\s*[0-9附一二三四五六七八九十]+[-–—][0-9]+", t))

        while i < n:
            raw = lines[i]
            line = raw.strip()

            if not line:
                flush_par()
                i += 1
                continue
            if line.startswith("<!--"):
                flush_par()
                while i < n and "-->" not in lines[i]:
                    i += 1
                i += 1
                continue
            if line in ("---", "***", "___"):
                flush_par()
                i += 1
                continue

            # 主正文第一处 "# 第1章" → 新分节
            if (not in_main) and line.startswith("# ") and line[2:].strip().startswith("第1章"):
                flush_par()
                in_main = True
                self.start_main_section()

            if line.startswith("# "):
                flush_par()
                self.add_heading(1, line[2:].strip())
                i += 1
                continue
            if line.startswith("## "):
                flush_par()
                self.add_heading(2, line[3:].strip())
                i += 1
                continue
            if line.startswith("### "):
                flush_par()
                self.add_heading(3, line[4:].strip())
                i += 1
                continue

            m = re.match(r"^!\[(?P<cap>[^\]]+)\]\(asset:(?P<key>[A-Za-z0-9_\-]+)\)\s*$", line)
            if m:
                flush_par()
                self.add_figure(m.group("cap"), m.group("key"))
                i += 1
                continue

            if re.match(r"^表\s*[0-9附一二三四五六七八九十]+[-–—][0-9]+\s*", line) and "|" not in line:
                flush_par()
                pending_caption = line
                i += 1
                continue

            if line.startswith("|"):
                flush_par()
                rows = []
                while i < n and lines[i].strip().startswith("|"):
                    row_line = lines[i].strip()
                    cells = [c.strip() for c in row_line.strip("|").split("|")]
                    if not all(re.fullmatch(r":?-{2,}:?", c.replace(" ", "")) or c == "" for c in cells):
                        if not all(re.fullmatch(r":?-{1,}:?", c) for c in cells if c):
                            rows.append(cells)
                    i += 1
                self.add_table(pending_caption, rows)
                pending_caption = None
                continue

            if line.startswith("- ") or line.startswith("* "):
                flush_par()
                self.add_body(line[2:].strip(), bullet=True)
                self.stats["chars"] += len(re.sub(r"\s+", "", line[2:]))
                i += 1
                continue

            # 普通正文（连续行合并为一段）
            if is_block_start(line):
                # 形如 "表x-x ..." 但未命中上面正则的，当作普通段落
                flush_par()
                text_buf.append(line)
                i += 1
                continue

            text_buf.append(line)
            i += 1
            # 如果下一行是空行或块起始，则本段结束
            if i < n and (not lines[i].strip() or is_block_start(lines[i])):
                flush_par()

        flush_par()

        doc = self.doc
        cp = doc.core_properties
        cp.title = "拾光集市校园二手闲置交易平台的设计与实现"
        cp.subject = "四川信息职业技术学院毕业设计说明书（论文）"
        cp.author = ""
        cp.comments = ""

        doc.save(self.out_path)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--input", default=os.path.join(HERE, "full-manuscript.md"))
    ap.add_argument("--output", default=os.path.join(PROJECT, "拾光集市-毕业设计说明书.docx"))
    args = ap.parse_args()

    if not os.path.exists(args.input):
        print("ERROR: manuscript not found:", args.input)
        sys.exit(1)

    b = Builder(args.input, args.output)
    b.build()
    print("saved:", args.output)
    print("stats:", b.stats)
    print("assets used:", b.used_assets)


if __name__ == "__main__":
    main()
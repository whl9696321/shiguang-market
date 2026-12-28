# -*- coding: utf-8 -*-
"""生成毕业设计说明书配图（Pillow 绘制，无需 matplotlib）。输出到 report-build/assets/。"""
import os
from PIL import Image, ImageDraw, ImageFont

ASSETS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "assets")
os.makedirs(ASSETS, exist_ok=True)

YAHEI = r"C:\Windows\Fonts\msyh.ttc"
YAHEI_B = r"C:\Windows\Fonts\msyhbd.ttc"


def F(size, bold=False):
    return ImageFont.truetype(YAHEI_B if bold else YAHEI, size)


def box(d, xy, fill, outline, width=3, r=14):
    d.rounded_rectangle(xy, radius=r, fill=fill, outline=outline, width=width)


def ctext(d, cx, y, text, font, fill="#1F1F1F", anchor="ma", spacing=6):
    d.multiline_text((cx, y), text, font=font, fill=fill, anchor=anchor, align="center", spacing=spacing)


def arrow(d, p1, p2, color="#2F5597", width=4, head=14, dashed=False):
    import math
    x1, y1 = p1
    x2, y2 = p2
    dx, dy = x2 - x1, y2 - y1
    L = math.hypot(dx, dy) or 1
    ux, uy = dx / L, dy / L
    # 线段到箭头底部
    ex, ey = x2 - ux * head, y2 - uy * head
    if dashed:
        seg = 14
        t = 0.0
        while t < L - head:
            a = (x1 + ux * t, y1 + uy * t)
            b = (x1 + ux * min(t + seg, L - head), y1 + uy * min(t + seg, L - head))
            d.line([a, b], fill=color, width=width)
            t += seg * 2
    else:
        d.line([(x1, y1), (ex, ey)], fill=color, width=width)
    # 箭头三角
    px, py = -uy, ux
    pts = [(x2, y2), (ex + px * head * 0.55, ey + py * head * 0.55), (ex - px * head * 0.55, ey - py * head * 0.55)]
    d.polygon(pts, fill=color)


def label(d, xy, text, font, anchor="lm", fg="#333333", bg="#FFFFFF", pad=5):
    bb = d.multiline_textbbox(xy, text, font=font, anchor=anchor, align="center")
    d.rounded_rectangle((bb[0] - pad, bb[1] - pad, bb[2] + pad, bb[3] + pad), radius=6, fill=bg)
    d.multiline_text(xy, text, font=font, fill=fg, anchor=anchor, align="center")


# ---------------------------------------------------------------- 图4-1 总体架构图
def fig_architecture():
    W, H = 1800, 1320
    img = Image.new("RGB", (W, H), "white")
    d = ImageDraw.Draw(img)
    BLUE, BLUE_L = "#2F5597", "#EAF1FB"
    GREEN, GREEN_L = "#548235", "#F1F6EC"
    ORANGE, ORANGE_L = "#C55A11", "#FBEFE6"
    GRAY, GRAY_L = "#595959", "#F2F2F2"

    # 顶部：用户浏览器
    box(d, (420, 26, 1380, 104), BLUE_L, BLUE)
    ctext(d, 900, 65, "用户浏览器（Chrome / Edge）：游客 · 买家 / 卖家", F(26, True), anchor="mm")
    arrow(d, (900, 104), (900, 168))
    label(d, (916, 136), "HTTP :4173", F(20), anchor="lm")

    # 前端表示层
    box(d, (60, 170, 1740, 410), "#FBFCFE", BLUE)
    d.text((900, 198), "前端表示层：Vue 3 单页应用（Vite 构建，preview 端口 4173）", font=F(27, True), fill=BLUE, anchor="mm")
    inner = [
        ("页面视图", "首页 · 逛市场 · 商品详情\n发布闲置 · 个人中心\n登录注册 · 数据看板"),
        ("路由与导航", "Vue Router 路由表\nNavBar 26 个图标\n404 兜底 · 滚动位置恢复"),
        ("状态与请求", "Pinia 用户状态\nAxios 实例 + JWT 注入\n/api 代理到 3000"),
        ("UI 与可视化", "Element Plus 组件\nECharts 按需引入\n骨架屏 · 局部降级"),
    ]
    x = 85
    for title, body in inner:
        box(d, (x, 240, x + 395, 388), BLUE_L, "#8FAADC", width=2, r=10)
        d.text((x + 197, 264), title, font=F(22, True), fill="#1F3864", anchor="mm")
        ctext(d, x + 197, 288, body, F(19), anchor="ma", spacing=6)
        x += 415

    arrow(d, (900, 410), (900, 468))
    label(d, (916, 438), "/api 代理 → 3000，/uploads 静态资源", F(20), anchor="lm")

    # 主后端业务层
    box(d, (60, 470, 1740, 762), "#FFFDF9", ORANGE)
    d.text((900, 500), "主后端业务层：Node.js + Express（端口 3000，唯一写库服务）", font=F(27, True), fill=ORANGE, anchor="mm")
    mods = [
        ("认证与鉴权", "注册 / 登录 / 资料\nbcryptjs 密码哈希\nJWT 签发与校验\n/api/auth/*"),
        ("商品与图片", "列表 / 详情 / 发布\nmulter：≤6 张、≤5MB\n删除保护返回 409\n/api/products/*"),
        ("收藏与留言", "收藏 toggle\n留言读写\n相似推荐聚合\nPython 失败 SQL 兜底"),
        ("订单事务", "条件更新防超卖\npending→completed\npending→cancelled\n/api/orders/*"),
        ("看板与健康", "看板数据聚合\n服务健康检查\n本地聚合兜底\n/api/dashboard/*\n/api/asm/* · /api/services/*"),
    ]
    x = 80
    for title, body in mods:
        box(d, (x, 548, x + 315, 740), ORANGE_L, "#F4B183", width=2, r=10)
        d.text((x + 157, 572), title, font=F(21, True), fill="#843C0C", anchor="mm")
        ctext(d, x + 157, 596, body, F(17), anchor="ma", spacing=7)
        x += 331

    # 三个异构服务
    sy1, sy2 = 842, 1012
    # Python
    box(d, (60, sy1, 620, sy2), GREEN_L, GREEN)
    d.text((340, sy1 + 26), "Python 服务（端口 8001）", font=F(23, True), fill=GREEN, anchor="mm")
    ctext(d, 340, sy1 + 48, "ThreadingHTTPServer + Pillow", F(18), anchor="ma")
    ctext(d, 340, sy1 + 76, "/health · /dominant-color · /recommend", F(17), anchor="ma")
    ctext(d, 340, sy1 + 102, "主色调提取（LRU 缓存）· 规则加权推荐\nrealpath 防穿越 · 扩展名白名单 · limit 1~12", F(16), anchor="ma", spacing=5)
    # Java
    box(d, (650, sy1, 1190, sy2), GREEN_L, GREEN)
    d.text((920, sy1 + 26), "Java 统计服务（端口 8002）", font=F(23, True), fill=GREEN, anchor="mm")
    ctext(d, 920, sy1 + 48, "JDK 27 HttpServer + sqlite-jdbc（只读）", F(18), anchor="ma")
    ctext(d, 920, sy1 + 76, "/health · /stats/overview · /stats/credit", F(17), anchor="ma")
    ctext(d, 920, sy1 + 102, "聚合 SQL 合并 · PreparedStatement · Locale.ROOT\n信用榜：周阿澈 114 / 林小满 110 / 余小鱼 102", F(16), anchor="ma", spacing=5)
    # 汇编
    box(d, (1220, sy1, 1740, sy2), GREEN_L, GREEN)
    d.text((1480, sy1 + 26), "x86-64 汇编模块（verify.exe）", font=F(23, True), fill=GREEN, anchor="mm")
    ctext(d, 1480, sy1 + 48, "GNU as Intel 语法 · Win64 ABI", F(18), anchor="ma")
    ctext(d, 1480, sy1 + 76, "verify_code：SG-XXXX · credit_score：0~150", F(17), anchor="ma")
    ctext(d, 1480, sy1 + 102, "基准：199 元 → SG-7869\ncredit 3/1/5 → 117 · 0/100/0 → 0 · 100/0/100 → 150", F(16), anchor="ma", spacing=5)

    # Node -> 三服务
    arrow(d, (340, 762), (340, 842))
    label(d, (352, 802), "HTTP 请求（失败 SQL 降级）", F(18), anchor="lm")
    arrow(d, (830, 762), (830, 842))
    label(d, (842, 802), "HTTP（失败本地兜底）", F(18), anchor="lm")
    arrow(d, (1480, 762), (1480, 842))
    label(d, (1468, 802), "子进程调用（5s 超时）", F(18), anchor="rm")

    # 数据库
    box(d, (60, 1064, 1740, 1190), GRAY_L, GRAY)
    d.text((900, 1094), "SQLite 数据库 market.db（9 张表）· 上传目录 backend/uploads · 13 个查询索引", font=F(23, True), fill="#262626", anchor="mm")
    ctext(d, 900, 1120, "users · categories · products · product_images · favorites · messages · orders · browse_logs · verify_logs", F(18), anchor="ma")
    ctext(d, 900, 1148, "Node 经 better-sqlite3 独占写入（WAL、foreign_keys=ON、busy_timeout=5000）；Python / Java 只读访问", F(18), anchor="ma")
    arrow(d, (340, sy2), (340, 1062), color=GREEN, width=3, dashed=True)
    label(d, (352, 1038), "只读", F(17), anchor="lm", fg=GREEN)
    arrow(d, (920, sy2), (920, 1062), color=GREEN, width=3, dashed=True)
    label(d, (932, 1038), "只读 JDBC", F(17), anchor="lm", fg=GREEN)

    # 运行支撑
    box(d, (60, 1218, 1740, 1286), "#F7F7F7", "#8C8C8C", width=2, r=10)
    d.text((900, 1252), "运行支撑：start-all.ps1 / stop-all.ps1 一键启停 · tests/run-all.ps1 自动化测试（API 41 项 · Python 11 项 · 汇编 5 项）",
           font=F(20), fill="#404040", anchor="mm")

    out = os.path.join(ASSETS, "fig-4-1-architecture.png")
    img.save(out)
    print("saved", out, img.size)


# ---------------------------------------------------------------- 图4-2 功能模块图
def fig_modules():
    W, H = 1800, 1150
    img = Image.new("RGB", (W, H), "white")
    d = ImageDraw.Draw(img)
    BLUE = "#2F5597"

    # 根节点
    box(d, (480, 22, 1320, 106), BLUE, BLUE)
    d.text((900, 64), "拾光集市校园二手闲置交易平台", font=F(32, True), fill="white", anchor="mm")

    cols = [(50, 455), (481, 886), (912, 1317), (1343, 1748)]  # 每列框的左右边界（宽 405）
    centers = [(a + b) // 2 for a, b in cols]

    # 总线
    d.line([(900, 106), (900, 152)], fill=BLUE, width=4)
    d.line([(centers[0], 152), (centers[-1], 152)], fill=BLUE, width=4)
    for c in centers:
        d.line([(c, 152), (c, 196)], fill=BLUE, width=4)
    # 第二排总线（从中间空隙下行）
    d.line([(900, 152), (900, 648)], fill=BLUE, width=4)
    d.line([(centers[0], 648), (centers[-1], 648)], fill=BLUE, width=4)
    for c in centers:
        d.line([(c, 648), (c, 692)], fill=BLUE, width=4)

    modules = [
        ("1  首页", ["Banner 轮播（3 张校园主题图）", "平台数据概览", "8 大分类入口", "热门好物 · 最新上架", "加载骨架屏与局部降级"]),
        ("2  逛市场", ["关键词防抖搜索（300ms）", "分类筛选 · 价格/热度排序", "分页浏览 · URL 参数同步", "竞态保护（丢弃过期响应）", "返回时恢复滚动位置"]),
        ("3  商品详情", ["多图轮播与缩略图切换", "主色调标签（Python 提取）", "价格校验码（SG-XXXX）", "收藏 · 留言 · 立即购买", "猜你喜欢（推荐 / SQL 兜底）"]),
        ("4  发布闲置", ["最多 6 张图 · 单张 ≤ 5MB", "分类 / 成色 / 价格 / 原价", "交易地点与商品描述", "防重提交 · 60s 超时", "失败保留表单 · 提取主色调"]),
        ("5  个人中心", ["我的发布（上/下架、删除）", "我买到的 / 我卖出的", "我的收藏", "资料编辑（昵称/校区/简介）"]),
        ("6  登录注册", ["账号注册（bcrypt 哈希）", "JWT 登录 · 状态持久化", "演示账号一键填入", "重定向白名单校验"]),
        ("7  数据看板", ["6 项核心指标卡", "近 7 日订单与成交额", "分类分布 · 价格区间", "卖家信用榜（Java 统计）", "ECharts 按需引入 · 自适应"]),
        ("8  服务支撑", ["服务健康检查", "推荐 / 统计自动降级", "校验码与信用分（汇编）", "统一错误与安全响应头"]),
    ]

    for idx, (title, bullets) in enumerate(modules):
        row = idx // 4
        col = idx % 4
        x1, x2 = cols[col]
        if row == 0:
            y1, y2 = 196, 610
        else:
            y1, y2 = 692, 1106
        box(d, (x1, y1, x2, y2), "#F7FAFE", BLUE, width=3, r=12)
        # 标题带
        d.rounded_rectangle((x1, y1, x2, y1 + 58), radius=12, fill=BLUE)
        d.rectangle((x1, y1 + 40, x2, y1 + 58), fill=BLUE)
        d.text(((x1 + x2) // 2, y1 + 29), title, font=F(24, True), fill="white", anchor="mm")
        # 条目
        yy = y1 + 82
        for b in bullets:
            d.ellipse((x1 + 20, yy + 9, x1 + 30, yy + 19), fill=BLUE)
            d.text((x1 + 42, yy), b, font=F(20), fill="#262626", anchor="la")
            yy += 40

    out = os.path.join(ASSETS, "fig-4-2-modules.png")
    img.save(out)
    print("saved", out, img.size)


# ---------------------------------------------------------------- 图4-3 数据库 E-R 图
def fig_er():
    W, H = 1800, 1260
    img = Image.new("RGB", (W, H), "white")
    d = ImageDraw.Draw(img)
    BLUE = "#2F5597"
    GRAY = "#7F7F7F"

    def entity(x1, y1, w, title, pk, fields, color=BLUE):
        lh = 22
        h = 40 + 22 + len(fields) * lh + 12
        box(d, (x1, y1, x1 + w, y1 + h), "#F7FAFE", color, width=3, r=10)
        d.rounded_rectangle((x1, y1, x1 + w, y1 + 40), radius=10, fill=color)
        d.rectangle((x1, y1 + 28, x1 + w, y1 + 40), fill=color)
        d.text((x1 + w // 2, y1 + 20), title, font=F(22, True), fill="white", anchor="mm")
        d.text((x1 + 16, y1 + 48), pk, font=F(17, True), fill="#833C0B", anchor="la")
        yy = y1 + 48 + 22
        for f in fields:
            d.text((x1 + 16, yy), f, font=F(17), fill="#262626", anchor="la")
            yy += lh
        return (x1, y1, x1 + w, y1 + h)

    # 实体
    u = entity(60, 80, 380, "users（用户）", "PK  id",
               ["username（唯一）", "password_hash", "nickname", "avatar", "campus", "bio", "created_at"])
    o = entity(700, 70, 360, "orders（订单）", "PK  id",
               ["FK  product_id", "FK  buyer_id", "FK  seller_id", "price", "status", "created_at", "updated_at"])
    c = entity(1330, 80, 390, "categories（分类）", "PK  id",
               ["name", "icon", "color", "sort"])
    p = entity(640, 480, 420, "products（商品）", "PK  id",
               ["FK  user_id（卖家）", "FK  category_id", "title / description", "price / original_price", "cond（成色）", "location（交易地点）", "theme_color（主色调）", "status（on_sale 等）", "views", "created_at"])
    fav = entity(60, 500, 380, "favorites（收藏）", "PK  (user_id, product_id)",
                 ["user_id", "product_id", "created_at"])
    pi = entity(1320, 420, 400, "product_images（商品图）", "PK  id",
                ["FK  product_id", "url", "sort"])
    msg = entity(1320, 700, 400, "messages（留言）", "PK  id",
                 ["FK  product_id", "FK  user_id", "content", "created_at"])
    bl = entity(60, 790, 380, "browse_logs（浏览记录）", "PK  id",
                ["FK  user_id", "FK  product_id", "created_at"])
    vl = entity(700, 960, 360, "verify_logs（校验日志）", "PK  id",
                ["price", "code", "created_at"])

    LINEC = "#404040"
    lf = F(17, True)

    # users 1:N products
    d.line([(430, 300), (560, 300), (560, 560), (640, 560)], fill=LINEC, width=3)
    label(d, (466, 330), "1 : N  user_id（卖家）", lf, anchor="lm", fg="#1F3864")
    # categories 1:N products
    d.line([(1330, 250), (1180, 250), (1180, 540), (1060, 540)], fill=LINEC, width=3)
    label(d, (1280, 296), "1 : N  category_id", lf, anchor="mm", fg="#1F3864")
    # products 1:N orders
    arrow(d, (900, 480), (900, 348), color=LINEC, width=3, dashed=False)
    label(d, (914, 420), "1 : N  product_id", lf, anchor="lm", fg="#1F3864")
    # users 1:N orders（买家）
    d.line([(430, 130), (700, 130)], fill=LINEC, width=3)
    label(d, (565, 110), "1 : N  buyer_id（买家）", lf, anchor="mm", fg="#1F3864")
    # users 1:N orders（卖家）
    d.line([(430, 180), (700, 300)], fill=LINEC, width=3)
    label(d, (506, 282), "1 : N  seller_id（卖家）", lf, anchor="mm", fg="#1F3864")
    # products 1:N product_images
    d.line([(1060, 590), (1320, 530)], fill=LINEC, width=3)
    label(d, (1176, 500), "1 : N  product_id", lf, anchor="mm", fg="#1F3864")
    # products 1:N messages
    d.line([(1060, 720), (1320, 760)], fill=LINEC, width=3)
    label(d, (1190, 712), "1 : N  product_id", lf, anchor="mm", fg="#1F3864")
    # users 1:N messages（外围绕行：右侧 1770 → 顶部 16）
    d.line([(1720, 730), (1772, 730), (1772, 16), (250, 16), (250, 80)], fill=LINEC, width=3)
    label(d, (940, 16), "1 : N  user_id（留言人）", lf, anchor="mm", fg="#1F3864")
    # users 1:N favorites
    d.line([(250, 308), (250, 500)], fill=LINEC, width=3)
    label(d, (262, 370), "1 : N\nuser_id", lf, anchor="lm", fg="#1F3864")
    # products 1:N favorites
    d.line([(640, 620), (440, 600)], fill=LINEC, width=3)
    label(d, (520, 640), "1 : N  product_id", lf, anchor="mm", fg="#1F3864")
    # users 1:N browse_logs（外围绕行）
    d.line([(60, 220), (24, 220), (24, 880), (60, 880)], fill=LINEC, width=3)
    label(d, (40, 700), "1 : N  user_id", lf, anchor="lm", fg="#1F3864")
    # products 1:N browse_logs
    d.line([(640, 730), (440, 820)], fill=LINEC, width=3)
    label(d, (545, 762), "1 : N  product_id", lf, anchor="mm", fg="#1F3864")
    # verify_logs 说明
    d.text((880, 1186), "verify_logs 为校验码调用日志表，独立记录 price / code / created_at，无外键关联", font=F(17), fill="#595959", anchor="mm")
    d.text((900, 1218), "注：图中 PK 为主键，FK 为外键；products.status 取值 on_sale / sold / off_shelf，orders.status 取值 pending / completed / cancelled", font=F(17), fill="#595959", anchor="mm")

    out = os.path.join(ASSETS, "fig-4-3-er.png")
    img.save(out)
    print("saved", out, img.size)


if __name__ == "__main__":
    fig_architecture()
    fig_modules()
    fig_er()
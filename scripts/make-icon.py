# -*- coding: utf-8 -*-
"""KK Go Aurora 图标生成：把用户提供的立绘 PNG 抠白底、圆角渐变底、导出多尺寸 ICO 与 Web 图标。
用法: python scripts/make-icon.py <src.png> [out_dir=icon]
"""
import sys, os
from PIL import Image, ImageDraw, ImageFilter

src = sys.argv[1]
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
out_dir = sys.argv[2] if len(sys.argv) > 2 else os.path.join(root, "icon")
web_dir = os.path.join(out_dir, "web")
os.makedirs(web_dir, exist_ok=True)

im = Image.open(src).convert("RGBA")
w, h = im.size

# 1) 抠白底：从四角 floodfill，把与画布边缘连通的白色变透明（保留人物内部的白色围裙/眼白）
px = im.load()
def is_bg(p):
    r, g, b, a = p
    return a > 0 and r >= 238 and g >= 238 and b >= 238 and (max(r,g,b) - min(r,g,b)) <= 16
seeds = [(0,0), (w-1,0), (0,h-1), (w-1,h-1), (w//2,0), (w//2,h-1), (0,h//2), (w-1,h//2)]
# 手动 BFS 比 PIL floodfill 更好控制阈值
from collections import deque
visited = set()
dq = deque()
for s in seeds:
    if is_bg(px[s]): dq.append(s); visited.add(s)
while dq:
    x, y = dq.popleft()
    px[x, y] = (255, 255, 255, 0)
    for nx, ny in ((x+1,y),(x-1,y),(x,y+1),(x,y-1)):
        if 0 <= nx < w and 0 <= ny < h and (nx,ny) not in visited and is_bg(px[nx,ny]):
            visited.add((nx,ny)); dq.append((nx,ny))
# 边缘去白晕：紧邻透明区域的近白像素降透明度
for _ in range(2):
    to_clear = []
    for y in range(1, h-1):
        for x in range(1, w-1):
            r,g,b,a = px[x,y]
            if a == 0: continue
            if min(r,g,b) > 226 and (max(r,g,b)-min(r,g,b)) < 22:
                for nx,ny in ((x+1,y),(x-1,y),(x,y+1),(x,y-1)):
                    if px[nx,ny][3] == 0:
                        to_clear.append((x,y)); break
    if not to_clear: break
    for x,y in to_clear: px[x,y] = (px[x,y][0], px[x,y][1], px[x,y][2], 0)

alpha = im.getchannel("A")
bbox = alpha.point(lambda v: 255 if v > 8 else 0).getbbox()
art = im.crop(bbox)
aw, ah = art.size

def rounded_mask(size, radius):
    m = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(m)
    d.rounded_rectangle((0, 0, size-1, size-1), radius=radius, fill=255)
    return m

def make_master(size=1024, margin_ratio=0.93, bg=True, radius_ratio=0.225):
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    if bg:
        # HyperOS 清爽天光底：上 #F2F8FF -> 下 #D9EBFF，带一圈高光
        grad = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        gp = grad.load()
        top = (242, 248, 255); bot = (217, 235, 255)
        for yy in range(size):
            t = yy / (size - 1)
            r = int(top[0] + (bot[0]-top[0]) * t)
            g = int(top[1] + (bot[1]-top[1]) * t)
            b = int(top[2] + (bot[2]-top[2]) * t)
            for xx in range(size):
                gp[xx, yy] = (r, g, b, 255)
        mask = rounded_mask(size, int(size * radius_ratio))
        canvas.paste(grad, (0, 0), mask)
        # 内描边高光
        d = ImageDraw.Draw(canvas)
        d.rounded_rectangle((6, 6, size-7, size-7), radius=int(size*radius_ratio), outline=(255, 255, 255, 220), width=max(2, size//160))
        # 底部一点晴空蓝光斑
        glow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        gd = ImageDraw.Draw(glow)
        gd.ellipse((-size*0.15, size*0.62, size*0.62, size*1.25), fill=(52, 130, 255, 44))
        gd.ellipse((size*0.45, -size*0.18, size*1.25, size*0.55), fill=(120, 190, 255, 42))
        glow = glow.filter(ImageFilter.GaussianBlur(size*0.06))
        canvas = Image.alpha_composite(canvas, Image.composite(glow, Image.new("RGBA", (size, size), (0,0,0,0)), mask))
    # 人物放入画布：高度占 margin_ratio，底部留 4%
    max_h = int(size * margin_ratio)
    max_w = int(size * margin_ratio)
    scale = min(max_w / aw, max_h / ah)
    nw, nh = int(aw * scale), int(ah * scale)
    art2 = art.resize((nw, nh), Image.LANCZOS)
    ox = (size - nw) // 2
    oy = size - nh - int(size * 0.035)
    if oy < 0: oy = 0
    canvas.alpha_composite(art2, (ox, oy))
    return canvas

master = make_master(1024)
master.save(os.path.join(out_dir, "kkgo-icon-1024.png"))

# ICO 多尺寸（用有底版，任务栏/桌面更清晰）
ico_sizes = [16, 24, 32, 48, 64, 128, 256]
master.save(os.path.join(out_dir, "whale.ico"), format="ICO", sizes=[(s, s) for s in ico_sizes])

for s in (64, 128, 192, 512):
    master.resize((s, s), Image.LANCZOS).save(os.path.join(web_dir, f"icon-{s}.png"))
master.resize((180, 180), Image.LANCZOS).save(os.path.join(web_dir, "apple-touch-icon.png"))
# maskable：四边多留白（内容缩到 80%）
m = make_master(512, margin_ratio=0.8, radius_ratio=0.5)
m.save(os.path.join(web_dir, "icon-maskable-512.png"))

# 小尺寸品牌徽标（用于 24-40px 的侧栏 / 原生标题栏）：裁到人物半身，任何尺寸都清晰可辨
def make_brand_mark(size=256):
    crop_h = int(ah * 0.68)
    crop_w = min(aw, int(crop_h * 1.12))
    left = (aw - crop_w) // 2
    bust = art.crop((left, 0, left + crop_w, crop_h))
    bg = Image.new("RGBA", (size, size), (235, 245, 255, 255))
    scale = min((size * 0.96) / bust.width, (size * 0.96) / bust.height)
    nw, nh = int(bust.width * scale), int(bust.height * scale)
    b2 = bust.resize((nw, nh), Image.LANCZOS)
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    mask = rounded_mask(size, int(size * 0.225))
    canvas.paste(bg, (0, 0), mask)
    canvas.alpha_composite(b2, ((size - nw) // 2, size - nh - max(1, size // 128)))
    return canvas

mark = make_brand_mark(256)
mark.save(os.path.join(out_dir, "brand-mark.png"))
mark.resize((128, 128), Image.LANCZOS).save(os.path.join(web_dir, "kkgo-mark.png"))
print("icon sources:", aw, ah, "->", ico_sizes, "done")
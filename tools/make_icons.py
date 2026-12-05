"""Draws the wobbly blue speech-bubble icon + splash art and writes all Android sizes.
Run:  python3 tools/make_icons.py      (needs: pip install pillow numpy)"""
import math, random, os
from PIL import Image, ImageDraw
BLUE = (31, 31, 209, 255)
RES = os.path.join(os.path.dirname(__file__), '..', 'android', 'app', 'src', 'main', 'res')
S = 1024          # master canvas (4x supersampled later)

def catmull(pts, n=14, closed=False):
    out = []
    P = pts + pts[:3] if closed else [pts[0]] + pts + [pts[-1]]
    rng = range(len(pts)) if closed else range(len(P) - 3)
    for i in rng:
        p0, p1, p2, p3 = P[i], P[i+1], P[i+2], P[i+3]
        for t in [k / n for k in range(n)]:
            t2, t3 = t*t, t*t*t
            out.append(tuple(0.5*((2*p1[j]) + (-p0[j]+p2[j])*t + (2*p0[j]-5*p1[j]+4*p2[j]-p3[j])*t2 + (-p0[j]+3*p1[j]-3*p2[j]+p3[j])*t3) for j in (0, 1)))
    if not closed: out.append(pts[-1])
    return out

def wob(pts, amt, rnd):
    return [(x + rnd.uniform(-amt, amt), y + rnd.uniform(-amt, amt)) for x, y in pts]

def bubble_points(cx, cy, w, h, rnd, wobble):
    """rounded rectangle outline with a tail at bottom-left, as control points (clockwise)"""
    x0, y0, x1, y1 = cx-w/2, cy-h/2, cx+w/2, cy+h/2
    r = h*0.32
    pts = []
    def arc(cx_, cy_, a0, a1, k=5):
        for i in range(k+1):
            a = math.radians(a0 + (a1-a0)*i/k); pts.append((cx_+r*math.cos(a), cy_+r*math.sin(a)))
    arc(x0+r, y0+r, 180, 270); arc(x1-r, y0+r, 270, 360); arc(x1-r, y1-r, 0, 90)
    # bottom edge toward the tail, tail, then back up the left side
    pts += [(x0+w*0.55, y1), (x0+w*0.34, y1), (x0+w*0.20, y1+h*0.30), (x0+w*0.17, y1-h*0.02)]
    arc(x0+r, y1-r, 135, 180, 3)
    return wob(pts, wobble, rnd)

def stroke(draw, pts, width, color):
    for (x, y) in pts:
        draw.ellipse([x-width/2, y-width/2, x+width/2, y+width/2], fill=color)
    for a, b in zip(pts, pts[1:]):
        draw.line([a, b], fill=color, width=int(width))

def squiggle(x0, x1, y, amp, rnd):
    n = 7; pts = [(x0 + (x1-x0)*i/n, y + (amp if i % 2 else -amp) + rnd.uniform(-6, 6)) for i in range(n+1)]
    return catmull(pts, 12)

def art(size, scale, fill_bg=None, color=BLUE, seed=7):
    """bubble art, `scale` = fraction of canvas the bubble spans (keep <=0.60 for adaptive safe zone)"""
    rnd = random.Random(seed)
    W = S
    im = Image.new('RGBA', (W, W), fill_bg or (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    bw, bh = W*scale, W*scale*0.78
    cx, cy = W/2, W/2 - bh*0.06
    outline = catmull(bubble_points(cx, cy, bw, bh, rnd, W*0.006), 12, closed=True)
    lw = W*0.045
    # white fill so the bubble reads on any background, then the wobbly outline drawn twice (hand-redrawn look)
    d.polygon(outline, fill=(255, 255, 255, 255) if fill_bg else None)
    stroke(d, outline, lw, color)
    rnd2 = random.Random(seed+1)
    redo = catmull(bubble_points(cx, cy, bw, bh, rnd2, W*0.005), 12, closed=True)
    stroke(d, redo, lw*0.45, color)
    # two squiggly "text" lines
    for yy, a, b in ((cy-bh*0.08, 0.26, 0.74), (cy+bh*0.14, 0.26, 0.58)):
        stroke(d, squiggle(cx-bw/2+bw*a, cx-bw/2+bw*b, yy, W*0.012, rnd), lw*0.7, color)
    return im.resize((size, size), Image.LANCZOS)

def save(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True); img.save(path)

DENS = {'mdpi': 1, 'hdpi': 1.5, 'xhdpi': 2, 'xxhdpi': 3, 'xxxhdpi': 4}
for name, k in DENS.items():
    d = os.path.join(RES, 'mipmap-' + name)
    # adaptive foreground: 108dp canvas, bubble inside the 66dp safe zone
    save(art(int(108*k), 0.52), os.path.join(d, 'ic_launcher_foreground.png'))
    # monochrome layer for themed icons (Android 13+)
    mono = art(int(108*k), 0.52, color=(0, 0, 0, 255))
    save(mono, os.path.join(d, 'ic_launcher_monochrome.png'))
    # legacy square + round icons (48dp), white background
    sq = Image.new('RGBA', (int(48*k),)*2, (255, 255, 255, 255))
    b = art(int(48*k), 0.74, fill_bg=None); sq.alpha_composite(b); save(sq, os.path.join(d, 'ic_launcher.png'))
    rd = Image.new('RGBA', sq.size, (0, 0, 0, 0)); m = Image.new('L', sq.size, 0)
    ImageDraw.Draw(m).ellipse([0, 0, sq.size[0]-1, sq.size[1]-1], fill=255); rd.paste(sq, (0, 0), m)
    save(rd, os.path.join(d, 'ic_launcher_round.png'))

# splash: 288dp icon area at xxxhdpi is 1152px; shrink so it sits inside the circle mask
save(art(960, 0.50), os.path.join(RES, 'drawable-nodpi', 'splash_icon.png'))
# legacy full-screen splash fallback (white with centered bubble) for every splash.png Capacitor generated
for root, _, files in os.walk(RES):
    if 'splash.png' in files:
        p = os.path.join(root, 'splash.png'); w, h = Image.open(p).size
        bg = Image.new('RGBA', (w, h), (255, 255, 255, 255)); s = int(min(w, h)*0.42)
        bg.alpha_composite(art(s, 0.92), ((w-s)//2, (h-s)//2)); bg.convert('RGB').save(p)
# store listing icon, handy for Play Console / README
save(art(512, 0.74, fill_bg=(255, 255, 255, 255)), os.path.join(os.path.dirname(__file__), 'icon-512.png'))
print('icons written')

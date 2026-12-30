"""Intro «Avanzado» de Athoox: el emblema modelado en 3D y descubierto por la luz. 1920x720, 30 fps, 18 s.

Uso: python make.py <ffmpeg> <salida.mp4> [--still t1,t2,... hoja.png]
     python make.py <ffmpeg> <salida.mp4> --part 0,270     solo esos fotogramas, para hacerlo por partes en paralelo
     python make.py <ffmpeg> <salida.mkv> --loop   el emblema en bucle del cuadro (10 s, 30 fps, 960x432 sin pérdidas)
Necesita numpy, pillow y moderngl.
"""
import subprocess, sys, os
import numpy as np, moderngl
from PIL import Image, ImageDraw, ImageFilter
FF, OUT = sys.argv[1:3]; HERE = os.path.dirname(os.path.abspath(__file__))
W, H, FPS, DUR, NS = 1920, 720, 30, 14.5, 48
T0, C1 = -2.1, -.05   # El reloj es el de la primera versión, de 12,6 s: lo añadido al principio va antes de cero (3,5 s en la 1.0.141; 2,1 desde la 1.0.142); de 4,45 a 10,35 s es la misma.
LOOP = "--loop" in sys.argv; T = 10.
if LOOP: DUR, NS = T, 32
def ss(a, b, x): u = np.clip((x - a) / (b - a), 0, 1); return float(u * u * (3 - 2 * u))
nrm = lambda v: np.asarray(v, float) / (np.linalg.norm(v) + 1e-12)

# ---- Malla: medio emblema por facetas (x>0) y su espejo. Unidades: base en y=0, vértice en y=8,92. ----
V = dict(A=(0, 8.92, .30), O=(6.9, 0, .10), P1=(0, 8.02, 1.05), P2=(0, 6.87, .60), P3=(1.10, 5.42, .60), P4=(1.95, 4.67, 1.05), P5=(4.0, 3.07, .85), P6=(5.144, 2.27, .22),
         E=(0, 6.32, 1.0), D=(3.50, .54, 1.0), Q1=(.0, 6.70, .80), Q2=(3.74, .56, .80), C=(3.28, .0, .1), Ei=(0, 5.62, .1), Ab=(0, 8.92, -.9), Ob=(6.9, 0, -.7), Cb=(3.28, 0, -.9), Eb=(0, 5.62, -.9))
FAC = [("A P1 P4 P5 P6", 0), ("P1 P2 P3 P4", 1), ("Q1 P2 P3 P4 P5 P6 O Q2", 2), ("E Q1 Q2 D", 1), ("Q2 O D", 1), ("D O C", 3), ("E D C Ei", 3), ("A P6 O Ob Ab", 0), ("Ei C Cb Eb", 3)]
def earclip(p):
    i = list(range(len(p))); out = []; cr = lambda a, b, c: (b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0])
    s = np.sign(sum(p[k][0]*p[(k+1) % len(p)][1]-p[(k+1) % len(p)][0]*p[k][1] for k in range(len(p))))
    while len(i) > 3:
        for k in range(len(i)):
            a, b, c = i[k-1], i[k], i[(k+1) % len(i)]
            if cr(p[a], p[b], p[c]) * s <= 1e-9: continue
            if any(all(cr(p[u], p[v], p[q]) * s >= -1e-9 for u, v in ((a, b), (b, c), (c, a))) for q in i if q not in (a, b, c)): continue
            out.append((a, b, c)); i.pop(k); break
        else: break
    return out + [tuple(i[:3])]
polys = []
for sx in (-1, 1):
    for names, m in FAC:
        q = np.array([V[k] for k in names.split()], float) * [sx, 1, 1]; polys.append((q, m))
piv = np.array([0, 3.95, .1]); T_, L_, R_, N_ = (0, 5.15, .1), (-1.32, 3.05, .1), (1.32, 3.05, .1), (0, 3.42, .1); Fz, Bz = (0, 3.95, .62), (0, 3.95, -.42)
for c_ in (Fz, Bz):
    for a_, b_ in ((T_, L_), (L_, N_), (N_, R_), (R_, T_)): polys.append((np.array([a_, b_, c_], float), 4))
info = []
for q, m in polys:
    n = np.zeros(3)
    for i in range(len(q)): n += np.cross(q[i], q[(i+1) % len(q)])
    n = nrm(n); c = q.mean(0)
    ref = c - piv if m == 4 else np.array([0, 0, 1.]) if abs(n[2]) > .25 else (np.array([np.sign(c[0]), .6, 0]) if c[0] * 1. and m == 0 else np.array([-np.sign(c[0]), -.4, 0]))
    if n @ ref < 0: n = -n
    if m == 2: n = nrm([np.sign(c[0]) * .10, .02, 1])
    info.append((q, m, n))
key = lambda a, b: tuple(sorted((tuple(np.round(a, 3)), tuple(np.round(b, 3)))))
adj = {}
for k, (q, m, n) in enumerate(info):
    for i in range(len(q)): adj.setdefault(key(q[i], q[(i+1) % len(q)]), []).append(k)
rows = []
for k, (q, m, n) in enumerate(info):
    ax = np.argsort(-np.abs(n))[1:]; tri = earclip(q[:, sorted(ax)])
    for tr in tri:
        P = q[list(tr)]; hs_, en, fl = [], [], []
        for i in range(3):
            a, b = P[(i+1) % 3], P[(i+2) % 3]; hs_.append(np.linalg.norm(np.cross(b-a, P[i]-a)) / np.linalg.norm(b-a)); ks = adj.get(key(a, b), []); o_ = [x for x in ks if x != k]
            fl.append(1. if ks else 0.); mid = (a+b)/2; out = nrm(np.cross(b-a, n)); out = out if out @ (mid - P[i]) > 0 else -out
            en.append(nrm(n + info[o_[0]][2]) if o_ else nrm(n + out * .8))
        for i in range(3):
            h = [0, 0, 0]; h[i] = hs_[i]; rows.append(np.concatenate([P[i], n, h, *en, fl, [m]]))
mesh = np.array(rows, "f4")

# Rótulo dibujado en vectorial, con un bisel suave.
K = 4; im, ix = Image.new("L", (W * K, H * K)), Image.new("L", (W * K, H * K)); d, dx = ImageDraw.Draw(im), ImageDraw.Draw(ix)
pg = lambda D, *p: D.polygon([(x * K, y * K) for x, y in p], fill=255); rc = lambda D, a, b, c, e: D.rectangle((a * K, b * K, c * K - 1, e * K - 1), fill=255)
pg(d, (511, 594), (577, 519), (592, 519), (658, 594), (640, 594), (584.5, 531), (529, 594))
rc(d, 688, 520, 777, 531); rc(d, 727, 520, 738, 594); rc(d, 834, 520, 845, 594); rc(d, 910, 520, 921, 594); rc(d, 834, 551, 921, 562)
for a in (988, 1143): d.rounded_rectangle((a * K, 520 * K, (a + 93) * K, 594 * K), 27 * K, fill=255); d.rounded_rectangle(((a + 11) * K, 531 * K, (a + 82) * K, 583 * K), 17 * K, fill=0)
pg(dx, (1282, 520), (1300, 520), (1399, 594), (1381, 594)); pg(dx, (1381, 520), (1399, 520), (1300, 594), (1282, 594))
lo = lambda i: np.asarray(i.resize((W, H), Image.LANCZOS), "f4") / 255
met, blu = lo(im), lo(ix); rim = np.maximum(met - lo(im.filter(ImageFilter.MinFilter(9))), blu - lo(ix.filter(ImageFilter.MinFilter(9))))
word = (np.stack([met, blu * (1 - met), rim], 2).clip(0, 1) * 255).astype(np.uint8)   # metal, azul y canto

ctx = moderngl.create_standalone_context(); rd = lambda n: open(os.path.join(HERE, n), encoding="utf-8").read()
VS = "#version 330\nin vec2 p; out vec2 q; void main(){ q=p; gl_Position=vec4(p,0,1); }"
pm = ctx.program(vertex_shader=rd("mesh.vert"), fragment_shader=rd("mesh.frag").replace("#version 330", "#version 330\n#define LOOP", 1) if LOOP else rd("mesh.frag")); pr = ctx.program(vertex_shader=rd("ray.vert"), fragment_shader=rd("ray.frag"))
pp = ctx.program(vertex_shader=VS, fragment_shader=rd("post.glsl")); pb = ctx.program(vertex_shader=VS, fragment_shader=rd("blur.glsl"))
vm = ctx.vertex_array(pm, [(ctx.buffer(mesh.tobytes()), "3f 3f 3f 3f 3f 3f 3f 1f", "p", "n", "h", "e0", "e1", "e2", "fl", "m")])
rb = ctx.buffer(reserve=60000 * 40); qb = ctx.buffer(np.array([-1, -1, 1, -1, -1, 1, 1, 1], "f4").tobytes())
vr = ctx.vertex_array(pr, [(qb, "2f", "v"), (rb, "3f 3f 3f 1f/i", "a", "b", "col", "w")])
fs = ctx.buffer(np.array([-1, -1, 3, -1, -1, 3], "f4").tobytes()); vp, vbk = ctx.vertex_array(pp, fs, "p"), ctx.vertex_array(pb, fs, "p")
def tex(w, h, dt="f2", n=4):
    x = ctx.texture((w, h), n, dtype=dt); x.filter = (moderngl.LINEAR, moderngl.LINEAR); x.repeat_x = x.repeat_y = False; return x
one = tex(W, H); f1 = ctx.framebuffer([one], ctx.depth_renderbuffer((W, H))); acc = tex(W, H, "f4"); fa = ctx.framebuffer([acc])
pc = ctx.program(vertex_shader=VS, fragment_shader="#version 330\nin vec2 q; out vec4 o; uniform sampler2D s; void main(){ o=vec4(min(texture(s,q*.5+.5).rgb,vec3(60.)),1.); }"); vc = ctx.vertex_array(pc, fs, "p")
SZ = [(960, 360), (480, 180), (240, 90), (120, 45)]; bl = [[(x := tex(*s), ctx.framebuffer([x])) for _ in "ab"] for s in SZ]
ldr = tex(W, H, "f1", 3); fl = ctx.framebuffer([ldr]); tw = tex(W, H, "f1", 3); tw.write(word.tobytes())
def put(p, **k):
    for a, b in k.items():
        if a in p: p[a].value = tuple(b) if isinstance(b, (np.ndarray, list)) else b

# ---- Guion ----
CUTS = [(T0, C1), (C1, 4.45), (4.45, 99)]
def slow(t): return 2.55 - (C1 - t)   # el primer plano, a su velocidad de siempre, pero ya empezado: medio segundo menos de negro
BEATS = ((4.85, .55), (5.45, .75), (5.95, .95)); HIT = 6.50; END = 9.30
def shot(t): return next((i for i, (a, b) in enumerate(CUTS) if a <= t < b), -1)
def breath(t): ph = (t - END) / 2.4; return (.5 + .5 * np.cos(2 * np.pi * ph + .35 * np.sin(2 * np.pi * ph))) * ss(7.4, 9.0, t)
def core(t):
    b = sum(A * (ss(p - .07, p, t) * np.exp(-max(t - p, 0) * 4.5) + .45 * ss(p + .14, p + .20, t) * np.exp(-max(t - p - .2, 0) * 5)) for p, A in BEATS)
    return b + .10 * ss(4.7, 6, t) + (ss(HIT - .40, HIT + .22, t) * (.42 + 1.15 * np.exp(-(max(t - HIT, 0)) * 2.4)) + .55 * breath(t) + 1.05 * ss(END - .06, END + .03, t) * np.exp(-max(t - END, 0) * 1.5) if t > HIT - .45 else 0)
def camera(t):
    k = shot(t)
    if k == 0:
        u = slow(t) / 2.6; tg = np.array([-4.3 + 2.7 * u, 3.3 + 3.3 * u, .7]); e = tg + [-3.4 + .9 * u, -.9, 6.2]; return e, tg, 2.5, .13
    if k == 1:
        # Empieza como siempre y, sin cortar, se acerca al cristal de la pata y sube por la hélice.
        s = t - C1; u = s / 1.9; w = sm5((s - .7) / 3.6); g = np.array([3.55 - .75 * u, 1.05 + 1.0 * u, .85]); o = np.array([2.7 - 1.2 * u, 1.3 - .5 * u, 6.0]); v = s / 4.5
        g = g * (1 - w) + np.array([3.55 - 1.15 * v, 2.35 + 1.25 * v, .8]) * w; o = o * (1 - w) + np.array([1.5 - .9 * v, .55 - .5 * v, 3.75]) * w; return g + o, g, 2.2, .13 - .085 * w
    # Del núcleo al emblema entero en un solo movimiento: la cámara retrocede sin cortes mientras el núcleo estalla de luz.
    u = min((t - 4.45) / 1.95, 1.6); tg = np.array([0, 3.95, .4]); o = np.array([1.6 - 1.2 * u, -.5 + .3 * u, 11.2 - 1.1 * u])
    w = pull(t); d2 = 34.4 + 1.6 * np.exp(-max(t - 7, 0) * .7) - .12 * breath(t) + 2.6 * ss(12.0, 14.6, t); y = d2 / 3 / 4.62
    d1 = np.linalg.norm(o); d = np.exp((1 - w) * np.log(d1) + w * np.log(d2)); dr = nrm(o / d1 * (1 - w) + np.array([0, 0, 1.]) * w); g = tg * (1 - w) + np.array([0, y, 0]) * w
    return g + dr * d, g, float(np.exp((1 - w) * np.log(2.45) + w * np.log(4.62))), .10 * (1 - w) + .02 * w
def sm5(x): x = float(np.clip(x, 0, 1)); return x ** 3 * (x * (6 * x - 15) + 10)
def pull(t): x = float(np.clip((t - 5.95) / 2.15, 0, 1)); return x ** 3 * (x * (6 * x - 15) + 10)
def aim(f, sx, eye, off, half, col, dist=14.):
    """Tira de luz colocada justo donde la cara f la refleja hacia la cámara; off la desplaza a lo largo y a lo ancho de la cara."""
    q, _, n = info[(0 if sx < 0 else len(FAC)) + f]; p = q.mean(0); d = nrm(p - eye); r = d - 2 * (d @ n) * n
    al = np.array([sx * 6.9, -8.92, 0.]) if f != 4 else np.array([sx * 3.4, -.56, 0]); al = nrm(al - r * (al @ r)); ac = np.cross(r, al) * sx
    return (p + r * dist + al * off[0] + ac * off[1], al * half[0], ac * half[1], np.asarray(col) * 1.)
def lights(t):
    """(centro, semieje largo, semieje corto, color). Cada foco es una tira de luz de estudio que se desliza."""
    L = []; k = shot(t); e, tg, _, _ = camera(t); WH, CU, RB, BL = np.array([1., .95, .9]), np.array([1., .50, .24]), np.array([1., .03, .07]), np.array([.10, .38, 1.])
    if k == 0:
        t = slow(t); u = ss(.25, 2.5, t); i = ss(.5, 1.0, t) * (1 - ss(2.25, 2.55, t))
        L += [aim(0, -1, e, (-7 + 13 * u, 1.5 - 3 * u), (3.2, 1.5), WH * 2.6 * i), aim(0, -1, e, (4 - 6 * u, 6.5), (9, 1.6), BL * .9 * i), aim(0, -1, e, (0, -7.), (9, .5), RB * 1.6 * i), aim(1, -1, e, (6 - 11 * u, 0), (3.0, 1.0), WH * 1.15 * i), aim(3, -1, e, (-9 + 16 * u, 0), (3., 1.), CU * 1.5 * i)]
    elif k == 1:
        s = t - C1; u = ss(-.05, 1.85, s); i = ss(.03, .45, s) * (1 - ss(4.1, 4.45, t)); u2 = ss(1.5, 4.5, s); b = 1 - .55 * ss(1.4, 2.6, s)
        # Segunda pasada, más lenta y pegada: la luz vuelve por el cristal y enseña el ADN dentro de cada célula.
        L += [aim(2, 1, e, (-9 + 15 * u2, .4), (2.4, 3.), WH * 1.35 * i * ss(1.5, 2.3, s)), aim(3, 1, e, (-8 + 13 * u2, 0), (3., 1.), CU * 1.3 * i * ss(1.6, 2.4, s))]; i0, i = i, i * b
        L += [aim(3, 1, e, (9 - 17 * u, 0), (3.2, 1.1), WH * 1.5 * i), aim(4, 1, e, (-8 + 14 * u, 0), (3., 1.2), (WH * .6 + CU * .6) * 1.6 * i), aim(0, 1, e, (8 - 12 * u, 0), (4.5, 1.8), (WH * .7 + BL * .5) * 1.8 * i), aim(5, 1, e, (3 - 6 * u, 0), (2.5, .9), RB * 2.6 * i), aim(2, 1, e, (10 - 18 * u, 1.), (2.2, 3.), WH * 1.5 * i0), aim(0, 1, e, (0, 6.), (9, .5), RB * 1.2 * i)]
    elif k == 2:
        c = core(t) * .5; z = 1 - ss(HIT - .1, HIT + 1.1, t); L2 = [aim(0, -1, e, (5, 3.2), (5, .9), BL * .5 * (.3 + c)), aim(0, 1, e, (5, 3.2), (5, .9), RB * .5 * (.3 + c)), aim(1, -1, e, (0, 1.6), (3, .5), CU * .8 * (.3 + c)), aim(1, 1, e, (0, 1.6), (3, .5), CU * .8 * (.3 + c))]
        L += [(*l[:3], l[3] * z) for l in L2 if z > .001]
        if t < HIT - .45: return L
        q = t - HIT; f = ss(HIT - .45, HIT + .30, t) * np.exp(-max(q - .30, 0) * 2.0); st = ss(HIT + .3, HIT + 2.2, t); b = breath(t); u = ss(HIT + .1, HIT + 1.7, t); s2 = ss(END - .05, END + 1.2, t); e0 = np.array([0, 2.5, 34.4])
        # Luz fija: una ventana suave por cara; se mueve apenas con la respiración para que el metal no quede quieto.
        a = 1.2 * np.sin(t * .55); base = .85 * st + 1.15 * f
        L += [aim(0, -1, e0, (-3.5 + a, .4), (3.0, 1.5), (WH * 2.7 + BL * .5) * base, 22), aim(0, 1, e0, (-1.0 - a, -.4), (3.4, 1.4), (WH * 2.3 + CU * .3) * base, 22),
              aim(1, -1, e0, (-1.5 - a, 0), (2.6, 1.0), WH * 1.25 * base, 22), aim(1, 1, e0, (2.4 + a, 0), (2.2, .9), WH * .8 * base, 22), aim(4, 1, e0, (1 + a, 0), (3., 1.), WH * 1.0 * base, 22), aim(2, 1 if np.sin(t * .55) > 9 else -1, e0, (5.5 + a, -.5), (1.6, 2.2), (CU * .5 + WH * .15) * base, 22),
              aim(5, -1, e0, (-3.2, 0), (1.6, .7), RB * 1.2 * base, 22), aim(5, 1, e0, (-3.2, 0), (1.6, .7), RB * 1.2 * base, 22), aim(3, -1, e0, (7 + 2 * a, 0), (3.6, 1.0), WH * (1.0 + .3 * b) * base, 22)]
        o = -14 + 30 * u if t < END - .3 else 16 - 32 * s2; g = (ss(HIT + .05, HIT + .4, t) * (1 - ss(HIT + 1.4, HIT + 1.75, t))) if t < END - .3 else ss(END - .05, END + .2, t) * (1 - ss(END + .95, END + 1.25, t))
        L += [aim(0, -1 if t < END - .3 else 1, e0, (o, 0), (1.5, 5.), WH * 2.6 * g, 22)]
    return L

# Rayos finos de esfera de plasma: del cristal a la cara interior del emblema, ondulan y saltan de sitio.
RG = np.random.default_rng(5); PH = RG.uniform(0, 6.283, (24, 6, 3)); FRQ = RG.uniform(.7, 1.4, (24, 6, 3))
def rays(t, en):
    out, cont = [], []; NR = 5 if LOOP else 8; tg = t
    if en < .004: return np.zeros((0, 10), "f4"), cont
    s = np.linspace(0, 1, 56); env_ = np.sin(np.pi * s) ** .8
    for i in range(NR):
        per = 1.15 + .13 * i
        if LOOP: per = T / (8, 7, 6, 5, 6, 5, 7, 8)[i]
        c = tg / per + i * .37; n = int(np.floor(c)); f = c - n
        if LOOP: n %= round(T / per); t = f * per + 3. * n   # tiempo propio de cada rayo: nace y muere apagado, así el empalme no se ve
        r = np.random.default_rng(i * 977 + n); life = ss(0, .10, f) * (1 - ss(.62, .98, f)) * (.55 + .45 * r.random())
        sd = -1 if (i + n) % 2 else 1; q = np.clip(r.uniform(.04, .95) + .05 * np.sin(t * 1.3 + i), 0, 1); E_, D_ = np.array([0, 6.25, 1.03]), np.array([3.46, .56, 1.03]); B = (E_ + (D_ - E_) * q) * [sd, 1, 1]
        st = piv + nrm(B - piv + [0, 0, .5]) * [.55, .45, .35]
        def path(a, b, j, amp):
            w = sum(np.sin(s[:, None] * (3.2 * 1.75 ** k) * FRQ[j, k] + PH[j, k] + n * 1.7 + t * (1.5 + 1.1 * k) * FRQ[j, k]) / 1.95 ** k for k in range(5)); return a + (b - a) * s[:, None] + w * [.6, .6, .8] * (env_ * amp * np.linalg.norm(b - a))[:, None]
        P = path(st, B, i % 12, .10); lit = en * life * (.85 + .15 * np.sin(t * 23 + i * 2)); col = np.array([.10, .42, 1.])[None] * (1 - s[:, None] ** 3 * .6) + np.array([.95, .30, .22])[None] * (s[:, None] ** 4 * .5) + np.array([.35, .4, .4]) * .5
        def dot(p, li, w): out.append(np.array([[*p, *p, *(np.array([.55, .80, 1.]) * li), -w]]))
        def add(P, li, w): out.append(np.hstack([P[:-1], P[1:], (col * li)[:-1], np.full((len(P) - 1, 1), w)]))
        add(P, lit * 3.4 * (.55 + .45 * (1 - s[:, None])) * (.8 + .5 * s[:, None] ** 6), .0055); dot(B, lit * 3.2, .032); dot(B, lit * .25, .13); cont.append((B, np.array([.16, .42, 1.]) * lit * 1.1))
        if r.random() < .45:
            j0 = 24 + int(r.integers(0, 12)); B2 = (E_ + (D_ - E_) * np.clip(q + r.choice([-1, 1]) * r.uniform(.07, .16), 0, 1)) * [sd, 1, 1]; add(path(P[j0], B2, i % 12 + 12, .09), lit * 1.6 * (1 - .5 * s[:, None]), .004); dot(B2, lit * 3.0, .030); cont.append((B2, np.array([.16, .42, 1.]) * lit * .3))
    return np.vstack(out).astype("f4"), cont

# Última energía: con la respiración final, dos hilos salen del núcleo, recorren el borde de la A por dentro (cobre) y por fuera
# (azul), se juntan en los pies y se van por el horizonte mientras todo se apaga.
G0, G1, GF = 11.40, 13.00, 12.95
def poly(p, n=170):
    p = np.asarray(p, float); d = np.r_[0, np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))]; q = np.linspace(0, d[-1], n); return np.stack([np.interp(q, d, p[:, k]) for k in range(3)], 1)
EDGE = [(poly([(0, 5.1, .35), (0, 6.22, 1.08), (3.50, .56, 1.08), (6.9, .03, .22)]), np.array([1., .46, .20])), (poly([(0, 5.1, .35), (0, 6.3, 1.08), (0, 8.02, 1.12), (0, 8.92, .38), (6.9, .03, .20)]), np.array([.10, .42, 1.]))]
def trace(t):
    out, cont = [], []; lv = ss(G0, G0 + .25, t) * (1 - ss(G1 + .05, G1 + .55, t))
    if lv < .004 or LOOP: return np.zeros((0, 10), "f4"), cont
    x = (t - G0) / (G1 - G0); h = float(np.clip(x, 0, 1)) ** 1.35 * 1.0; u = np.linspace(0, 1, 170)
    for j, (P0, c0) in enumerate(EDGE):
        for sd in (-1, 1):
            for m, (am, li, wd) in enumerate(((.045, 1., .0052), (.10, .30, .0036))):
                w = sum(np.sin(u[:, None] * (21 * 1.8 ** k) * FRQ[j * 4 + m * 2 + (sd > 0), k] + PH[j * 4 + m * 2 + (sd > 0), k] + t * (5 + 4 * k)) / 1.7 ** k for k in range(4))
                P = (P0 + w * [1, 1, .15] * am * np.minimum(1, np.minimum(u, 1 - u) * 14)[:, None]) * [sd, 1, 1]
                r = h - u; I = np.where(r > 0, np.exp(-np.maximum(r, 0) / .20), 0) * np.clip(r / .012, 0, 1) * lv * li * (.85 + .15 * np.sin(t * 23 + j * 2 + sd))
                hot = np.exp(-np.maximum(r, 0) / .03)[:, None]; col = c0 * (1 - .55 * hot) + np.array([.75, .88, 1.]) * .55 * hot + .06
                k_ = I[:-1] > .004; out.append(np.hstack([P[:-1], P[1:], (col * I[:, None] * 4.6)[:-1], np.full((len(P) - 1, 1), wd)])[k_])
                if m == 0:
                    q = np.array([np.interp(h, u, P[:, k]) for k in range(3)]); bl_ = lv * (1 - ss(.96, 1., h))
                    out.append(np.array([[*q, *q, *(np.array([.55, .80, 1.]) * bl_ * 2.4), -.026], [*q, *q, *(c0 * bl_ * .30), -.12]])); cont.append((q, c0 * lv * .42)); q2 = np.array([np.interp(max(h - .09, 0), u, P[:, k]) for k in range(3)]); cont.append((q2, c0 * lv * .16))
    return np.vstack(out).astype("f4"), cont
def horizon(t):   # los dos destellos que se alejan por la línea del suelo: distancia al centro en px y brillo
    x = float(np.clip((t - GF) / 1.25, 0, 1)); return 333 + 760 * (1 - (1 - x) ** 1.8), .42 * ss(GF - .10, GF + .10, t) * (1 - ss(GF + .05, GF + 1.05, t))

if LOOP:   # Emblema en reposo: sin cámara ni golpes, solo respira. Todo se repite exactamente cada T segundos.
    CUTS = [(-9, -8), (-8, -7), (-7, 99)]; lights0, lap = lights, lambda a, b, t: ss(a, b, t % T)
    def breath(t): return .5 - .5 * np.cos(4 * np.pi * t / T)
    def core(t): return .46 + .26 * breath(t)
    def camera(t): return np.array([0, 34.4 / 3 / 4.62, 34.4]), np.array([0, 34.4 / 3 / 4.62, 0]), 4.62, .02
    def lights(t):
        WH, CU, RB, BL = np.array([1., .95, .9]), np.array([1., .50, .24]), np.array([1., .03, .07]), np.array([.10, .38, 1.]); e0 = np.array([0, 2.5, 34.4]); b = breath(t); a = 1.3 * np.sin(2 * np.pi * t / T); z = .80
        L = [aim(0, -1, e0, (-3.5 + a, .4), (3.0, 1.5), (WH * 2.7 + BL * .5) * z, 22), aim(0, 1, e0, (-1.0 - a, -.4), (3.4, 1.4), (WH * 2.3 + CU * .3) * z, 22),
             aim(1, -1, e0, (-1.5 - a, 0), (2.6, 1.0), WH * 1.25 * z, 22), aim(1, 1, e0, (2.4 + a, 0), (2.2, .9), WH * .8 * z, 22), aim(4, 1, e0, (1 + a, 0), (3., 1.), WH * z, 22), aim(2, -1, e0, (5.5 + a, -.5), (1.6, 2.2), (CU * .5 + WH * .15) * z, 22),
             aim(5, -1, e0, (-3.2, 0), (1.6, .7), RB * 1.2 * z, 22), aim(5, 1, e0, (-3.2, 0), (1.6, .7), RB * 1.2 * z, 22), aim(3, -1, e0, (7 + 2 * a, 0), (3.6, 1.0), WH * (1.0 + .3 * b) * z, 22)]
        for sd, t0 in ((-1, 1.6), (1, 6.6)):   # un reflejo lento por cada lado, uno en cada mitad del bucle
            u = lap(t0, t0 + 2.6, t); g = lap(t0, t0 + .5, t) * (1 - lap(t0 + 2.0, t0 + 2.6, t)); L += [aim(0, sd, e0, (-14 + 30 * u, 0), (1.5, 5.), WH * 1.5 * g, 22)]
        return L

hal = lambda i, b: (lambda f: f(f, i))(lambda f, n: 0 if n == 0 else (n % b) / b + f(f, n // b) / b)
def frame(t):
    fa.use(); fa.clear(); k = shot(min(t, DUR)); n = 0
    if k >= 0:
        cr = core(t); en = cr * (.62 if LOOP else .8 * ss(4.75, 5.0, t)); R, cont = rays(t, en); R2, c2 = trace(t); R = np.vstack([R, R2]); cont = cont + c2
        if len(R): rb.write(R.tobytes())
        cont = sorted(cont, key=lambda c: -c[1].sum())[:9]; cp = [tuple(piv + [0, 0, .5])] + [tuple(c[0] + [0, 0, .25]) for c in cont]; cc = [tuple(np.array([.05, .30, 1.]) * cr * 2.0)] + [tuple(c[1]) for c in cont]
        cp += [(0., 0., 0.)] * (10 - len(cp)); cc += [(0., 0., 0.)] * (10 - len(cc)); put(pm, Cp=cp, Cc=cc, core=cr, hexl=min(cr, 1.6) , gen=.52 + .20 * breath(t) if LOOP else .16 + .20 * ss(1.0, 3.2, t - C1) if k == 1 else 0. if k == 0 else min(.10 + core(t) * .55, .85) if t < HIT else .50 + .22 * breath(t) + .35 * float(np.exp(-(t - HIT) * 1.5)), amb=.010 if LOOP else .004 + .006 * ss(HIT, HIT + 1, t), piv=piv)
        a = .42 * np.sin(2 * np.pi * t / T if LOOP else (t - 6) * .62); c_, s_ = np.cos(a), np.sin(a); pm["rot"].write(np.array([c_, 0, -s_, 0, 1, 0, s_, 0, c_], "f4").tobytes())
        for i in range(NS):
            ts = t + (hal(i + 1, 5) - .5) * .5 / FPS; ts = min(max(ts, CUTS[k][0]), CUTS[k][1] - 1e-4); e, tg, foc, ap = camera(ts); fw = nrm(tg - e); rg = nrm(np.cross(fw, [0, 1, 0])); up = np.cross(rg, fw)
            r, th = np.sqrt(hal(i + 1, 2)) * ap, 2 * np.pi * hal(i + 1, 3); cam = dict(eye=e, fwd=fw, rgt=rg, up=up, foc=foc, focus=float(np.linalg.norm(tg - e)), lens=(r * np.cos(th), r * np.sin(th)), aa=((hal(i + 1, 7) - .5) * 2 / W * 1.2, (hal(i + 1, 11) - .5) * 2 / H * 1.2))
            L = lights(ts); g = lambda j: [tuple(map(float, l[j])) for l in L] + [(0., 0., 1.)] * (16 - len(L)); put(pm, **cam, t=ts, rnd=hal(i + 1, 13), k1=(i * .7548777) % 1, k2=(i * .5698403) % 1, nl=len(L), Lp=g(0), Lu=g(1), Lv=g(2), Lc=g(3)); put(pr, **cam)
            f1.use(); f1.clear(depth=1.); 
            for mir in (1., 0.):
                me = e * [1, -1, 1] if mir else e; pm["mir"].value = mir; put(pr, mir=mir); ctx.enable(moderngl.DEPTH_TEST); ctx.disable(moderngl.BLEND)
                # El reflejo se sombrea con la cámara al otro lado del espejo.
                pm["eye"].value = tuple(e); put(pm, eyeS=me); vm.render(moderngl.TRIANGLES)
                if len(R): ctx.enable(moderngl.BLEND); ctx.blend_func = moderngl.ONE, moderngl.ONE; f1.depth_mask = False; vr.render(moderngl.TRIANGLE_STRIP, instances=len(R)); f1.depth_mask = True
            ctx.disable(moderngl.DEPTH_TEST); ctx.enable(moderngl.BLEND); ctx.blend_func = moderngl.ONE, moderngl.ONE; fa.use(); one.use(0); vc.render(); n += 1
    ctx.disable(moderngl.DEPTH_TEST | moderngl.BLEND); src = acc; n = max(n, 1)
    for (w, h), ((ta, fa_), (tb, fb_)) in zip(SZ, bl):
        for s_, f_, d_, th_ in ((src, fa_, (1.3 / w, 0), .9 * n if src is acc else 0.), (ta, fb_, (0, 1.3 / h), 0.)): f_.use(); s_.use(0); put(pb, d=d_, thr=th_); vbk.render()
        src = tb
    fl.use(); acc.use(0); [b[1][0].use(i + 1) for i, b in enumerate(bl)]; tw.use(5); br = breath(t)
    if LOOP: put(pp, acc=0, b0=1, b1=2, b2=3, b3=4, word=5, n=float(n), t=t, off=0., wt=-9., sheen=0., sweep=0., glow=.55 + .25 * br, flash=0.); vp.render()
    else: put(pp, acc=0, b0=1, b1=2, b2=3, b3=4, word=5, n=float(n), t=t, fade=1., off=float(np.clip((t - 12.05) / 2.3, 0, 1)), hz=horizon(t), wt=t - END, sheen=float(300 + 1500 * ss(HIT + 1.2, HIT + 2.7, t) if t < END - .2 else 1700 - 1500 * ss(END, END + 1.3, t)), sweep=ss(7.55, 8.9, t) if t > 7.55 else 0., wfade=1., bloom=1., glow=ss(HIT + 1.0, HIT + 2.4, t) * (.8 + .5 * br), flash=float(.10 * ss(HIT - .3, HIT + .2, t) * np.exp(-max(t - HIT - .2, 0) * 3) + .24 * ss(END - .03, END + .02, t) * np.exp(-max(t - END, 0) * 4))); vp.render()
    return np.frombuffer(fl.read(components=3, alignment=1), np.uint8).reshape(H, W, 3)[::-1]
if "--still" in sys.argv:
    i = sys.argv.index("--still"); ts = [float(x) for x in sys.argv[i + 1].split(",")]; ims = [Image.fromarray(frame(x)) for x in ts]
    if len(ts) > 2: ims = [x.resize((960, 360), Image.LANCZOS) for x in ims]
    c = 1 if len(ts) <= 2 else 2; w, h = ims[0].size; sh = Image.new("RGB", (w * c, h * ((len(ims) + c - 1) // c)))
    [sh.paste(x, (w * (j % c), h * (j // c))) for j, x in enumerate(ims)]; sh.save(sys.argv[i + 2]); sys.exit()
if LOOP:   # Solo el centro del cuadro, a un píxel por píxel en la radio (960 de ancho por 424 de alto, más 4 de margen arriba y abajo): núcleo en el centro del anillo (RING_Y) y bordes a negro.
    x = np.clip((593 - np.abs(np.arange(W) - 960.)) / 250, 0, 1); y = np.clip((547 - np.arange(H)) / 56, 0, 1); mask = ((x * x * (3 - 2 * x))[None] * (y * y * (3 - 2 * y))[:, None])[..., None].astype("f4")
    enc = subprocess.Popen([FF, "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", "30", "-i", "-", "-vf", "scale=1554:582:flags=lanczos,crop=960:432:297:11", "-c:v", "libx264rgb", "-preset", "ultrafast", "-qp", "0", OUT], stdin=subprocess.PIPE)
    for i in range(int(T * 30)): enc.stdin.write((frame(i / 30) * mask + .5).astype(np.uint8).tobytes())
    enc.stdin.close(); enc.wait(); sys.exit()
enc = subprocess.Popen([FF, "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-", "-c:v", "libx264", "-preset", "veryfast", "-crf", "8", "-pix_fmt", "yuv444p", OUT], stdin=subprocess.PIPE)
A0, A1 = (int(x) for x in sys.argv[sys.argv.index("--part") + 1].split(",")) if "--part" in sys.argv else (0, int(round((DUR - T0) * FPS)))   # trozos, para hacerlo en paralelo
for i in range(A0, A1): enc.stdin.write(frame((i + round(T0 * FPS)) / FPS).tobytes())
enc.stdin.close(); enc.wait()

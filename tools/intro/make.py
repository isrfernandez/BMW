"""Genera athoox_intro_adv.mp4 (1920x720, 30 fps, 11,6 s) a partir de la música y del emblema en bucle.

Uso: python make.py <ffmpeg> <emblema_60fps.mp4> <intro_anterior.mp4> <salida.mp4> [--still t1,t2,... hoja.png]
Necesita numpy, pillow, scipy y moderngl.
"""
import subprocess, sys, os
import numpy as np, moderngl
from PIL import Image
FF, LOOP, OLD, OUT = sys.argv[1:5]
HERE = os.path.dirname(os.path.abspath(__file__))
W, H, FPS, DUR, SUB = 1920, 720, 30, 11.6, 5
BOOM = 5.90
ss = lambda a, b, x: float(np.clip((x - a) / (b - a), 0, 1) ** 2 * (3 - 2 * np.clip((x - a) / (b - a), 0, 1)))
# Velocidad (m/s ficticios) y posición de la cámara.
T = np.arange(0, 12, .001)
V = np.interp(T, [0, .6, 1.2, 2.0, 2.75, 3.65, 4.6, 5.5, 5.9, 12], [1.2, 2.5, 6, 11, 16, 24, 38, 62, 70, 70])
Z = np.cumsum(V) * .001
z = lambda t: float(np.interp(t, T, Z)); v = lambda t: float(np.interp(t, T, V))
# Cada arco se cruza en un golpe de la música.
GATES = [z(t) for t in (1.17, 1.62, 2.03, 2.4, 2.75, 3.2, 3.65, 3.95, 4.25, 4.5, 4.75, 4.97, 5.17, 5.35, 5.5, 5.63)]

def raw(src, *a):
    b = subprocess.run([FF, "-v", "error", *a, "-i", src, "-r", "30", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"], capture_output=True, check=True).stdout
    return np.frombuffer(b, np.uint8).reshape(-1, H, W, 3)
emb = raw(LOOP)
word = subprocess.run([FF, "-v", "error", "-ss", "8", "-i", OLD, "-frames:v", "1", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"], capture_output=True, check=True).stdout
word = np.frombuffer(word, np.uint8).reshape(H, W, 3).copy()
m = np.zeros((H, W, 1), bool); m[506:604, 500:1412] = True; m[:, 926:984] = False; m[593:, 670:1270] = False   # solo las letras, sin el haz del centro
word = np.where(m & (word.max(2, keepdims=True) > 34), word, 0).astype(np.uint8)

ctx = moderngl.create_standalone_context()
VS = "#version 330\nin vec2 p; out vec2 q; void main(){ q=p; gl_Position=vec4(p,0,1); }"
rd = lambda n: open(os.path.join(HERE, n), encoding="utf-8").read()
main, post, blur = (ctx.program(vertex_shader=VS, fragment_shader=rd(n)) for n in ("intro.glsl", "post.glsl", "blur.glsl"))
vb = ctx.buffer(np.array([-1, -1, 3, -1, -1, 3], "f4").tobytes())
va = {p: ctx.vertex_array(p, vb, "p") for p in (main, post, blur)}
def tex(w, h, dt="f2", n=4):
    x = ctx.texture((w, h), n, dtype=dt); x.filter = (moderngl.LINEAR, moderngl.LINEAR); x.repeat_x = x.repeat_y = False; return x
hdr = tex(W, H); fh = ctx.framebuffer([hdr])
sizes = [(960, 360), (480, 180), (240, 90)]
bl = [[(x := tex(*s), ctx.framebuffer([x])) for _ in "ab"] for s in sizes]
ldr = tex(W, H, "f1", 3); fl = ctx.framebuffer([ldr])
te, tw = tex(W, H, "f1", 3), tex(W, H, "f1", 3); tw.write(word.tobytes())
def put(p, k, val):
    if k in p: p[k].value = val

def state(t):
    tun = ss(.15, 1.1, t) * (t < BOOM); hero = float(t >= BOOM)
    d = float(np.clip((t - 9.85) / 1.35, 0, 1)); a = max(t - BOOM, 0)
    grow = .18 + .78 * (1 - np.exp(-a * 5.5)) + .045 * ss(BOOM, 9.9, t)
    return dict(t=t, camZ=z(t) if t < BOOM else z(BOOM) + .25 * a, speed=v(t), foc=1.35 - .75 * ss(2.4, 5.6, t) if t < BOOM else 1.15,
                roll=(.10 * np.sin(t * 1.3) * ss(1.5, 3, t) + .22 * ss(4.4, 5.6, t) * np.sin((t - 4.4) * 2.2)) if t < BOOM else 0.,
                horizon=0.06 if t < BOOM else -120 / 360, curve=.0042 * ss(1.2, 2.2, t) * (1 - .6 * ss(4.2, 5.4, t)),
                tunnel=float(tun), hero=hero, flash=float(np.exp(-a * 7.5)) * hero, emScale=float(grow * np.exp(3.1 * d ** 2.2)),
                emAlpha=hero * ss(0, .10, a), sweep=ss(6.75, 7.75, t), dive=ss(.35, 1., d), suck=ss(5.62, 5.88, t) * (t < BOOM))

R = np.random.default_rng(7); SA, SR, SV = R.uniform(0, 2 * np.pi, 90), R.uniform(.25, 1.1, 90), R.uniform(3, 10, 90)
def shards(t):
    """Chispas de la explosión: extremos (con estela) y grosor de cada una en pantalla."""
    def at(a):
        d = 6 - SV * (1 - np.exp(-max(a, 0) * 1.5)) * 1.15; g = SR * (1 + a * 1.6) * 3.15 / np.maximum(d, .1)
        return np.stack([np.cos(SA) * 1.5 * g, np.sin(SA) * g + .13], 1), d
    a = t - BOOM; (p, d), (p2, _) = at(a), at(a - .05)
    main["shard"].write(np.hstack([p, p2]).astype("f4").tobytes())
    main["shardW"].write(np.where(d > .35, .0025 + .006 / np.maximum(d, .35), 0).astype("f4").tobytes())
    main["shardOn"].value = 2.6 * (1 - ss(.7, 2.0, a)) if 0 <= a < 2 else 0.

def frame(i):
    t = i / FPS
    te.write(emb[int(round(i - BOOM * FPS)) % len(emb)].tobytes())
    fh.use(); ctx.clear(); ctx.enable(moderngl.BLEND); ctx.blend_func = moderngl.ONE, moderngl.ONE
    te.use(5); tw.use(6); put(main, "emb", 5); put(main, "word", 6); put(main, "gates", GATES)
    # Desenfoque de movimiento: medio fotograma de obturador (tras el golpe hace falta menos).
    acc.use(); ctx.clear()
    n = 36 if 3.4 < t < BOOM else 16 if 1.0 < t < BOOM or t > 10 else SUB
    for s in range(n):
        for k, x in state(t + (s / n - .5) * .55 / FPS if t > .05 else t).items(): put(main, k, float(x))
        shards(t + (s / n - .5) * .55 / FPS); fh.use(); ctx.disable(moderngl.BLEND); va[main].render()
        acc.use(); ctx.enable(moderngl.BLEND); hdr.use(0); cp["a"].value = 0; cp["k"].value = 1. / n; vc.render()
    ctx.disable(moderngl.BLEND)
    src = acct
    for (x, fx), (y, fy) in bl:
        src.use(0); blur["a"].value = 0; fx.use(); blur["d"].value = (1.6 / x.width, 0); va[blur].render()
        x.use(0); fy.use(); blur["d"].value = (0, 1.6 / x.height); va[blur].render(); src = y
    fl.use(); acct.use(0); [b[1][0].use(k + 1) for k, b in enumerate(bl)]
    for k, n_ in enumerate(("a", "b1", "b2", "b3")): post[n_].value = k
    post["fade"].value = ss(0, .3, t) * (1 - ss(10.75, 11.45, t)); va[post].render()
    return np.frombuffer(fl.read(components=3, alignment=1), np.uint8).reshape(H, W, 3)[::-1]
acct = tex(W, H, "f4"); acc = ctx.framebuffer([acct])
cp = ctx.program(vertex_shader=VS, fragment_shader="#version 330\nin vec2 q; out vec4 o; uniform sampler2D a; uniform float k; void main(){ o=texture(a,q*.5+.5)*k; }")
vc = ctx.vertex_array(cp, vb, "p")

if len(sys.argv) > 5 and sys.argv[5] == "--still":
    ts = [float(x) for x in sys.argv[6].split(",")]; big = len(ts) <= 2
    ims = [Image.fromarray(frame(int(round(x * FPS)))) for x in ts]
    s = (1920, 720) if big else (960, 360); c = 1 if big else 2
    sh = Image.new("RGB", (s[0] * c, s[1] * -(-len(ims) // c)))
    for k, im in enumerate(ims): sh.paste(im.resize(s), (k % c * s[0], k // c * s[1]))
    sh.save(sys.argv[7])
else:
    p = subprocess.Popen([FF, "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-", "-vf", "scale=out_color_matrix=bt709:out_range=tv",
                          "-c:v", "libx264", "-preset", "medium", "-crf", "8", "-pix_fmt", "yuv420p", OUT], stdin=subprocess.PIPE)
    for i in range(int(os.environ.get("DESDE", 0)), int(DUR * FPS)):   # DESDE=300: solo el final, para retoques
        p.stdin.write(frame(i).tobytes())
    p.stdin.close(); sys.exit(p.wait())

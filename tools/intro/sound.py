"""Banda sonora sintetizada de la intro «Avanzado». Uso: python sound.py <salida.wav> [a|b]"""
import sys
import numpy as np, scipy.io.wavfile as wf
from scipy.signal import butter, sosfilt, fftconvolve
SR = 48000; T0, DUR = -3.5, 14.5; INI = -2.1; N0 = int(12.6 * SR); PRE = int(-T0 * SR); N = int((DUR - T0) * SR); t = (np.arange(N) - PRE) / SR; rng = np.random.default_rng(8); rn2 = np.random.default_rng(21)
def largo(a, b): b[PRE:PRE + N0] = a; return b   # el ruido de la intro original en su sitio y ruido nuevo solo en lo añadido
BEATS = ((4.85, .55), (5.45, .75), (5.95, .95)); HIT, END = 6.50, 9.30
S = lambda a, b, x=t: (lambda u: u * u * (3 - 2 * u))(np.clip((x - a) / (b - a), 0, 1))
fil = lambda x, f, k: sosfilt(butter(2, f, k, fs=SR, output="sos"), x, axis=0)
rms = lambda x: x / (np.sqrt((x ** 2).mean()) + 1e-9)
def pan(x, p): p = np.clip(p, -1, 1) * .7; return np.stack([x * np.sqrt((1 - p) / 2) * 1.414, x * np.sqrt((1 + p) / 2) * 1.414], 1)
def ph(f): c = np.cumsum(np.broadcast_to(f, t.shape)); return 2 * np.pi * (c - c[PRE - 1]) / SR   # la fase cuenta desde el cero del reloj
def saw(f, cut, q=9):   # sierra de banda limitada con corte móvil
    x = np.zeros(N); a = ph(f)
    for k in range(1, 40): x += np.sin(k * a) / k * 1 / (1 + (k * f / cut) ** 4)
    return x
noise = largo(rng.standard_normal((N0, 2)), rn2.standard_normal((N, 2))); low, mid, air = (rms(fil(noise, b, "band")) for b in ([70, 300], [500, 2400], [3500, 11000]))
dry, wet = np.zeros((N, 2)), np.zeros((N, 2))
# Sala en silencio: un grave que apenas se nota y crece hasta el corte previo a la revelación.
g = S(INI, INI + 1.4) * (.35 + .65 * S(3, 6.2)) * (1 - S(6.4, 7.4)); d1 = saw(36.7, 90 + 260 * S(3.8, 6.3)) + saw(36.95, 90 + 260 * S(3.8, 6.3)); dry += pan(d1 * g * .085, 0) + low * (g * .010)[:, None]
# El foco recorre cada pieza: roce de metal y aire que cruza de lado, con un hilo tonal que sube.
for a, b, p0, p1, f0, f1 in ((INI + .1, -.18, -.9, .5, 392, 587), (0., 2.05, .9, -.3, 440, 659), (1.75, 4.35, -.4, .5, 493.9, 740)):
    u = np.clip((t - a) / (b - a), 0, 1); e = np.sin(np.pi * u) ** 1.4; p = p0 + (p1 - p0) * u; f = f0 * (f1 / f0) ** S(0, 1, u)
    x = np.sin(ph(f)) * .5 + np.sin(ph(f * 1.5)) * .22 + np.sin(ph(f * 2.004)) * .16; wet += pan(x * e * .035, p) + (pan(air[:, 0], p) * .014 + pan(mid[:, 0], p) * .012) * e[:, None]
# Precisión electrónica: relés cortos, muy bajos, en semicorcheas sueltas.
for k, c in enumerate(np.arange(.6, 6.2, .15)):
    if rng.random() < .55: d = np.maximum(t - c, 0); f = rng.choice([1760, 2349, 3520, 4699]); wet += pan(np.sin(2 * np.pi * f * d + 2.5 * np.sin(2 * np.pi * f * 1.41 * d) * np.exp(-d * 200)) * np.exp(-d * 150) * (d > 0) * .030 * (.4 + .6 * S(1, 6, c)), rng.uniform(-1, 1))
for c in np.arange(-2.9, .55, .15):
    if rn2.random() < .5: d = np.maximum(t - c, 0); f = rn2.choice([1760, 2349, 3520, 4699]); wet += (c > INI + .3) * pan(np.sin(2 * np.pi * f * d + 2.5 * np.sin(2 * np.pi * f * 1.41 * d) * np.exp(-d * 200)) * np.exp(-d * 150) * (t > c) * .012, rn2.uniform(-1, 1))
# El ADN: cuatro notas de cristal muy bajas, cuando la luz enciende cada tramo de la hélice.
for c, f, p in ((1.95, 880, -.3), (2.55, 1174.7, .1), (3.10, 1318.5, .35), (3.65, 1760, .0)):
    d = np.maximum(t - c, 0); wet += pan((np.sin(2 * np.pi * f * d) + .25 * np.sin(2 * np.pi * f * 2.76 * d) * np.exp(-d * 9)) * np.exp(-d * 3.4) * (1 - np.exp(-d * 300)) * (t > c) * .013, p)
def thump(c, a, f0, f1, k, dec):
    d = np.maximum(t - c, 0); return np.sin(2 * np.pi * np.cumsum((f1 + (f0 - f1) * np.exp(-d * k)) * (d > 0)) / SR) * (1 - np.exp(-d * 900)) * np.exp(-d * dec) * (d > 0) * a
# Corte entre planos y latidos del núcleo (doble golpe, cada vez más fuerte).
dry += pan(thump(-.05, .20, 90, 42, 20, 6) + thump(4.45, .26, 90, 38, 20, 5), 0)
for c, a in BEATS: dry += pan(thump(c - .02,   .34 * a, 95, 46, 26, 9) + thump(c + .17, .20 * a, 80, 42, 26, 9), 0)
# Electricidad fina: crepitar granulado que sigue a los rayos.
core = sum(a * np.exp(-np.maximum(t - c, 0) * 4.5) * (t > c) for c, a in BEATS) + (t > HIT) * (.30 + 1.2 * np.exp(-np.maximum(t - HIT, 0) * 2.4) + .8 * (t > END) * np.exp(-np.maximum(t - END, 0) * 2.2)) * (1 - S(9.9, 11.2))
gr = largo((rng.random((N0, 2)) < 90 / SR) * np.minimum(rng.exponential(1, (N0, 2)), 1.6), np.zeros((N, 2))); gr = fil(fil(gr, 1800, "high"), 9000, "low"); buzz = np.sign(np.sin(ph(100.))) * .5 * air[:, 0]
crk = gr * .55 + 0 * (buzz * (.5 + .5 * np.sin(ph(7.3) + 3 * np.sin(ph(1.9)))))[:, None] * .012; wet += crk * (core * (1 - .8 * S(9.0, 9.3)))[:, None]   # sobre el grave final, casi nada: un chasquido encima suena a altavoz roto
# Cada rayo que toca el metal suelta un chispazo diminuto, en su lado y en su instante.
for i in range(8):
    per = 1.15 + .13 * i
    for n in range(1, 14):
        c = per * (n - i * .37)
        if 4.9 < c < 10.6:
            d = np.maximum(t - c, 0); lv = float(np.interp(c, t, core)); f0 = rng.uniform(2600, 5200); wet += pan((np.sin(2 * np.pi * (f0 * d + 60 * np.exp(-d * 90))) * .5 + air[:, 0] * .5) * np.exp(-d * 130) * (d > 0) * .05 * min(lv, 1), -.6 if (i + n) % 2 else .6)
# La cámara retrocede: una masa de aire que pasa hacia atrás con el golpe.
e = S(6.45, 6.9) * (1 - S(6.9, 8.3)); wet += (low * .05 + mid * .018 * (1 - S(6.6, 7.8))[:, None]) * e[:, None]
# Subida y vacío: todo se recoge justo antes del golpe.
r = S(4.6, 6.36) ** 2.5 * (1 - S(6.40, 6.85)); wet += (mid * .05 + air * .035) * r[:, None] + pan((np.sin(ph(110 * 2 ** (2 * S(4.6, 6.4)))) + np.sin(ph(110.7 * 2 ** (2 * S(4.6, 6.4))))) * r * .035, 0)
# Creación tecnológica (6,2-8,1 s). Tonos limpios y afinados en re, sin vibrato ni formantes. MODO a: ensamblaje de precisión; b: encendido de un reactor.
MODO = sys.argv[2] if len(sys.argv) > 2 else "a"
def campana(c, f, a, dec, idx=1.6, p=0.):
    d = np.maximum(t - c, 0); return pan(np.sin(2 * np.pi * f * d + idx * np.exp(-d * dec * 2.2) * np.sin(2 * np.pi * f * 3.5 * d)) * np.exp(-d * dec) * (1 - np.exp(-d * 1200)) * (t > c) * a, p)
def cierre(c, a, p=0.):   # pieza que encaja: clic seco, cuerpo corto y una cola metálica muy fina
    d = np.maximum(t - c, 0); on = t > c; x = np.sin(2 * np.pi * 165 * d) * np.exp(-d * 60) * .9 + sum(np.sin(2 * np.pi * f * d) * np.exp(-d * q) * g for f, q, g in ((1245, 26, .20), (2093, 20, .16), (3322, 16, .11), (5274, 14, .07)))
    return pan((x + air[:, 0] * np.exp(-d * 420) * .5) * on * a, p)
RE = (146.8, 220, 293.7, 329.6, 440, 587.3, 659.3, 880, 1174.7, 1318.5, 1760, 2349.3)
if MODO == "a":
    c, k = 6.30, 0
    while c < 7.98:   # partículas que llegan de los lados, cada vez más juntas y más agudas
        u = (c - 6.30) / 1.68; f = RE[min(int(u * 9) + (0, 2, 1, 3)[k % 4], 11)]; wet += campana(c, f, .050 * (.45 + .55 * u), 17, 1.1, (1 - u) * (-1) ** k); c += .092 - .046 * u; k += 1
    for c, a_, p in ((6.62, .13, -.7), (6.98, .14, .7), (7.30, .15, -.4), (7.58, .16, .4), (8.06, .26, 0.)): x = cierre(c, a_, p); dry += x * .55; wet += x * .6
    e = S(6.2, 7.9) ** 2 * (1 - S(7.98, 8.06)); wet += pan(sum(np.sin(ph(f * 2 ** S(6.2, 8.0))) for f in (146.8, 220.0)) * e * .035, 0) + air * (e * .010)[:, None]
    for f, g_ in ((293.7, .05), (440, .04), (659.3, .03), (880, .02)): wet += campana(8.06, f, g_, 2.2, .5, 0.)
else:
    ab = S(6.2, 7.3) * (1 - S(7.5, 8.9)); corte = 220 + 3300 * S(6.3, 7.35) ** 1.6 * (1 - .8 * S(7.5, 8.8)); r_ = 7 + 9 * S(6.3, 7.5); puerta = 1 - .55 * (1 - S(7.2, 7.7)) * (.5 + .5 * np.cos(ph(r_))) ** 2
    L_, R_ = (sum(saw(f * z, corte) * g for f, g in ((146.8, .9), (220, .8), (293.7, .6), (440, .45))) for z in (.9975, 1.0025)); wet += np.stack([L_, R_], 1) * (ab * puerta * .036)[:, None]
    f = 110 * 2 ** (3 * S(6.2, 7.6)); e = S(6.2, 6.7) * (1 - S(7.45, 8.0)); wet += pan((np.sin(ph(f)) + .35 * np.sin(ph(2 * f)) + .12 * np.sin(ph(3 * f))) * e * .060, 0)
    x = cierre(6.55, .12) + cierre(7.62, .22); dry += x * .5; wet += x * .6
    for k, f in enumerate((587.3, 880, 1174.7, 1760, 2349.3)): wet += campana(7.62 + .05 * k, f, .034 - .004 * k, 2.4, .6, (-.6, .6, -.3, .3, 0)[k])
# Electricidad fina: solo chispa aguda, sin zumbido.
gr2 = largo((rng.random((N0, 2)) < 260 / SR) * np.minimum(rng.exponential(1, (N0, 2)), 1.6), np.zeros((N, 2))); wet += fil(gr2, 3500, "high") * (S(6.3, 6.6) * (1 - S(6.9, 8.0)) * .28)[:, None]
# Todo se recoge justo antes de la onda; el grave final va aparte, abajo, fuera del compresor.
hush = 1 - .8 * S(8.85, 9.20) * (1 - S(9.25, 9.6)); dry *= hush[:, None]; wet *= hush[:, None]
# Onda del núcleo: el tono se dobla hacia abajo y tiembla mientras se abre hacia los lados; justo antes, el espacio se recoge.
d = np.maximum(t - END, 0); on = t >= END; wob = np.sin(ph(5.5 - 3 * S(END, END + 1.6)))
for sgn in (-1, 1):
    fz = (62 + 250 * np.exp(-d * 2.4)) * (1 + .012 * sgn + 0.008 * wob * np.exp(-d * 1.2)); x = (np.sin(ph(fz)) + .45 * np.sin(ph(fz * 2.01)) + .2 * np.sin(ph(fz * 3.02))) * on * (1 - np.exp(-d * 30)) * np.exp(-d * 1.9)
    wet += pan(x * .045, sgn * np.clip(d * 1.6, 0, 1)); wet += pan(mid[:, 0 if sgn < 0 else 1] * on * np.exp(-d * 2.2) * (.5 + .5 * np.sin(ph(3 + 22 * np.exp(-d * 1.5)))) * .055, sgn * np.clip(d * 1.6, 0, 1))
e = S(END - .5, END - .02) ** 3 * (t < END); wet += (air * .05 + mid * .04) * e[:, None]
# Acorde abierto y limpio sobre el emblema: re, la, mi. Respira con la luz.
br = .5 + .5 * np.cos(2 * np.pi * (t - END) / 2.4); pad = S(6.7, 8.4) * (1 - .55 * S(9.9, 12.2) - .45 * S(12.0, 13.9)) * (.65 + .35 * br)
for i, (f, a) in enumerate(((146.8, 1), (220, .8), (329.6, .55), (440, .35), (659.3, .22))): wet += np.stack([np.sin(ph(f * .9988) + i), np.sin(ph(f * 1.0012) + 2 * i)], 1) * (pad * a * .024)[:, None]
# El rótulo: cinco notas de cristal, una por zona que descubre la luz.
for i, f in enumerate((587.3, 880, 1174.7, 1318.5, 1760)):
    d = np.maximum(t - 7.7 - .22 * i, 0); wet += pan((np.sin(2 * np.pi * f * d) + .3 * np.sin(2 * np.pi * f * 2.76 * d) * np.exp(-d * 9)) * np.exp(-d * 3.2) * (1 - np.exp(-d * 400)) * .026, -.6 + .3 * i)
# Última energía: un soplo de luz que recorre la A y se abre hacia los dos lados hasta perderse. Sin chasquidos sobre el grave.
u = np.clip((t - 11.4) / 2.5, 0, 1); e = S(11.35, 12.3) * (1 - S(12.7, 13.9))
for sgn in (-1, 1):
    fz = 293.7 * 2 ** (S(11.4, 12.95) - .5 * S(12.95, 14.0)) * (1 + .002 * sgn); wet += pan((np.sin(ph(fz)) * .6 + np.sin(ph(fz * 1.5)) * .3 + np.sin(ph(fz * 3.01)) * .08) * e * .015, sgn * u) + pan(air[:, 0 if sgn < 0 else 1] * e * .009, sgn * u)
for c, f, p in ((11.45, 587.3, 0.), (12.20, 880, 0.)): wet += campana(c, f, .020, 2.0, .4, p)
# Sala grande.
ir_t = np.arange(int(2.8 * SR)) / SR; ir = rng.standard_normal((len(ir_t), 2)) * np.exp(-ir_t * 2.3)[:, None] * (1 - np.exp(-ir_t * 60))[:, None]; ir = fil(fil(ir, 180, "high"), 6500, "low"); ir /= np.sqrt((ir ** 2).sum(0))
rev = np.stack([fftconvolve(wet[:, c] + dry[:, c] * .10, ir[:, c])[:N] for c in (0, 1)], 1); rev *= (1 - .75 * S(9.05, 9.26) * (t < END))[:, None]
x = dry + wet * .8 + rev * .55
# Se aleja: el sonido directo se retira, queda la sala y se va quedando sin agudos.
fa = S(11.6, 14.0)[:, None]; x = x * (1 - fa) + fa * (fil(rev, 900, "low") * .75 + fil(x, 700, "low") * .25)
x = np.tanh(x * 1.35) * .93
# Grave final, como el de la pista original: un tono casi puro (46 a 40 Hz) que crece poco a poco, se sostiene y se va con la imagen.
# Se suma sin saturar y con margen de sobra: ningún altavoz tiene que recortarlo.
f = 40 + 7 * np.exp(-np.maximum(t - 9.0, 0) * 2.2); e = S(8.95, 9.85) * (1 + .16 * S(9.9, 10.9)) * (1 - .62 * S(11.5, 12.9)) * (1 - S(12.6, 14.35))
x += pan((np.sin(ph(f)) + .20 * np.sin(ph(2 * f)) + .07 * np.sin(ph(3 * f))) * e * .33 + thump(END, .07, 95, 48, 12, 4.5), 0)
# El eco lejano: el mismo grave devuelto por una sala enorme, apagado y más tarde que la imagen.
d = np.maximum(t - 11.75, 0); far = (np.sin(ph(36.7 + 6 * np.exp(-d * 1.6))) + .5 * np.sin(ph(55.)) * .8 + .22 * np.sin(ph(73.4))) * S(11.6, 12.7) * (1 - S(12.9, 14.45)); tr = fil(low, 160, "low") * (S(11.6, 12.6) * (1 - S(12.8, 14.4)))[:, None]
irl = rn2.standard_normal((int(2.4 * SR), 2)) * np.exp(-np.arange(int(2.4 * SR)) / SR * 1.9)[:, None]; irl = fil(irl, 170, "low"); irl /= np.sqrt((irl ** 2).sum(0)); eco = np.stack([fftconvolve(pan(far, 0)[:, c] + tr[:, c] * .25, irl[:, c])[:N] for c in (0, 1)], 1); eco /= np.abs(eco).max()
x += (pan(far, 0) * .07 + tr * .022 + eco * .17) * (1 - S(13.2, 14.48))[:, None]
x *= (S(INI, INI + .15) * (1 - S(13.3, 14.48)))[:, None]; x = x[int(round((INI - T0) * SR)):]; t = t[-len(x):]   # se compone desde -3,5 s y se entrega desde INI: así lo demás no cambia
pk = np.abs(x).max(1); assert pk.max() < .95, (pk.max(), t[pk.argmax()])
wf.write(sys.argv[1], SR, (x * 32767).astype(np.int16))

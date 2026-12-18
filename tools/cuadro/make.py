import sys, numpy as np, cv2
from scipy import ndimage as ndi
src = sys.argv[1]; out = sys.argv[2]
im = cv2.imread(src)  # BGR
H, W = im.shape[:2]
b, g, r = [im[..., i].astype(int) for i in range(3)]
lum = 0.3*r + 0.59*g + 0.11*b
cop = ((r-b) > 25) & (r > 60) & (r > g)
lab, n = ndi.label(cop)
sizes = ndi.sum(cop, lab, range(1, n+1))
order = np.argsort(sizes)[::-1]
chan_ids = [order[0]+1, order[1]+1]
chan = np.isin(lab, chan_ids)
# ticks: small gold blobs + pale gold dashes anywhere outside the channel
gold = ((r-b) > 18) & (r > 90) & (r >= g)
glab, gn = ndi.label(gold & ~ndi.binary_dilation(chan, iterations=3))
gs = ndi.sum(gold, glab, range(1, gn+1))
ticks = np.isin(glab, [i+1 for i, s in enumerate(gs) if s < 900])
# thin horizontal bright dashes (pale ticks), also over the metal: brighter than 5 px above and below
up = np.roll(lum, 5, 0); dn = np.roll(lum, -5, 0)
thin = (lum - np.maximum(up, dn)) > 22
# keep only horizontal runs >= 7 px
run = ndi.binary_opening(thin, structure=np.ones((1, 7)))
ticks = ticks | (run & ~ndi.binary_dilation(chan, iterations=2))
ticks = ndi.binary_dilation(ticks, iterations=3)
# 1.0.88: la imagen se deja tal cual (con sus rayas de escala); --borrar-rayas recupera el borrado antiguo
clean = cv2.inpaint(im, ticks.astype(np.uint8)*255, 6, cv2.INPAINT_TELEA) if '--borrar-rayas' in sys.argv else im.copy()
# channel region (solid, filled): close holes per side
chan_s = ndi.binary_closing(chan, iterations=4)
chan_s = ndi.binary_fill_holes(chan_s)
# el cobre detectado tiene huecos y se estrecha en las zonas en sombra: los bordes del canal son
# rectas (dos por lado, arriba y abajo de la punta), ajustadas en las filas buenas y llevadas de punta
# a punta; se encoge 1 px para no tocar el marco
cop2 = ((r - b) > 12) & (r > 35) & (r > g)
l2, n2 = ndi.label(cop2); z2 = ndi.sum(cop2, l2, range(1, n2 + 1))
ch2 = np.isin(l2, np.argsort(z2)[::-1][:2] + 1)
rows2 = np.nonzero(ch2.any(1))[0]; y_a, y_b = rows2[0], rows2[-1]
span = np.zeros_like(chan_s)
for lo, hi, right in ((0, W // 2, False), (W // 2, W, True)):
    ys = np.array([y for y in range(y_a, y_b + 1) if ch2[y, lo:hi].any()])
    e0 = np.array([np.nonzero(ch2[y, lo:hi])[0].min() + lo for y in ys], float)
    e1 = np.array([np.nonzero(ch2[y, lo:hi])[0].max() + lo for y in ys], float)
    mid = (e0 + e1) / 2
    tip = ys[np.argmax(mid) if right else np.argmin(mid)]
    def fit(e, sel):
        k, c = np.polyfit(ys[sel], e[sel], 1)
        for _ in range(2):  # fuera las filas que se apartan (sombras, reflejos)
            res = np.abs(e[sel] - (k * ys[sel] + c)); keep = res <= max(1.5, np.percentile(res, 70))
            k, c = np.polyfit(ys[sel][keep], e[sel][keep], 1)
        return k, c
    up = (ys > y_a + 15) & (ys < tip - 40); dn = (ys > tip + 40) & (ys < y_b - 70)
    lines = [(fit(e, up), fit(e, dn)) for e in (e0, e1)]
    for y in range(y_a, y_b + 1):
        xs = [(ku * y + cu, kd * y + cd) for (ku, cu), (kd, cd) in lines]
        x0, x1 = [(min(v) if right else max(v)) for v in xs]
        span[y, int(np.ceil(x0)) + 1:int(np.floor(x1))] = True
# empty version: dark brushed steel keeping the channel's light shape
cb, cg, cr = [clean[..., i].astype(float) for i in range(3)]
cl = 0.3*cr + 0.59*cg + 0.11*cb
k = cl/255.0
dark = np.stack([14 + 70*k**1.3*1.08, 13 + 66*k**1.3*1.0, 12 + 58*k**1.3*0.95], -1)  # BGR cool steel
area = ndi.binary_dilation(chan_s, iterations=9)
warm = ((cr - cb) > 3) & area & ~ticks  # las rayas doradas junto al canal se quedan
target = ndi.binary_dilation(chan_s | span, iterations=2) | warm
alpha = cv2.GaussianBlur(target.astype(np.float32), (0, 0), 1.4)[..., None]
empty = clean.astype(float)*(1-alpha) + dark*alpha
cv2.imwrite(out + '/full.png', clean)
cv2.imwrite(out + '/empty.png', np.clip(empty, 0, 255).astype(np.uint8))
cv2.imwrite(out + '/chan.png', chan_s.astype(np.uint8)*255)
cv2.imwrite(out + '/ticks.png', ticks.astype(np.uint8)*255)
np.save(out + '/chan.npy', chan_s)
print(W, H, 'chan rows', np.nonzero(chan_s.any(1))[0][[0, -1]])
# --- 1.0.87: fondo transparente (solo marco y barras), con una sombra suave alrededor del marco
L = cv2.GaussianBlur((0.11*clean[...,0] + 0.59*clean[...,1] + 0.3*clean[...,2]).astype(np.float32), (0, 0), 1.0)
metal = L > 34
mlab, mn = ndi.label(metal)
msz = ndi.sum(metal, mlab, range(1, mn + 1))
metal = np.isin(mlab, [i + 1 for i, z in enumerate(msz) if z > 3000])
rows_m = np.nonzero(metal.any(1))[0]
ytop, ybot = rows_m[0], rows_m[-1]
env = np.zeros_like(metal)
lx = np.full(H, -1.0); rx = np.full(H, -1.0)
for y in range(ytop, ybot + 1):
    xs = np.nonzero(metal[y])[0]
    if len(xs) >= 2: lx[y] = xs.min(); rx[y] = xs.max()
# bordes suaves: mediana y luego media por filas (quita los bultos de las rayas borradas)
from scipy.ndimage import median_filter, uniform_filter1d
ok = lx >= 0
lx[ok] = uniform_filter1d(median_filter(lx[ok], 15), 5); rx[ok] = uniform_filter1d(median_filter(rx[ok], 15), 5)
for y in np.nonzero(ok)[0]: env[y, int(lx[y]):int(rx[y]) + 1] = True
env = ndi.binary_opening(ndi.binary_closing(env, iterations=3), iterations=2)
env = ndi.binary_fill_holes(env)
# 1.0.94: borde del marco suave y sin escalones: la silueta binaria se difumina y se vuelve a
# afilar (contorno con precisión de subpíxel); los colores del borde son los de la imagen (sin
# oscurecer) y fuera, una sombra negra suave.
# silueta real del metal (no por filas: arriba y abajo rellenaba los huecos entre las puntas de las
# barras y el marco de la pantalla); el cierre une las rendijas estrechas entre piezas
CLOSE = int(([v.split('=')[1] for v in sys.argv if v.startswith('--cierre=')] or ['6'])[0])
disk = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * CLOSE + 1, 2 * CLOSE + 1))
env = cv2.morphologyEx(metal.astype(np.uint8), cv2.MORPH_CLOSE, disk) > 0
env = ndi.binary_fill_holes(env)
elab, en = ndi.label(env); esz = ndi.sum(env, elab, range(1, en + 1))
env = np.isin(elab, [i + 1 for i, z in enumerate(esz) if z > 20000])  # solo las piezas del marco
matte = cv2.GaussianBlur(env.astype(np.float32), (0, 0), 2.0)
matte = np.clip((matte - 0.5) * 2.2 + 0.5, 0, 1)
dist = ndi.distance_transform_edt(~env)
shadow = 0.6 * np.exp(-dist / 9.0)
A = matte + (1 - matte) * shadow
if '--borrar-rayas' in sys.argv or '--rayas' in sys.argv:
    # las rayas de fuera del marco también son de la imagen: opacas según su brillo
    ta = np.where(~env & ticks, np.clip((L - 25.0) / 70.0, 0, 1), 0.0)
    matte = np.maximum(matte, ta); A = np.maximum(A, ta)
vac = [a for a in sys.argv if a.startswith('--vacio=')]
if vac:
    # 1.0.94: la imagen de Israel con las barras ya en grafito, alineada con la de cobre
    g_img = cv2.imread(vac[0].split('=', 1)[1])
    empty = cv2.resize(g_img, (W, H), interpolation=cv2.INTER_CUBIC).astype(float)
for name, img in (('full', clean.astype(float)), ('empty', np.clip(empty, 0, 255))):
    rgb = img * (matte / np.maximum(A, 1e-4))[..., None]
    cv2.imwrite(out + f'/{name}_a.png', np.dstack([np.clip(rgb, 0, 255), A * 255]).astype(np.uint8))
# --- 1.0.92: solo el canal de las barras (con su borde suavizado), para teñirlo según el valor sin
# tocar nada del marco: transparente fuera del canal.
ca = cv2.GaussianBlur(span.astype(np.float32), (0, 0), 0.8)
cv2.imwrite(out + '/canal_a.png', np.dstack([clean.astype(float)*ca[..., None], ca*255]).astype(np.uint8))

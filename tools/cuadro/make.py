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
# empty version: dark brushed steel keeping the channel's light shape
cb, cg, cr = [clean[..., i].astype(float) for i in range(3)]
cl = 0.3*cr + 0.59*cg + 0.11*cb
k = cl/255.0
dark = np.stack([14 + 70*k**1.3*1.08, 13 + 66*k**1.3*1.0, 12 + 58*k**1.3*0.95], -1)  # BGR cool steel
area = ndi.binary_dilation(chan_s, iterations=9)
warm = ((cr - cb) > 3) & area & ~ticks  # las rayas doradas junto al canal se quedan
target = ndi.binary_dilation(chan_s, iterations=2) | warm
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
bg = ~env
dist = ndi.distance_transform_edt(bg)
shadow = 0.6*np.exp(-dist/9.0)
edge = np.clip(1.0 - dist/1.5, 0, 1)  # antialias of the frame edge
a = np.where(bg, np.maximum(edge, shadow), 1.0)
if '--borrar-rayas' not in sys.argv:
    # las rayas de fuera del marco también son de la imagen: opacas según su brillo, sin el fondo de alrededor
    ta = np.where(bg & ticks, np.clip((L - 25.0) / 70.0, 0, 1), 0.0)
    a = np.maximum(a, ta); edge = np.maximum(edge, (ta > 0).astype(float))
col_w = np.where(bg, edge, 1.0)[..., None]   # colour weight: frame colour at the edge, black shadow beyond
for name, img in (('full', clean.astype(float)), ('empty', np.clip(empty, 0, 255))):
    rgb = img*col_w
    out_a = np.dstack([rgb, a*255]).astype(np.uint8)
    cv2.imwrite(out + f'/{name}_a.png', out_a)

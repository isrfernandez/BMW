import sys, numpy as np, cv2
from scipy import ndimage as ndi
d = sys.argv[1]
im = cv2.imread(d + '/full.png').astype(float)
H, W = im.shape[:2]
lum = 0.11*im[...,0] + 0.59*im[...,1] + 0.3*im[...,2]
chan = np.load(d + '/chan.npy')
STEP = 4
rows = list(range(0, H, STEP))
def side(mask, lo, hi):
    a, b = [], []
    for y in rows:
        xs = np.nonzero(mask[y, lo:hi])[0]
        a.append(float(xs.min() + lo) if len(xs) else -1.0); b.append(float(xs.max() + lo) if len(xs) else -1.0)
    return a, b
clo, cli = side(chan, 0, W//2)
cri, cro = side(chan, W//2, W)
# frame outer edge
metal = cv2.GaussianBlur(lum, (0, 0), 1.0) > 60
fo_l, fo_r = [], []
for i, y in enumerate(rows):
    xs = np.nonzero(metal[y, :W//2])[0]; fo_l.append(float(xs.min()) if len(xs) else -1.0)
    xs = np.nonzero(metal[y, W//2:])[0]; fo_r.append(float(xs.max() + W//2) if len(xs) else -1.0)
# panel interior: scan from the centre to the panel border ring
sm = cv2.GaussianBlur(lum, (0, 0), 1.2)
cx = W // 2
col = sm[:, cx]
top = H//2
while top > 0 and col[top] < 42: top -= 1
bot = H//2
while bot < H-1 and col[bot] < 42: bot += 1
pl, pr = [], []
for y in rows:
    if y <= top + 2 or y >= bot - 2: pl.append(-1.0); pr.append(-1.0); continue
    x = cx
    while x > 0 and sm[y, x] < 42: x -= 1
    pl.append(float(x + 1))
    x = cx
    while x < W-1 and sm[y, x] < 42: x += 1
    pr.append(float(x - 1))
print('panel top', top, 'bottom', bot, 'mid', pl[H//2//STEP], pr[H//2//STEP], 'near top', pl[(top+12)//STEP], pr[(top+12)//STEP])
def smooth(v, k=5):
    v = np.array(v); out = v.copy()
    for i in range(len(v)):
        if v[i] < 0: continue
        win = [x for x in v[max(0, i-k//2):i+k//2+1] if x >= 0]
        out[i] = float(np.median(win))
    return list(out)
clo, cli, cri, cro, fo_l, fo_r, pl, pr = [smooth(a) for a in (clo, cli, cri, cro, fo_l, fo_r, pl, pr)]
# el panel es simétrico: el lado derecho se toma del izquierdo (a la derecha había restos de rayas)
pr = [(W - 1 - x) if x >= 0 else -1.0 for x in pl]
crow = np.nonzero(chan.any(1))[0]
def arr(name, v): return f"    val {name} = floatArrayOf({', '.join(f'{x:.1f}f' for x in v)})\n"
kt = f"""package com.cockpitf30.ui.components

/**
 * Generado por la herramienta de assets del cuadro (no editar a mano): medidas de res/drawable-nodpi/cuadro_lleno
 * y cuadro_vacio ({W}x{H} px), una fila cada {STEP} px. -1 = sin dato en esa fila.
 */
internal object FrameImageData {{
    const val W = {W}f
    const val H = {H}f
    const val STEP = {STEP}
    /** Primera y última fila del canal de las barras (el relleno va de una a otra). */
    const val CHAN_TOP = {crow[0]}f
    const val CHAN_BOTTOM = {crow[-1]}f
    /** Filas de arriba y abajo del panel por dentro de su marco. */
    const val PANEL_TOP = {top + 1}f
    const val PANEL_BOTTOM = {bot - 1}f
{arr('chanLeftOuter', clo)}{arr('chanLeftInner', cli)}{arr('chanRightInner', cri)}{arr('chanRightOuter', cro)}{arr('frameLeft', fo_l)}{arr('frameRight', fo_r)}{arr('panelLeft', pl)}{arr('panelRight', pr)}}}
"""
open(d + '/FrameImageData.kt', 'w').write(kt)

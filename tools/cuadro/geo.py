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
# 1.0.88: el panel es la pantalla interior (lo oscuro dentro del filo de luz), por relleno desde el centro
sm = cv2.GaussianBlur(lum, (0, 0), 1.2)
flood = sm < 38
flab, _ = ndi.label(flood)
flood = flab == flab[H//2, W//2]
INSET = 3  # el contenido no toca el filo de luz
pr_rows = np.nonzero(flood.any(1))[0]
top, bot = pr_rows[0] + INSET - 1, pr_rows[-1] - INSET + 1
pl, pr = [], []
for y in rows:
    xs = np.nonzero(flood[y, :W//2])[0]
    if y <= top or y >= bot or not len(xs): pl.append(-1.0); pr.append(-1.0); continue
    pl.append(float(xs.min() + INSET)); pr.append(-1.0)
print('panel top', top, 'bottom', bot, 'mid', pl[H//2//STEP])
def smooth(v, k=5):
    v = np.array(v); out = v.copy()
    for i in range(len(v)):
        if v[i] < 0: continue
        win = [x for x in v[max(0, i-k//2):i+k//2+1] if x >= 0]
        out[i] = float(np.median(win))
    return list(out)
clo, cli, cri, cro, fo_l, fo_r = [smooth(a) for a in (clo, cli, cri, cro, fo_l, fo_r)]
pl = smooth(pl, 9)
# lado recto sin dientes: recta ajustada en la mitad de arriba; esquina y punta (curvas, más hacia
# dentro que la recta) se quedan con lo medido, suavizado
from scipy.ndimage import uniform_filter1d as _uf
ok = [i for i, v in enumerate(pl) if v >= 0 and rows[i] <= (top + bot) / 2]
tip = min(ok, key=lambda i: pl[i])
mid = [i for i in ok if ok[0] + 5 <= i <= tip - 5]
k, b0 = np.polyfit([rows[i] for i in mid], [pl[i] for i in mid], 1)
soft = _uf(np.array([pl[i] for i in ok]), 5)
for j, i in enumerate(ok):
    pl[i] = max(k * rows[i] + b0, float(soft[j])) + 2.0
# la mitad de abajo se toma de la de arriba (simétrica; abajo el relleno se cuela por algunos huecos)
cmid = (top + bot) / 2
valid = [i for i, v in enumerate(pl) if v >= 0]
pl = [(-1.0 if v < 0 else v) if y <= cmid else (float(np.interp(max((2*cmid - y) / STEP, valid[0]), valid, [pl[i] for i in valid])) if v >= 0 else -1.0) for y, v in zip(rows, pl)]
# el panel es simétrico: el lado derecho se toma del izquierdo (a la derecha había restos de rayas)
pr = [(W - 1 - x) if x >= 0 else -1.0 for x in pl]
crow = np.nonzero(chan.any(1))[0]
# medidas a ojo de la imagen 1596x608 (222.jpg): tramos lisos del panel y rayas exteriores de la escala
STRETCH = [380, 500, 610, 990, 1100, 1215]
SPEED_TICKS = [517.5, 445.5, 370.0, 300.0, 232.5, 125.5]
RPM_TICKS = [515.0, 446.0, 375.0, 300.0, 232.5, 162.0, 91.0]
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
    /** Tramos lisos (de x a x) que se estiran a lo ancho; el resto va a su proporción. */
    val STRETCH = floatArrayOf({', '.join(f'{v}f' for v in STRETCH)})
    /** Filas de las rayas exteriores de la imagen, de abajo arriba: velocidad 30…200 y rpm 1…7. */
    val SPEED_TICKS = floatArrayOf({', '.join(f'{v}f' for v in SPEED_TICKS)})
    val RPM_TICKS = floatArrayOf({', '.join(f'{v}f' for v in RPM_TICKS)})
{arr('chanLeftOuter', clo)}{arr('chanLeftInner', cli)}{arr('chanRightInner', cri)}{arr('chanRightOuter', cro)}{arr('frameLeft', fo_l)}{arr('frameRight', fo_r)}{arr('panelLeft', pl)}{arr('panelRight', pr)}}}
"""
open(d + '/FrameImageData.kt', 'w').write(kt)

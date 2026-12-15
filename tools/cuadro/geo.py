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
import os
# Medidas de cada imagen (por variables de entorno, con los valores de la última, 225.jpg):
FLOOD_T = float(os.environ.get('FLOOD_T', 28))      # brillo por debajo del cual es pantalla
SIDE_INSET = float(os.environ.get('SIDE_INSET', 10)) # px desde el filo del lado: deja libres las rayas de dentro
TB_INSET = float(os.environ.get('TB_INSET', 10))     # px desde el filo de arriba y abajo
sm = cv2.GaussianBlur(lum, (0, 0), 1.2)
flood = sm < FLOOD_T
flab, _ = ndi.label(flood)
flood = flab == flab[H//2, W//2]
ccol = np.nonzero(flood[:, W//2])[0]
top, bot = int(ccol[0] + TB_INSET), int(ccol[-1] - TB_INSET)
cmid = (top + bot) / 2
# lado izquierdo medido en la mitad de arriba; recta ajustada lejos de la esquina y de la punta
ys_up = [y for y in range(top, int(cmid)) if flood[y, :W//2].any()]
xs_up = [float(np.nonzero(flood[y, :W//2])[0].min()) for y in ys_up]
tip_y = ys_up[int(np.argmin(xs_up))]
fit = [(y, x) for y, x in zip(ys_up, xs_up) if top + 30 <= y <= tip_y - 30]
k, b0 = np.polyfit([y for y, _ in fit], [x for _, x in fit], 1)
def side(y):
    a, c = k * y + b0, k * (2 * cmid - y) + b0   # recta de arriba y su reflejo (la de abajo)
    r = 8.0                                       # punta redondeada (máximo suave)
    m = max(a, c)
    return m + r * np.log(np.exp((a - m) / r) + np.exp((c - m) / r)) + SIDE_INSET
pl = [float(side(y)) if top < y < bot else -1.0 for y in rows]
pr = [-1.0] * len(rows)
print('panel top', top, 'bottom', bot, 'tip', tip_y, 'mid x', pl[int(cmid)//STEP])
def smooth(v, k=5):
    v = np.array(v); out = v.copy()
    for i in range(len(v)):
        if v[i] < 0: continue
        win = [x for x in v[max(0, i-k//2):i+k//2+1] if x >= 0]
        out[i] = float(np.median(win))
    return list(out)
clo, cli, cri, cro, fo_l, fo_r = [smooth(a) for a in (clo, cli, cri, cro, fo_l, fo_r)]
# el panel es simétrico: el lado derecho se toma del izquierdo (a la derecha había restos de rayas)
pr = [(W - 1 - x) if x >= 0 else -1.0 for x in pl]
crow = np.nonzero(chan.any(1))[0]
# medidas a ojo de la imagen 1596x608 (225.jpg): tramos lisos del panel y rayas exteriores de la escala
STRETCH = [int(v) for v in os.environ.get('STRETCH', '330,505,575,1021,1091,1266').split(',')]
# rayas exteriores (filas, de abajo arriba); TICKS=0 para una imagen sin rayas (226.jpg)
if os.environ.get('TICKS', '0') == '1':
    SPEED_TICKS = [517.5, 445.5, 370.0, 300.0, 232.5, 125.5]
    RPM_TICKS = [515.0, 446.0, 375.0, 300.0, 232.5, 162.0, 91.0]
else:
    SPEED_TICKS, RPM_TICKS = [], []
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

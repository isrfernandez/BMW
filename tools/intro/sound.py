"""Banda sonora: la música de la intro más paso de arcos, aspiración, golpe grave y entrada en el núcleo.

Uso: python sound.py <musica.wav 48 kHz estéreo> <salida.wav>
"""
import sys
import numpy as np, scipy.io.wavfile as wf
from scipy.signal import butter, sosfilt
SR = 48000; N = int(11.6 * SR); t = np.arange(N) / SR; rng = np.random.default_rng(3)
sr, m = wf.read(sys.argv[1]); assert sr == SR and m.ndim == 2
mus = np.zeros((N, 2)); k = min(N, len(m)); mus[:k] = m[:k] / 32768.
fx = np.zeros((N, 2)); noise = rng.standard_normal((N, 2))
band = lambda x, a, b: sosfilt(butter(2, [a, b], "band", fs=SR, output="sos"), x, axis=0)
rms = lambda x: x / (np.sqrt((x ** 2).mean()) + 1e-9)
low, mid, air = rms(band(noise, 90, 420)), rms(band(noise, 350, 1600)), rms(band(noise, 1800, 7000))
# Viento que crece con la velocidad y se corta justo antes del golpe.
rise = np.clip((t - .6) / 5., 0, 1) ** 2.2 * (t < 5.9) * np.clip((5.88 - t) / .16, 0, 1)
fx += (low * .055 + mid * .03 + air * .010) * rise[:, None]
# Cada arco pasa de delante a los lados: soplo corto con caída de tono.
for i, g in enumerate((1.17, 1.62, 2.03, 2.4, 2.75, 3.2, 3.65, 3.95, 4.25, 4.5, 4.75, 4.97, 5.17, 5.35, 5.5, 5.63)):
    d = t - g; w = .11 - .004 * i; e = np.where(d < 0, np.exp(-(d / w) ** 2), np.exp(-d / (w * .9)))
    f = 150 - 50 * np.tanh(d * 14); hum = np.sin(2 * np.pi * np.cumsum(f) / SR)
    side = .75 if i % 2 else 1.25
    fx += ((mid * .05 + hum[:, None] * .05) * e[:, None]) * np.array([side, 2 - side])
# Golpe: grave que baja de 95 a 34 Hz, chasquido y cola de aire abierta.
d = np.maximum(t - 5.9, 0); on = t >= 5.9
sub = np.sin(2 * np.pi * np.cumsum(34 + 61 * np.exp(-d * 7)) / SR * on) * np.exp(-d * 2.1) * on * (1 - np.exp(-d * 900))
fx += sub[:, None] * .42 + low * (.22 * np.exp(-d * 9) * on)[:, None] + air * (.035 * np.exp(-d * 2.6) * on)[:, None]
# Rótulo: brillo suave que cruza de izquierda a derecha.
d = t - 6.75; e = np.clip(d / .9, 0, 1) * np.exp(-np.maximum(d - .6, 0) * 3) * (d > 0); pan = np.clip(d, 0, 1)
fx += air * (e * .012)[:, None] * np.stack([1 - pan * .7, .3 + pan * .7], 1)
# Entrada en el núcleo.
e = np.clip((t - 9.9) / 1.0, 0, 1) ** 2 * np.clip((11.5 - t) / .6, 0, 1)
fx += (low * .06 + mid * .022) * e[:, None]
x = mus * .86 + fx
x = np.tanh(x * 1.05) / np.tanh(1.05); x *= .93 / np.abs(x).max()
x *= np.clip((11.6 - t) / .25, 0, 1)[:, None]
wf.write(sys.argv[2], SR, (x * 32767).astype(np.int16))

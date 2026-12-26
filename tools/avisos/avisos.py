"""Avisos de «ya puedes hablar» de Athoox. Uso: python avisos.py <carpeta> [a|b|c]

cue_listen: tras «Hola Athoox». cue_turn: en la conversación seguida, más corto y más suave (se oye mucho).
a: cristal (las notas re-la de la intro); b: gota grave y redonda; c: pulso de luz, casi aire.
Lo que avisa va en los primeros 30 ms, para poder hablar en el acto; el resto es solo una cola que se apaga.
"""
import sys, os
import numpy as np, scipy.io.wavfile as wf
SR = 48000; OUT = sys.argv[1]; MODO = sys.argv[2] if len(sys.argv) > 2 else "a"
def nota(t, c, f, a, dec, arm=((1, 1), (2, .16), (2.76, .10)), f1=None):
    d = np.maximum(t - c, 0); f1 = f1 or f; fase = f1 * d + (f - f1) * (1 - np.exp(-d * 60)) / 60
    return a * sum(g * np.sin(2 * np.pi * k * fase) * np.exp(-d * dec * (1 + .8 * (k - 1))) for k, g in arm) * (1 - np.exp(-d * 700)) * (t >= c)
def aviso(nombre, dur, pico, capas):
    t = np.arange(int(dur * SR)) / SR; x = sum(nota(t, *c) for c in capas); x *= np.clip((dur - t) / .025, 0, 1) ** 2; x *= pico / np.abs(x).max()
    wf.write(os.path.join(OUT, nombre + ".wav"), SR, (x * 32767).astype(np.int16)); e = np.cumsum(x ** 2) / (x ** 2).sum()
    print(nombre, f"{dur * 1000:.0f} ms, 90 % de la energía en {np.argmax(e > .9) / SR * 1000:.0f} ms")
SIN = ((1, 1), (2, .10))
if MODO == "a":
    aviso("cue_listen", .16, .42, [(0, 587.3, 1, 34), (.034, 880, .9, 30)])
    aviso("cue_turn", .10, .24, [(0, 880, 1, 46)])
elif MODO == "b":
    aviso("cue_listen", .16, .50, [(0, 392, 1, 30, SIN, 587.3), (.040, 587.3, .5, 30, SIN)])
    aviso("cue_turn", .10, .30, [(0, 440, 1, 44, SIN, 587.3)])
else:
    aviso("cue_listen", .16, .34, [(0, 880, 1, 40, SIN), (.028, 1174.7, .8, 36, SIN), (.056, 1760, .35, 40, SIN)])
    aviso("cue_turn", .10, .20, [(0, 1174.7, 1, 52, SIN)])

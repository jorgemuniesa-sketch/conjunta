#!/usr/bin/env python3
"""Genera el icono de la app: una cartera de la que salen tres tarjetas, que son también las barras de un gráfico que sube.
La primera es del color de una persona, la segunda del de la otra y la tercera, la más alta, del de lo que es de los dos.

Escribe el icono adaptativo (fondo, frente y un solo color), el del arranque y la marca de la barra de estado. Los mismos
números están en `ui/componentes/Logo.kt`, que lo dibuja en la pantalla de bloqueo.

Uso: python3 herramientas/diseno/icono_app.py
"""
from pathlib import Path

RES = Path(__file__).resolve().parents[2] / "app/src/main/res"

# Todo en la rejilla de 108 del icono adaptativo; el dibujo cabe en el círculo de 66 que ningún móvil recorta.
BARRAS = [(31.2, 46.5), (47.0, 36.5), (62.8, 26.0)]  # x, y de arriba
ANCHO, RADIO, PIE = 14.0, 5.2, 74.0
CARTERA = ("M26.5,65.4C26.5,62.8 28.3,60.9 30.9,60.7C46.5,59.6 60,57.2 75.4,51.6C78.6,50.4 81.5,52.4 81.5,55.8V71"
           "C81.5,77.6 77.6,81.5 71,81.5H37C30.4,81.5 26.5,77.6 26.5,71z")
CIERRE = "M81.5,61.3H71.6a6,6 0,0 0,0 12h9.9z"
BOTON = "M72,67.3m-2.4,0a2.4,2.4 0,1 1,4.8 0a2.4,2.4 0,1 1,-4.8 0"
ESCALA = 0.94

COLORES = [("#FFD3ECFF", "#FF5FB2FF"), ("#FFFFD2BA", "#FFFF8453"), ("#FFFFF3AE", "#FFF9C22E")]
FONDO = ("#FFA070FF", "#FF4E1CD6")
PAPEL = ("#FFFFFFFF", "#FFDCCEFF")
TINTA = "#FF4E1CD6"

CABECERA = '<?xml version="1.0" encoding="utf-8"?>\n<!-- {nota}\n     Lo genera herramientas/diseno/icono_app.py. -->\n'


def n(v):
    return f"{v:.2f}".rstrip("0").rstrip(".")


def barra(x, y, pie=PIE, ancho=ANCHO, r=RADIO, pie_dcha=None):
    """Una tarjeta de esquinas redondas por arriba; por abajo la tapa la cartera o termina en el corte que se le diga."""
    d = pie if pie_dcha is None else pie_dcha
    return (f"M{n(x)},{n(y + r)}a{n(r)},{n(r)} 0,0 1,{n(r)} {n(-r)}h{n(ancho - 2 * r)}a{n(r)},{n(r)} 0,0 1,{n(r)} {n(r)}"
            f"V{n(d)}L{n(x)},{n(pie)}z")


def degradado(colores, y0, y1, x0=0.0, x1=0.0):
    return (f'<aapt:attr name="android:fillColor">\n'
            f'            <gradient android:type="linear" android:startX="{n(x0)}" android:startY="{n(y0)}" android:endX="{n(x1)}" '
            f'android:endY="{n(y1)}" android:startColor="{colores[0]}" android:endColor="{colores[1]}" />\n        </aapt:attr>')


def vector(nota, cuerpo, lado=108, aapt=True):
    ns = '\n    xmlns:aapt="http://schemas.android.com/aapt"' if aapt else ""
    return (CABECERA.format(nota=nota) + f'<vector xmlns:android="http://schemas.android.com/apk/res/android"{ns}\n'
            f'    android:width="{lado}dp"\n    android:height="{lado}dp"\n    android:viewportWidth="{lado}"\n'
            f'    android:viewportHeight="{lado}">\n{cuerpo}</vector>\n')


def con_degradado(d, colores, y0, y1, **k):
    return f'    <path android:pathData="{d}">\n        {degradado(colores, y0, y1, **k)}\n    </path>\n'


def grupo(cuerpo, escala):
    return (f'    <group android:pivotX="54" android:pivotY="54" android:scaleX="{escala}" android:scaleY="{escala}">\n'
            f"{cuerpo}    </group>\n")


def dibujo():
    s = "".join(con_degradado(barra(x, y), c, y, PIE) for (x, y), c in zip(BARRAS, COLORES))
    s += con_degradado(CARTERA, PAPEL, 51, 81.5)
    s += f'    <path android:fillColor="{TINTA}" android:pathData="{CIERRE}" />\n'
    return s + f'    <path android:fillColor="#FFFFFFFF" android:pathData="{BOTON}" />\n'


def borde(x):
    """La altura del borde de arriba de la cartera en [x]: la curva de Bézier de CARTERA."""
    if x >= 75.4:
        return 51.4
    p = [(30.9, 60.7), (46.5, 59.6), (60.0, 57.2), (75.4, 51.6)]
    a, b = 0.0, 1.0
    for _ in range(40):
        t = (a + b) / 2
        bx, by = (sum(c * q[i] for c, q in zip(((1 - t) ** 3, 3 * t * (1 - t) ** 2, 3 * t * t * (1 - t), t ** 3), p)) for i in (0, 1))
        a, b = (t, b) if bx < x else (a, t)
    return by


def silueta(hueco, barras, ancho, r):
    """El dibujo en un solo color: las barras se separan de la cartera, y el cierre queda en hueco con su botón."""
    trozos = [barra(x, y, pie=borde(x) - hueco, pie_dcha=borde(x + ancho) - hueco, ancho=ancho, r=r) for x, y in barras]
    return "".join(trozos) + CARTERA + CIERRE + BOTON + "z"


def escribir(nombre, texto):
    (RES / "drawable" / nombre).write_text(texto, encoding="utf-8")


if __name__ == "__main__":
    escribir("ic_launcher_fondo.xml", vector("Fondo del icono: violeta, con la luz arriba a la izquierda.",
             con_degradado("M0,0h108v108h-108z", FONDO, 18, 90, x0=18, x1=90)))
    escribir("ic_launcher_frente.xml", vector("El icono: una cartera con tres tarjetas que son las barras de un gráfico que sube.",
             grupo(dibujo(), ESCALA)))
    uno = silueta(2.8, BARRAS, ANCHO, RADIO)
    escribir("ic_launcher_mono.xml", vector("El icono en un solo color, para los iconos temáticos de Android 13 o posterior.",
             grupo(f'    <path android:fillColor="#FFFFFFFF" android:fillType="evenOdd" android:pathData="{uno}" />\n', ESCALA), aapt=False))
    # En el arranque, Android lo pinta en un círculo violeta y recorta lo que pase de dos tercios: más pequeño.
    escribir("arranque_marca.xml", vector("El icono en la pantalla de arranque, sobre un círculo violeta.", grupo(dibujo(), 0.9)))
    # La marca de la barra de estado, a 24: menos ancho de barra y más aire, que a ese tamaño se juntan.
    chica = silueta(3.4, [(30.0, 45.5), (47.2, 35.0), (64.4, 24.5)], 12.6, 4.6)
    escribir("ic_marca.xml", CABECERA.format(nota="La marca de la app en la barra de estado y en sus avisos. Android la pinta de un solo color.")
             + '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="24dp"\n    android:height="24dp"\n'
             '    android:viewportWidth="60"\n    android:viewportHeight="60">\n    <group android:translateX="-24" android:translateY="-23">\n'
             f'        <path android:fillColor="#FFFFFFFF" android:fillType="evenOdd" android:pathData="{chica}" />\n    </group>\n</vector>\n')

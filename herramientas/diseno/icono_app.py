#!/usr/bin/env python3
"""Genera el icono de la app: dos anillos enlazados, uno por persona y cada uno de su color, sobre violeta vivo.

Cada anillo pasa por encima del otro en un cruce y por debajo en el otro, con un hueco donde pasa por debajo. El hueco es de
verdad (se ve lo que haya detrás), así que el dibujo vale sobre cualquier fondo y en un solo color.

Escribe el icono adaptativo (fondo, frente y un solo color), el del arranque y la marca de la barra de estado, y dice los dos
trazados que lleva `ui/componentes/Logo.kt`, que lo dibuja en la pantalla de bloqueo.

Uso: python3 herramientas/diseno/icono_app.py
"""
from math import atan2, pi, sqrt
from pathlib import Path

RES = Path(__file__).resolve().parents[2] / "app/src/main/res"

# Todo en la rejilla de 108 del icono adaptativo, de la que se ven los 72 del centro.
MEDIO = 54.0
SEPARACION = 12.0  # Del medio al centro de cada anillo.
RADIO, GRUESO, HUECO = 17.6, 8.0, 1.6
GIRO = -38  # El de la derecha, más arriba.

AZUL = ("#FFBFE3FF", "#FF4AA6FF")
MELOCOTON = ("#FFFFD0B5", "#FFFF7A45")
FONDO = ("#FF9A68FF", "#FF4A18D0")

CABECERA = '<?xml version="1.0" encoding="utf-8"?>\n<!-- {nota}\n     Lo genera herramientas/diseno/icono_app.py. -->\n'


def n(v):
    return f"{v:.2f}".rstrip("0").rstrip(".")


def cruce(r, otro):
    """Dónde se cortan, por abajo, un círculo de radio [r] del anillo de la izquierda y uno de radio [otro] del de la derecha."""
    lejos = 2 * SEPARACION
    x = (r * r - otro * otro + lejos * lejos) / (2 * lejos)
    return MEDIO - SEPARACION + x, MEDIO + sqrt(r * r - x * x)


def arco(de, a, r, centro, largo):
    """Un arco de círculo de [de] a [a]: el largo o el corto."""
    vuelta = (atan2(a[1] - MEDIO, a[0] - centro) - atan2(de[1] - MEDIO, de[0] - centro)) % (2 * pi)
    sentido = (vuelta > pi) == largo
    return f"A{n(r)},{n(r)} 0 {int(largo)},{int(sentido)} {n(a[0])},{n(a[1])}"


def anillo(grueso=GRUESO, hueco=HUECO, segundo=False):
    """El de la izquierda, cortado donde el otro le pasa por encima; el [segundo] es el mismo girado media vuelta."""
    fuera, dentro = RADIO + grueso / 2, RADIO - grueso / 2
    tapa_fuera, tapa_dentro = fuera + hueco, dentro - hueco
    p = [cruce(fuera, tapa_fuera), cruce(fuera, tapa_dentro), cruce(dentro, tapa_dentro), cruce(dentro, tapa_fuera)]
    izq, der = MEDIO - SEPARACION, MEDIO + SEPARACION
    if segundo:
        p, izq, der = [(2 * MEDIO - x, 2 * MEDIO - y) for x, y in p], der, izq
    return (f"M{n(p[0][0])},{n(p[0][1])}" + arco(p[0], p[1], fuera, izq, True) + arco(p[1], p[2], tapa_dentro, der, False)
            + arco(p[2], p[3], dentro, izq, True) + arco(p[3], p[0], tapa_fuera, der, False) + "z")


def degradado(colores, x0, y0, x1, y1):
    return (f'<aapt:attr name="android:fillColor">\n'
            f'                <gradient android:type="linear" android:startX="{n(x0)}" android:startY="{n(y0)}" android:endX="{n(x1)}" '
            f'android:endY="{n(y1)}" android:startColor="{colores[0]}" android:endColor="{colores[1]}" />\n            </aapt:attr>')


def relleno(d, colores, *puntos):
    return f'        <path android:pathData="{d}">\n            {degradado(colores, *puntos)}\n        </path>\n'


def vector(nota, cuerpo, lado=108, rejilla=108, aapt=True):
    ns = '\n    xmlns:aapt="http://schemas.android.com/aapt"' if aapt else ""
    return (CABECERA.format(nota=nota) + f'<vector xmlns:android="http://schemas.android.com/apk/res/android"{ns}\n'
            f'    android:width="{lado}dp"\n    android:height="{lado}dp"\n    android:viewportWidth="{rejilla}"\n'
            f'    android:viewportHeight="{rejilla}">\n{cuerpo}</vector>\n')


def grupo(cuerpo, escala=1.0, mueve=0.0):
    resto = f' android:scaleX="{escala}" android:scaleY="{escala}"' if escala != 1 else ""
    resto += f' android:translateX="{n(mueve)}" android:translateY="{n(mueve)}"' if mueve else ""
    return f'    <group android:pivotX="54" android:pivotY="54" android:rotation="{GIRO}"{resto}>\n{cuerpo}    </group>\n'


def dibujo():
    # La luz de cada anillo va de arriba a la izquierda a abajo a la derecha, antes de girar.
    o = (RADIO + GRUESO / 2) * 0.7
    a, b = MEDIO - SEPARACION, MEDIO + SEPARACION
    return (relleno(anillo(), AZUL, a - o, MEDIO - o, a + o, MEDIO + o)
            + relleno(anillo(segundo=True), MELOCOTON, b - o, MEDIO - o, b + o, MEDIO + o))


def silueta(grueso, hueco):
    d = anillo(grueso, hueco) + anillo(grueso, hueco, segundo=True)
    return f'        <path android:fillColor="#FFFFFFFF" android:pathData="{d}" />\n'


def escribir(nombre, texto):
    (RES / "drawable" / nombre).write_text(texto, encoding="utf-8")


if __name__ == "__main__":
    escribir("ic_launcher_fondo.xml", vector("Fondo del icono: violeta, con la luz arriba a la izquierda.",
             relleno("M0,0h108v108h-108z", FONDO, 14, 14, 94, 94)))
    escribir("ic_launcher_frente.xml", vector("El icono: dos anillos enlazados, uno por persona.", grupo(dibujo())))
    escribir("ic_launcher_mono.xml", vector("El icono en un solo color, para los iconos temáticos de Android 13 o posterior.",
             grupo(silueta(7.4, 2.2)), aapt=False))
    # En el arranque, Android lo pinta en un círculo violeta y recorta lo que pase de dos tercios: más pequeño.
    escribir("arranque_marca.xml", vector("El icono en la pantalla de arranque, sobre un círculo violeta.", grupo(dibujo(), 0.9)))
    # La marca de la barra de estado, a 24: más aire en los cruces, que a ese tamaño se juntan.
    escribir("ic_marca.xml", vector("La marca de la app en la barra de estado y en sus avisos. Android la pinta de un solo color.",
             grupo(silueta(6.8, 3.0), mueve=-21), lado=24, rejilla=66, aapt=False))
    print("ANILLO_A =", anillo())
    print("ANILLO_B =", anillo(segundo=True))

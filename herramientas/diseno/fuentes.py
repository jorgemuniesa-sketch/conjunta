"""Instancias estáticas y recortadas (latín) de Inter para res/font.

Uso: python3 herramientas/diseno/fuentes.py <carpeta ofl de google/fonts> app/src/main/res/font
La carpeta ofl sale de un clon parcial de google/fonts en GitHub (con sparse-checkout de ofl/inter). Necesita
fontTools. La licencia OFL va en app/src/main/assets/licencias/OFL-inter.txt.

Inter tiene un eje de tamaño óptico (opsz 14–32): con 14 sale «Inter Text», pensada para leer a tamaño de interfaz;
con 32, «Inter Display», más apretada y con más contraste, para las cifras grandes y los títulos. Una sola familia,
dos cortes: la app se lee igual de arriba abajo.
"""
import sys
from pathlib import Path
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont
from fontTools import subset

ofl = Path(sys.argv[1])
dest = Path(sys.argv[2])
dest.mkdir(parents=True, exist_ok=True)

UNICODES = (
    list(range(0x20, 0x7F)) + list(range(0xA0, 0x180)) + list(range(0x2010, 0x2030)) +
    [0x20AC, 0x2212, 0x2248, 0x2190, 0x2191, 0x2192, 0x2193, 0x2026, 0x2022, 0x00B7, 0x2039, 0x203A, 0x2032, 0x2033,
     0x25B2, 0x25BC, 0x2116, 0x00BA, 0x00AA, 0x2009, 0x202F, 0x00A0]
)


def hacer(src, nombre, ejes, familia, estilo):
    f = TTFont(src)
    instantiateVariableFont(f, ejes, inplace=True, updateFontNames=False)
    opciones = subset.Options()
    opciones.layout_features = ["*"]
    opciones.name_IDs = ["*"]
    opciones.notdef_outline = True
    opciones.glyph_names = False
    opciones.hinting = False
    s = subset.Subsetter(opciones)
    s.populate(unicodes=UNICODES)
    s.subset(f)
    # Nombre propio para que no se confunda con otra instalación de la fuente.
    for rec in f["name"].names:
        if rec.nameID in (1, 16):
            rec.string = familia
        elif rec.nameID in (2, 17):
            rec.string = estilo
        elif rec.nameID in (4,):
            rec.string = f"{familia} {estilo}"
        elif rec.nameID == 6:
            rec.string = (familia + "-" + estilo).replace(" ", "")
    if "STAT" in f:
        del f["STAT"]
    f.save(dest / f"{nombre}.ttf")
    print(nombre, (dest / f"{nombre}.ttf").stat().st_size)


inter = ofl / "inter/Inter[opsz,wght].ttf"
for peso, estilo in [(400, "Regular"), (500, "Medium"), (600, "SemiBold"), (700, "Bold")]:
    hacer(inter, f"inter_{estilo.lower()}", {"wght": peso, "opsz": 14}, "Inter Conjunta", estilo)
for peso, estilo in [(500, "Medium"), (600, "SemiBold")]:
    hacer(inter, f"inter_display_{estilo.lower()}", {"wght": peso, "opsz": 32}, "Inter Display Conjunta", estilo)

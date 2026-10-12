"""Instancias estáticas y recortadas (latín) de Instrument Sans y Fraunces para res/font.

Uso: python3 herramientas/diseno/fuentes.py <carpeta ofl de google/fonts> app/src/main/res/font
La carpeta ofl sale de un clon parcial de google/fonts en GitHub (con sparse-checkout de ofl/instrumentsans y
ofl/fraunces). Necesita fontTools. Las licencias OFL van en app/src/main/assets/licencias/.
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
    # El punto medio de Instrument Sans es para la ela geminada (l·l): casi no tiene aire. En la app separa cosas
    # («Patrimonio · Total»), así que se le da el ancho de un punto y se centra.
    cmap = f.getBestCmap()
    nombre_punto = cmap.get(0xB7)
    if nombre_punto and "glyf" in f and familia.startswith("Instrument"):
        ancho, lsb = f["hmtx"][nombre_punto]
        nuevo = f["hmtx"][cmap[ord(".")]][0] + 40
        desplazar = (nuevo - ancho) // 2
        glifo = f["glyf"][nombre_punto]
        if glifo.numberOfContours > 0:
            glifo.coordinates.translate((desplazar, 0))
            glifo.recalcBounds(f["glyf"])
        f["hmtx"][nombre_punto] = (nuevo, lsb + desplazar)
    f.save(dest / f"{nombre}.ttf")
    print(nombre, (dest / f"{nombre}.ttf").stat().st_size)

isans = ofl / "instrumentsans/InstrumentSans[wdth,wght].ttf"
for peso, estilo in [(400, "Regular"), (500, "Medium"), (600, "SemiBold"), (700, "Bold")]:
    hacer(isans, f"instrument_sans_{estilo.lower()}", {"wght": peso, "wdth": 100}, "Instrument Sans Conjunta", estilo)

fr = ofl / "fraunces/Fraunces[SOFT,WONK,opsz,wght].ttf"
hacer(fr, "fraunces_cifras", {"opsz": 72, "wght": 500, "SOFT": 50, "WONK": 0}, "Fraunces Conjunta", "Medium")
hacer(fr, "fraunces_titulos", {"opsz": 36, "wght": 600, "SOFT": 50, "WONK": 0}, "Fraunces Conjunta", "SemiBold")

"""Instancias estáticas y recortadas (latín) de Archivo para res/font.

Uso: python3 herramientas/diseno/fuentes.py <Archivo[wdth,wght].ttf> app/src/main/res/font
La fuente variable sale de ofl/archivo del repositorio google/fonts. Necesita fontTools. La licencia OFL va en
app/src/main/assets/licencias/OFL-archivo.txt.

Archivo tiene un eje de anchura (wdth 62–125). Una sola familia, dos cortes: con 100, para leer; con 86, más ceñida, para
las frases, los títulos y las cifras grandes, que así caben enteras sin encogerse.

Un retoque a sus tablas de sustitución (GSUB), porque la app pinta todo con `tnum` (cifras de ancho fijo): un guion
delante de una cifra (y no detrás de una letra o una cifra) se pinta como el signo menos «−», del mismo ancho y a la misma
altura que el «+». El texto no cambia (los lectores de pantalla y las pruebas siguen leyendo `-120,00 €`); solo el dibujo.
Una fecha como 2026-10-12 o un «COVID-19» se quedan con su guion.
"""
import sys
from pathlib import Path
from fontTools.ttLib import TTFont
from fontTools.ttLib.tables import otTables as ot
from fontTools.varLib.instancer import instantiateVariableFont
from fontTools import subset

origen = Path(sys.argv[1])
dest = Path(sys.argv[2])
dest.mkdir(parents=True, exist_ok=True)

UNICODES = (
    list(range(0x20, 0x7F)) + list(range(0xA0, 0x180)) + list(range(0x2010, 0x2030)) +
    [0x20AC, 0x2212, 0x2248, 0x2190, 0x2191, 0x2192, 0x2193, 0x2026, 0x2022, 0x00B7, 0x2039, 0x203A, 0x2032, 0x2033,
     0x25B2, 0x25BC, 0x2116, 0x00BA, 0x00AA, 0x2009, 0x202F, 0x00A0]
)

CIFRAS = ["zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine"]


def lookups_de(gsub, etiqueta):
    return [i for fr in gsub.FeatureList.FeatureRecord if fr.FeatureTag == etiqueta for i in fr.Feature.LookupListIndex]


def cobertura(f, glifos):
    c = ot.Coverage()
    c.glyphs = sorted(set(glifos), key=f.getGlyphID)
    return c


def guion_como_menos(f):
    """Añade a `tnum` el cambio de guion por «−» delante de una cifra, salvo detrás de una letra o una cifra."""
    gsub = f["GSUB"].table
    orden = set(f.getGlyphOrder())
    cifras = [g for g in orden if g.split(".")[0] in CIFRAS]
    alfanumericos = [g for cp, g in f.getBestCmap().items() if chr(cp).isalnum()]
    alfanumericos += [g for g in orden if g.split(".")[0] in set(alfanumericos)]
    guiones = [g for g in ("hyphen", "hyphen.case") if g in orden]

    sencilla = ot.Lookup()
    sencilla.LookupType = 1
    sencilla.LookupFlag = 0
    cambio = ot.SingleSubst()
    cambio.mapping = {g: "minus" for g in guiones}
    sencilla.SubTable = [cambio]
    sencilla.SubTableCount = 1

    def regla(detras, sustituir):
        r = ot.ChainContextSubst()
        r.Format = 3
        r.BacktrackGlyphCount = len(detras)
        r.BacktrackCoverage = [cobertura(f, d) for d in detras]
        r.InputGlyphCount = 1
        r.InputCoverage = [cobertura(f, guiones)]
        r.LookAheadGlyphCount = 1
        r.LookAheadCoverage = [cobertura(f, cifras)]
        r.SubstLookupRecord = []
        if sustituir is not None:
            registro = ot.SubstLookupRecord()
            registro.SequenceIndex = 0
            registro.LookupListIndex = sustituir
            r.SubstLookupRecord.append(registro)
        r.SubstCount = len(r.SubstLookupRecord)
        return r

    lista = gsub.LookupList
    lista.Lookup.append(sencilla)
    indice_sencilla = len(lista.Lookup) - 1
    contexto = ot.Lookup()
    contexto.LookupType = 6
    contexto.LookupFlag = 0
    # La primera regla no cambia nada pero, al casar, para la búsqueda: detrás de una letra o una cifra, guion.
    contexto.SubTable = [regla([alfanumericos], None), regla([], indice_sencilla)]
    contexto.SubTableCount = 2
    lista.Lookup.append(contexto)
    lista.LookupCount = len(lista.Lookup)
    for fr in gsub.FeatureList.FeatureRecord:
        if fr.FeatureTag == "tnum":
            fr.Feature.LookupListIndex.append(len(lista.Lookup) - 1)
            fr.Feature.LookupCount = len(fr.Feature.LookupListIndex)


def hacer(src, nombre, ejes, familia, estilo):
    f = TTFont(src)
    instantiateVariableFont(f, ejes, inplace=True, updateFontNames=False)
    guion_como_menos(f)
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


for peso, estilo in [(420, "Regular"), (560, "Medium"), (660, "SemiBold"), (760, "Bold")]:
    hacer(origen, f"archivo_{estilo.lower()}", {"wght": peso, "wdth": 100}, "Archivo Conjunta", estilo)
for peso, estilo in [(430, "Regular"), (700, "Bold")]:
    hacer(origen, f"archivo_cenida_{estilo.lower()}", {"wght": peso, "wdth": 86}, "Archivo Conjunta Cenida", estilo)

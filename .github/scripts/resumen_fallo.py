#!/usr/bin/env python3
"""Deja como anotaciones de error lo que explica un fallo de CI.

Así se ve en la pestaña «Checks» del PR (y se puede leer por la API) sin descargar el log entero. Uso:

    resumen_fallo.py LOG [TITULO]

Saca del log las líneas que casi siempre explican el fallo (errores del compilador de Kotlin, pruebas que fallan,
lint y el resumen de Gradle) con algo de contexto, y de los informes de pruebas de Gradle (`TEST-*.xml`), el mensaje
de cada prueba fallida. Nunca falla: es una ayuda, no una comprobación.
"""
import glob
import re
import sys
import xml.etree.ElementTree as ET

PATRON = re.compile(
    r"^e: |FAILED|AssertionError|Exception\b|What went wrong|[Ee]rror:|^not ok |^\s+(expected|actual|error):|Lint found|"
    r"BUILD FAILED|\[ERROR\]|✘"
)
CONTEXTO = 4
MAX_LINEAS = 150
LINEAS_POR_ANOTACION = 18
MAX_ANOTACIONES = 9
ANCHO = 300


def del_log(ruta):
    try:
        with open(ruta, encoding="utf-8", errors="replace") as f:
            lineas = f.read().splitlines()
    except OSError:
        return ["(no hay log: el paso falló antes de escribirlo)"]
    elegidas = set()
    for i, linea in enumerate(lineas):
        if PATRON.search(linea):
            elegidas.update(range(i, min(i + CONTEXTO, len(lineas))))
    if not elegidas:
        return lineas[-60:]
    # Las últimas líneas siempre: si un paso se cortó por tiempo, ahí está lo que estaba haciendo.
    finales = [l for l in lineas[-12:] if l]
    return [lineas[i] for i in sorted(elegidas)][: MAX_LINEAS - len(finales)] + ["--- últimas líneas ---"] + finales


def de_las_pruebas():
    salida = []
    for ruta in sorted(glob.glob("**/build/test-results/**/TEST-*.xml", recursive=True)):
        try:
            raiz = ET.parse(ruta).getroot()
        except (ET.ParseError, OSError):
            continue
        for caso in raiz.iter("testcase"):
            for fallo in list(caso.findall("failure")) + list(caso.findall("error")):
                salida.append(f"PRUEBA {caso.get('classname', '?')} > {caso.get('name', '?')}")
                texto = (fallo.get("message") or "") + "\n" + (fallo.text or "")
                salida.extend("    " + l for l in texto.strip().splitlines()[:8])
    return salida[:MAX_LINEAS]


def anotar(titulo, lineas):
    lineas = [l[:ANCHO] for l in lineas]
    trozos = [lineas[i : i + LINEAS_POR_ANOTACION] for i in range(0, len(lineas), LINEAS_POR_ANOTACION)][:MAX_ANOTACIONES]
    for n, trozo in enumerate(trozos, 1):
        mensaje = "\n".join(trozo).replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
        print(f"::error title={titulo} ({n}/{len(trozos)})::{mensaje}")


def main():
    log = sys.argv[1] if len(sys.argv) > 1 else ""
    titulo = sys.argv[2] if len(sys.argv) > 2 else "Fallo de CI"
    try:
        pruebas = de_las_pruebas()
        if pruebas:
            anotar(titulo + ": pruebas", pruebas)
        anotar(titulo, del_log(log))
    except Exception as e:  # noqa: BLE001 - una ayuda nunca debe tapar el fallo de verdad
        print(f"::warning::No se pudo resumir el fallo: {type(e).__name__}")


if __name__ == "__main__":
    main()

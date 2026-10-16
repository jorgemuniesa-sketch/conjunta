#!/usr/bin/env python3
"""
Pone al día los textos que buscan las pruebas con el formato de números y fechas de octubre de 2026:

1. Entre una cifra y su `€` o su `%` va un espacio que no se parte (U+00A0), como lo pone `Dinero.formatear()`:
   `"12,50 €"` pasa a `"12,50\\u00A0€"`, `"5,2 %"` a `"5,2\\u00A0%"`, `"1,2 mil €"` a `"1,2\\u00A0mil\\u00A0€"` y
   `"1,25 M€"` a `"1,25\\u00A0M€"`. También detrás de una plantilla (`"${importe} €"`, `"$total €"`).
   En las expresiones regulares de las pruebas, un `\\s` que va delante de un `€` acepta también ese espacio.
2. Las fechas que se ven pasan de `18/02/2026` a `18 feb 2026` (`Fechas.corta`). Solo dentro de frases: una cadena que
   es solo una fecha (`"30/09/2026"`, lo que se escribe en un campo) o que lleva `;` (una línea de CSV) se queda como
   está, porque es lo que la persona escribe y se sigue leyendo como `dd/mm/aaaa`.

Solo toca el texto de las cadenas de Kotlin (nunca el código, los comentarios ni las plantillas `${...}`), así que se
puede ejecutar las veces que haga falta: lo que ya está convertido no vuelve a cambiar.

Un espacio normal que tiene que quedarse (para probar que un lector acepta los dos) se escribe `\\u0020`: el guion no lo
ve como espacio. Las pruebas de `notificaciones/` (de core y de app) no se tocan: leen textos de otras apps, con sus
espacios normales; lo que en ellas sale de la app se cambia a mano.

Uso, desde la raíz del repo o de un worktree:

    python3 herramientas/pruebas-formato.py                 # core/src/test y app/src/test
    python3 herramientas/pruebas-formato.py ruta/Prueba.kt  # solo esos archivos o carpetas
    python3 herramientas/pruebas-formato.py --comprobar     # no escribe; sale con 1 si algo cambiaría

Lo que no puede saber solo (un `Fechas.corta(...)` que rellena un campo de texto, una fecha escrita con palabras)
se arregla a mano: las pruebas que fallen lo dicen.
"""

import os
import re
import sys

NBSP = "\\u00A0"  # tal cual en una cadena normal de Kotlin: la secuencia de escape, que se ve en el código
NBSP_CRUDA = "${'\\u00A0'}"  # en una cadena """cruda""" las secuencias de escape no valen: va como plantilla
MESES = ["ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sept", "oct", "nov", "dic"]

# En la vista de una cadena, el código de las plantilla (`${...}`, `$nombre`) se cambia por este carácter.
PLANTILLA = "\x01"


class Cadena:
    """Una cadena de Kotlin del código fuente: dónde está y qué posiciones son texto (no plantilla)."""

    def __init__(self, inicio, fin, cruda):
        self.inicio = inicio  # primera posición del contenido (detrás de las comillas)
        self.fin = fin  # posición de las comillas de cierre
        self.cruda = cruda
        self.codigo = set()  # posiciones de plantilla dentro del contenido


def es_ident_inicio(c):
    return c.isalpha() or c == "_"


def es_ident(c):
    return c.isalnum() or c == "_"


def leer_cadenas(src):
    """Las cadenas de [src], también las que van dentro de plantillas, sin comentarios ni caracteres sueltos."""
    cadenas = []

    def codigo(i, hasta_llave):
        profundidad = 0
        n = len(src)
        while i < n:
            c = src[i]
            if src.startswith("//", i):
                j = src.find("\n", i)
                i = n if j < 0 else j
            elif src.startswith("/*", i):
                nivel, i = 1, i + 2
                while i < n and nivel:
                    if src.startswith("/*", i):
                        nivel, i = nivel + 1, i + 2
                    elif src.startswith("*/", i):
                        nivel, i = nivel - 1, i + 2
                    else:
                        i += 1
            elif src.startswith('"""', i):
                i = cadena(i, cruda=True)
            elif c == '"':
                i = cadena(i, cruda=False)
            elif c == "'":
                i = caracter(i)
            elif c == "{":
                profundidad += 1
                i += 1
            elif c == "}":
                if hasta_llave and profundidad == 0:
                    return i
                profundidad -= 1
                i += 1
            else:
                i += 1
        return i

    def caracter(i):
        # 'a', '\n', '\u00A0', '\''; si no lo parece (una comilla suelta), se sigue.
        if src.startswith("\\", i + 1):
            j = src.find("'", i + 2)
            return i + 1 if j < 0 else j + 1
        if i + 2 < len(src) and src[i + 2] == "'":
            return i + 3
        return i + 1

    def cadena(i, cruda):
        apertura = 3 if cruda else 1
        c = Cadena(i + apertura, None, cruda)
        cadenas.append(c)
        j = i + apertura
        n = len(src)
        while j < n:
            if cruda and src.startswith('"""', j):
                fin = j
                while fin + 3 < n and src[fin + 3] == '"':
                    fin += 1
                c.fin = fin
                return fin + 3
            if not cruda and src[j] == '"':
                c.fin = j
                return j + 1
            if not cruda and src[j] == "\\":
                j += 2
                continue
            if not cruda and src[j] == "\n":  # cadena sin cerrar: no se toca
                c.fin = j
                return j
            if src.startswith("${", j):
                k = codigo(j + 2, hasta_llave=True)
                c.codigo.update(range(j, min(k + 1, n)))
                j = k + 1
                continue
            if src[j] == "$" and j + 1 < n and es_ident_inicio(src[j + 1]):
                k = j + 1
                while k < n and es_ident(src[k]):
                    k += 1
                c.codigo.update(range(j, k))
                j = k
                continue
            j += 1
        c.fin = n
        return n

    codigo(0, hasta_llave=False)
    return [c for c in cadenas if c.fin is not None]


# Detrás de una cifra o de una plantilla.
DELANTE = "(?<=[0-9" + PLANTILLA + "])"
EURO_MIL = re.compile(DELANTE + " mil €")
EURO_MILLON = re.compile(DELANTE + " M€")
EURO = re.compile(DELANTE + " €")
EURO_REGEX = re.compile(" €")  # en una expresión regular, delante va un \\d, un ] o un cuantificador
# Detrás no puede ir lo que haría del % una conversión de String.format («%d», «%.2f», «%1$s»).
PORCIENTO = re.compile(DELANTE + r" %(?![\w$(\-]|\.\d)")
FECHA = re.compile(r"(?<![\d/])(\d{1,2})/(\d{1,2})/(\d{4})(?![\d/])")
# Un \s de una expresión regular que va (con lo que lleve entre medias) delante de un €, sin [\s\u00A0] todavía.
ESPACIO_REGEX_CRUDA = re.compile(r"(?<!\[)\\s(?!\\u00A0\])(?=[^€\n]{0,12}€)")
ESPACIO_REGEX = re.compile(r"(?<!\[)\\\\s(?!\\u00A0\])(?=[^€\n]{0,12}€)")


def cambios_de(src, c):
    """Los cambios de una cadena: (posición, largo, texto nuevo)."""
    vista = "".join(PLANTILLA if p in c.codigo else src[p] for p in range(c.inicio, c.fin))
    espacio = NBSP_CRUDA if c.cruda else NBSP
    cambios = []

    def anota(m, nuevo, grupo=0):
        if any(p in c.codigo for p in range(c.inicio + m.start(grupo), c.inicio + m.end(grupo))):
            return
        cambios.append((c.inicio + m.start(grupo), m.end(grupo) - m.start(grupo), nuevo))

    texto = vista.replace(PLANTILLA, "")
    es_regex = c.cruda and re.search(r"\\[dsw]", vista)
    if es_regex:
        # Una expresión regular cruda: los escapes \uXXXX los entiende java.util.regex.
        for m in ESPACIO_REGEX_CRUDA.finditer(vista):
            anota(m, "[\\s\\u00A0]")
        espacio = NBSP
    elif not c.cruda:
        for m in ESPACIO_REGEX.finditer(vista):
            anota(m, "[\\\\s\\u00A0]")
    for m in EURO_MIL.finditer(vista):
        anota(m, espacio + "mil" + espacio + "€")
    for m in EURO_MILLON.finditer(vista):
        anota(m, espacio + "M€")
    ocupado = {p for (ini, largo, _) in cambios for p in range(ini, ini + largo)}
    patrones = ((EURO_REGEX, "€"),) if es_regex else ((EURO, "€"), (PORCIENTO, "%"))
    for patron, unidad in patrones:
        for m in patron.finditer(vista):
            if c.inicio + m.start() in ocupado:
                continue
            cambios.append((c.inicio + m.start(), 2, espacio + unidad))
    if ";" not in texto:
        for m in FECHA.finditer(vista):
            if texto.strip() == m.group(0):
                continue  # lo que se escribe en un campo de fecha
            d, mes, a = int(m.group(1)), int(m.group(2)), m.group(3)
            if 1 <= d <= 31 and 1 <= mes <= 12:
                anota(m, f"{d} {MESES[mes - 1]} {a}")
    return cambios


def convertir(src):
    cambios = []
    for c in leer_cadenas(src):
        cambios += cambios_de(src, c)
    for ini, largo, nuevo in sorted(cambios, reverse=True):
        src = src[:ini] + nuevo + src[ini + largo:]
    return src


# Las pruebas de notificaciones leen textos de otras apps (Trade Republic, Google Wallet), con sus espacios normales, y
# lo que no se entiende se guarda tal cual. Lo poco que sale de Dinero.formatear() ahí (FormatoEsperaTest) ya está al día
# y se cambia a mano.
EXCLUIDAS = (
    "core/src/test/kotlin/es/carteraconjunta/core/notificaciones",
    "app/src/test/java/es/carteraconjunta/app/notificaciones",
)


def excluida(ruta):
    normal = ruta.replace(os.sep, "/")
    return any(e in normal for e in EXCLUIDAS)


def archivos(rutas):
    for ruta in rutas:
        if os.path.isfile(ruta):
            if not excluida(ruta):
                yield ruta
            continue
        for raiz, _, nombres in os.walk(ruta):
            if os.sep + "build" in raiz or excluida(raiz):
                continue
            for nombre in sorted(nombres):
                if nombre.endswith(".kt"):
                    yield os.path.join(raiz, nombre)


def main(args):
    comprobar = "--comprobar" in args
    rutas = [a for a in args if not a.startswith("--")] or ["core/src/test", "app/src/test"]
    tocados = 0
    for ruta in archivos(rutas):
        with open(ruta, encoding="utf-8") as f:
            antes = f.read()
        despues = convertir(antes)
        if despues != antes:
            tocados += 1
            print(("cambiaría " if comprobar else "") + ruta)
            if not comprobar:
                with open(ruta, "w", encoding="utf-8") as f:
                    f.write(despues)
    print(f"{tocados} archivos {'por cambiar' if comprobar else 'cambiados'}", file=sys.stderr)
    return 1 if comprobar and tocados else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

#!/usr/bin/env python3
"""Hace extractos de Trade Republic de mentira, en PDF, para probar el lector (`LectorPdf`, `ExtractoTradeRepublic`).

Siguen la forma de los de verdad (columnas FECHA, TIPO, DESCRIPCIÓN, ENTRADA y SALIDA DE DINERO y BALANCE, celdas en varias
líneas, el pie de cada página) con nombres, cuentas e importes inventados. Cada uno sale de un programa distinto, que es lo que
cambia por dentro de un PDF: Chromium, wkhtmltopdf, LibreOffice, y cifrados sin contraseña con qpdf.

Uso: python3 herramientas/extracto-de-prueba.py <carpeta>
Los que usan las pruebas están en core/src/test/resources/extracto/.
"""
import html
import subprocess
import sys
from pathlib import Path

INICIAL = 100000
# fecha, tipo, descripción, céntimos con signo
FILAS = [
    ("01 oct 2026", "Pago de intereses", "Interest payment", 123),
    ("01 oct 2026", "Transacción con tarjeta", "PANADERIA INVENTADA", -640),
    ("02 oct 2026", "Transferencia SEPA inmediata", "Outgoing transfer for Marta Inventada (ES9121000418450200051332)", -30000),
    ("02 oct 2026", "Transferencia", "Incoming transfer from TALLERES INVENTADOS Y ASOCIADOS, S.L. (ES7921000813610123456789)", 155225),
    ("05 oct 2026", "Recompensa", "Your Saveback payment", 1038),
    ("05 oct 2026", "Comercio", "Savings plan execution IE00B4L5Y983 iShares III Public Limited Company - iShares Core MSCI World "
     "UCITS ETF USD (Acc), quantity: 0.674458", -15000),
    ("05 oct 2026", "Comercio", "Buy trade IE00B5BMR087 iShares Core S&P 500 UCITS ETF USD (Acc), quantity: 0.046672", -2635),
    ("06 oct 2026", "Transacción con tarjeta", "CAFE INVENTADO", -150),
    ("06 oct 2026", "Transacción con tarjeta", "CAFE INVENTADO", -150),
    ("07 oct 2026", "Transacción con tarjeta", "TIENDA Ñ & CÍA. 24H", 1999),
    ("09 oct 2026", "Rendimientos", "Cash Dividend for ISIN IE00B5BMR087", 7),
    ("10 oct 2026", "Comisión", "Trade Republic Card", -500),
    ("12 oct 2026", "Bizum", "Bizum to Marta Inventada", -1200),
] + [(f"{d:02d} oct 2026", "Transacción con tarjeta", f"COMERCIO INVENTADO {d}", -(1000 + 7 * d)) for d in range(13, 32)] + [
    ("01 nov 2026", "Comercio", "Sell trade IE00B5BMR087 iShares Core S&P 500 UCITS ETF USD (Acc), quantity: 0.046672", 2700),
]


def euros(c):
    return f"{c // 100:,}".replace(",", ".") + f",{c % 100:02d} €"


def pagina():
    saldo, filas = INICIAL, []
    for fecha, tipo, texto, c in FILAS:
        saldo += c
        filas.append(f"<tr><td class=f>{fecha}</td><td class=t>{html.escape(tipo)}</td><td class=d>{html.escape(texto)}</td>"
                     f"<td class=n>{euros(c) if c > 0 else ''}</td><td class=n>{euros(-c) if c < 0 else ''}</td><td class=n>{euros(saldo)}</td></tr>")
    entra, sale = sum(f[3] for f in FILAS if f[3] > 0), -sum(f[3] for f in FILAS if f[3] < 0)
    pie = ("<div class=pie><div>Trade Republic Bank GmbH, Sucursal en España<br>C/ Inventada 50 - Planta 5<br>28001, Madrid</div>"
           "<div>www.example.com<br>NIF-IVA DE000000000</div><div>Domicilio social: Trade Republic Bank GmbH<br>Calle Inventada 1, Berlín</div>"
           "<div>Directores generales<br>Ana Inventada<br>Luis Inventado</div></div>")
    return f"""<!doctype html><html lang=es><meta charset=utf-8><style>
@page {{ size: A4; margin: 14mm 14mm 30mm; }} body {{ font: 8.5pt "Liberation Sans", Arial, sans-serif; }} h2 {{ font-size: 10pt; margin: 14pt 0 4pt }}
table {{ border-collapse: collapse; width: 100%; table-layout: fixed }} th {{ text-align: left; font-size: 7.5pt; font-weight: normal }}
td, th {{ vertical-align: middle; padding: 5pt 4pt 5pt 0; border-bottom: .5pt solid #ccc; line-height: 1.25 }} tr {{ page-break-inside: avoid }}
.f {{ width: 7% }} .t {{ width: 15% }} .n {{ width: 12% }} .pie {{ display: flex; gap: 20pt; font-size: 6pt; margin-top: 30pt }}</style>
<div>TRADE REPUBLIC BANK GMBH, SUCURSAL EN ESPAÑA&nbsp; C/ INVENTADA 50 - PLANTA 5, MADRID 28001 - MADRID</div>
<table><tr><td>Luis Inventado<br>Calle Inventada 1, 28001<br>Madrid, ES<td>FECHA 01 oct 2026 - 01 nov 2026<br>IBAN ES0000000000000000000000<br>BIC AAAABBCC</table>
<h2>RESUMEN DE ESTADO DE CUENTA</h2><table><tr><th>PRODUCTO<th>BALANCE INICIAL<th>ENTRADA DE DINERO<th>SALIDA DE DINERO<th>BALANCE FINAL
<tr><td>Cuenta corriente<td>{euros(INICIAL)}<td>{euros(entra)}<td>{euros(sale)}<td>{euros(saldo)}</table>
<h2>TRANSACCIONES DE CUENTA</h2><table><thead><tr><th class=f>FECHA<th class=t>TIPO<th class=d>DESCRIPCIÓN<th class=n>ENTRADA DE DINERO<th class=n>SALIDA DE DINERO<th class=n>BALANCE</thead>
{''.join(filas)}</table>
<h2>RESUMEN DEL BALANCE</h2><div>a 01 nov 2026</div><table><tr><th>CUENTAS COLECTIVAS<th>SALDO<tr><td>Banco Inventado<td>{euros(saldo)}</table>
<h2>NOTAS SOBRE EL EXTRACTO DE CUENTA</h2><p>Por favor, compruebe su extracto de cuenta. Los saldos están protegidos hasta 100.000 € por el sistema de protección.</p>{pie}</html>"""


def main(carpeta):
    carpeta.mkdir(parents=True, exist_ok=True)
    fuente = carpeta / "extracto.html"
    fuente.write_text(pagina(), encoding="utf-8")
    hecho = {"chromium": ["google-chrome", "--headless", "--no-sandbox", "--disable-gpu", "--no-pdf-header-footer",
                          f"--print-to-pdf={carpeta / 'chromium.pdf'}", fuente.as_uri()],
             "wkhtmltopdf": ["wkhtmltopdf", "-q", "-s", "A4", str(fuente), str(carpeta / "wkhtmltopdf.pdf")],
             "libreoffice": ["soffice", "--headless", "--convert-to", "pdf:writer_web_pdf_Export", "--outdir", str(carpeta), str(fuente)]}
    for nombre, orden in hecho.items():
        r = subprocess.run(orden, capture_output=True, text=True)
        print(nombre, r.returncode, r.stderr.strip()[-200:])
    if (carpeta / "extracto.pdf").exists():
        (carpeta / "extracto.pdf").rename(carpeta / "libreoffice.pdf")
    base = str(carpeta / "chromium.pdf")
    # Cifrados sin pedir contraseña, como los de los bancos, y uno con los objetos comprimidos dentro de otros.
    for nombre, opciones in {"rc4": ["--allow-weak-crypto", "--object-streams=generate", "--encrypt", "", "dueno", "128", "--use-aes=n", "--"],
                             "aes128": ["--allow-weak-crypto", "--object-streams=generate", "--encrypt", "", "dueno", "128", "--use-aes=y", "--"],
                             "aes256": ["--object-streams=generate", "--encrypt", "", "dueno", "256", "--"],
                             "contrasena": ["--object-streams=generate", "--encrypt", "secreta", "dueno", "256", "--"],
                             "chromium-comprimido": ["--object-streams=generate"]}.items():
        r = subprocess.run(["qpdf", *opciones, base, str(carpeta / f"{nombre}.pdf")], capture_output=True, text=True)
        print(nombre, r.returncode, r.stderr.strip()[-200:])


if __name__ == "__main__":
    main(Path(sys.argv[1]).resolve())

"""Genera los iconos de la app: trazo de 1,75 en una rejilla de 24, extremos y uniones redondos, 2 dp de margen.

iconos.py carpeta_drawable [carpeta_muestra]
"""
import sys
from pathlib import Path

TRAZO = 1.75


def c(cx, cy, r):
    """Un círculo como camino."""
    return f"M{cx - r:g},{cy:g}a{r:g},{r:g} 0 1,0 {2 * r:g},0a{r:g},{r:g} 0 1,0 {-2 * r:g},0"


def rr(x, y, w, h, r):
    """Un rectángulo de esquinas redondeadas como camino."""
    return (f"M{x + r:g},{y:g}H{x + w - r:g}a{r:g},{r:g} 0 0,1 {r:g},{r:g}V{y + h - r:g}"
            f"a{r:g},{r:g} 0 0,1 {-r:g},{r:g}H{x + r:g}a{r:g},{r:g} 0 0,1 {-r:g},{-r:g}V{y + r:g}"
            f"a{r:g},{r:g} 0 0,1 {r:g},{-r:g}Z")


# nombre -> (trazos, rellenos, comentario)
I = {}

I["inicio"] = (["M3.5,11L12,4l8.5,7", "M5.5,9.5V19a1,1 0 0,0 1,1h11a1,1 0 0,0 1,-1V9.5", "M10,20v-4.5a2,2 0 0,1 4,0V20"], [], "Inicio: la casa")
I["movimientos"] = (["M8,19.5V4.5", "M4.5,8L8,4.5L11.5,8", "M16,4.5v15", "M12.5,16l3.5,3.5l3.5,-3.5"], [], "Movimientos: lo que entra y lo que sale")
I["cartera"] = ([c(12, 12, 8.5), "M12,3.5V12h8.5"], [], "Cartera: el reparto")
I["ajustes"] = (["M4,6.5h9", "M17,6.5h3", c(15, 6.5, 2), "M4,12h3", "M11,12h9", c(9, 12, 2), "M4,17.5h7", "M15,17.5h5", c(13, 17.5, 2)], [], "Ajustes: los mandos")
I["almohadilla"] = (["M9.5,4L7.5,20", "M16.5,4l-2,16", "M4.5,9h15", "M4,15h15"], [], "Almohadilla de una etiqueta")
I["anadir"] = (["M12,5v14", "M5,12h14"], [], "Añadir")
I["apariencia"] = ([c(12, 12, 8.5)], ["M12,3.5a8.5,8.5 0 0,1 0,17Z"], "Apariencia: claro y oscuro")
I["archivo"] = (["M14,3.5H7A1.5,1.5 0 0,0 5.5,5v14A1.5,1.5 0 0,0 7,20.5h10a1.5,1.5 0 0,0 1.5,-1.5V8Z", "M14,3.5V8h4.5", "M9,13h6", "M9,16.5h4"], [], "Un archivo")
I["avisos"] = (["M6,16.5V11a6,6 0 0,1 12,0v5.5l1.5,1.5h-15Z", "M10,20.5h4"], [], "Avisos: la campana")
I["bancos_tarjeta"] = ([rr(3, 5.5, 18, 13, 2.5), "M3,10h18", "M7,14.5h3"], [], "Tarjeta del banco")
I["buscar"] = ([c(11, 11, 6.5), "M16,16l4,4"], [], "Buscar")
I["calendario"] = ([rr(3.5, 5, 17, 15.5, 2.5), "M3.5,10h17", "M8,3v4", "M16,3v4"],
                   [c(8, 14, 1), c(12, 14, 1), c(16, 14, 1), c(8, 17.25, 1), c(12, 17.25, 1)], "Calendario")
I["candado"] = ([rr(5, 10.5, 14, 10, 2.5), "M8,10.5v-3a4,4 0 0,1 8,0v3", "M12,14.5v2"], [], "Candado")
I["check"] = (["M5,12.5l4.5,4.5L19,7"], [], "Hecho")
I["check_circulo"] = ([c(12, 12, 8.5), "M8,12.3l3,2.9l5.2,-5.9"], [], "Hecho, en su círculo")
I["chevron_derecha"] = (["M9.5,5.5L16,12l-6.5,6.5"], [], "Entrar")
I["chevron_izquierda"] = (["M14.5,5.5L8,12l6.5,6.5"], [], "Volver")
I["cuentas"] = (["M3.5,9.5L12,4.5l8.5,5Z", "M6.5,12.5v4.5", "M10.5,12.5v4.5", "M13.5,12.5v4.5", "M17.5,12.5v4.5", "M3.5,20h17"], [], "Cuentas: el banco")
I["editar"] = (["M14.5,5.5l4,4L8.5,19.5h-4v-4Z", "M12.5,7.5l4,4"], [], "Editar")
I["enlace"] = (["M10,14a3.5,3.5 0 0,0 5,0l3,-3a3.5,3.5 0 0,0 -5,-5l-1,1", "M14,10a3.5,3.5 0 0,0 -5,0l-3,3a3.5,3.5 0 0,0 5,5l1,-1"], [], "Enlace")
I["error_circulo"] = ([c(12, 12, 8.5), "M12,7.5v5"], [c(12, 16, 1.1)], "Error")
I["etiqueta"] = (["M3.5,5V11a1.5,1.5 0 0,0 0.44,1.06l8,8a1.5,1.5 0 0,0 2.12,0l6,-6a1.5,1.5 0 0,0 0,-2.12l-8,-8A1.5,1.5 0 0,0 11,3.5H5A1.5,1.5 0 0,0 3.5,5Z"], [c(8, 8, 1.3)], "Etiqueta")
I["flecha_bajada"] = (["M12,5v14", "M6,13l6,6l6,-6"], [], "Baja")
I["flecha_subida"] = (["M12,19V5", "M6,11l6,-6l6,6"], [], "Sube")
I["grafico"] = (["M3.5,17L9,11.5l4,3.5l7.5,-7.5", "M15.5,7.5h5v5"], [], "Evolución")
OJO = "M2.5,12C5,7.2 8.4,5 12,5s7,2.2 9.5,7c-2.5,4.8 -5.9,7 -9.5,7S5,16.8 2.5,12Z"
I["importes_visibles"] = ([OJO, c(12, 12, 3)], [], "Importes a la vista: el ojo abierto")
I["importes_ocultos"] = ([OJO, c(12, 12, 3), "M4,4l16,16"], [], "Importes tapados: el ojo tachado")
I["info"] = ([c(12, 12, 8.5), "M12,11v5.5"], [c(12, 7.8, 1.1)], "Información")
I["llave"] = ([c(8, 15.5, 4), "M10.8,12.7L19.5,4", "M16.5,7l2.5,2.5", "M14,9.5l2,2"], [], "Llave")
I["nota"] = ([rr(5, 3.5, 14, 17, 2), "M9,8.5h6", "M9,12h6", "M9,15.5h3.5"], [], "Nota")
I["objetivo_colchon"] = (["M5,11.5C5,8.5 8,6.5 12,6.5c3.5,0 6,1.5 6.8,4H20v3.5h-1.4c-0.6,1.5 -1.6,2.5 -2.6,3v2.5h-2.5V18h-3v1.5H8V17c-1.8,-1 -3,-3 -3,-5.5Z", "M10,9.2h3.5"],
                         [c(15.5, 11, 0.9)], "Colchón: la hucha")
I["objetivo_estudios"] = (["M2.5,9.5L12,5l9.5,4.5L12,14Z", "M6.5,11.5V16c1.5,1.5 3.5,2.5 5.5,2.5s4,-1 5.5,-2.5v-4.5", "M21.5,9.5V14"], [], "Estudios")
I["objetivo_meta"] = (["M5.5,21V4", "M5.5,4.5H17l-2.5,4l2.5,4H5.5"], [], "Meta: la bandera")
I["objetivo_viaje"] = ([rr(4, 7.5, 16, 12, 2.5), "M9,7.5v-2a1,1 0 0,1 1,-1h4a1,1 0 0,1 1,1v2", "M8,7.5v12", "M16,7.5v12"], [], "Viaje: la maleta")
I["papelera"] = (["M4.5,6.5h15", "M9.5,6.5v-2a1,1 0 0,1 1,-1h3a1,1 0 0,1 1,1v2", "M6.5,6.5l0.9,12.6A1.5,1.5 0 0,0 8.9,20.5h6.2a1.5,1.5 0 0,0 1.5,-1.4l0.9,-12.6", "M10,10.5v6", "M14,10.5v6"], [], "Borrar")
I["pareja"] = ([c(9, 8, 3), "M3.5,19.5a5.5,5.5 0 0,1 11,0", c(16.5, 9, 2.5), "M15.6,13.7a4.6,4.6 0 0,1 4.9,5.3"], [], "Los dos")
I["pasos"] = (["M4,6.5l1.5,1.5l2.5,-3", "M11,6.5h9", "M4,12.5l1.5,1.5l2.5,-3", "M11,12.5h9", c(5.75, 18.5, 1.5), "M11,18.5h9"], [], "Primeros pasos")
I["persona"] = ([c(12, 8, 3.5), "M5,20a7,7 0 0,1 14,0"], [], "Una persona")
I["quitar"] = (["M6,6l12,12", "M18,6L6,18"], [], "Quitar")
I["refrescar"] = (["M20,12a8,8 0 1,1 -2.34,-5.66", "M18.2,2.8v3.8h-3.8"], [], "Actualizar")
I["sinc_bluetooth"] = (["M7,7.5l10,9l-5,4v-17l5,4l-10,9"], [], "Bluetooth")
I["sinc_nube"] = (["M7.5,18.5H17a4,4 0 0,0 0.6,-7.95A6,6 0 0,0 6.2,9.8A4.4,4.4 0 0,0 7.5,18.5Z"], [], "La nube del buzón")
I["sinc_wifi"] = (["M3,9a13,13 0 0,1 18,0", "M6,12.5a8.5,8.5 0 0,1 12,0", "M9,16a4.2,4.2 0 0,1 6,0"], [c(12, 19.2, 1.1)], "La wifi de casa")
I["sincronizar"] = (["M4.5,12a7.5,7.5 0 0,1 13.2,-4.9", "M17.7,3.6v3.9h-3.9", "M19.5,12a7.5,7.5 0 0,1 -13.2,4.9", "M6.3,20.4v-3.9h3.9"], [], "Sincronizar")

# Categorías
I["cat_supermercado"] = (["M3,4.5h2.5l2.1,10.5a1.5,1.5 0 0,0 1.5,1.2h8.2a1.5,1.5 0 0,0 1.45,-1.1L20.5,8H6.4", c(9.5, 19.5, 1.3), c(17, 19.5, 1.3)], [], "Supermercado: el carro")
I["cat_restaurantes"] = (["M7,3.5v5a2,2 0 0,0 4,0v-5", "M9,3.5v17", "M16.5,20.5v-17c-2,1 -2.7,4 -2.7,7V13h2.7"], [], "Restaurantes: tenedor y cuchillo")
I["cat_vivienda"] = (["M5,20.5V5A1.5,1.5 0 0,1 6.5,3.5h11A1.5,1.5 0 0,1 19,5v15.5", "M3.5,20.5h17", "M8.75,7.5h1.5", "M13.75,7.5h1.5", "M8.75,11h1.5", "M13.75,11h1.5", "M8.75,14.5h1.5", "M13.75,14.5h1.5", "M10.5,20.5V18h3v2.5"], [], "Vivienda: el edificio")
I["cat_suministros"] = (["M13,3L5.5,13.5h6l-1,7.5l8,-11h-6Z"], [], "Luz, agua y gas: el rayo")
I["cat_hogar"] = (["M5,11V8.5a2,2 0 0,1 2,-2h10a2,2 0 0,1 2,2V11", "M3.5,13a1.5,1.5 0 0,1 3,0v2h11v-2a1.5,1.5 0 0,1 3,0v4.5a1,1 0 0,1 -1,1h-15a1,1 0 0,1 -1,-1Z", "M6,18.5V20", "M18,18.5V20"], [], "Hogar: el sofá")
I["cat_telefono"] = ([rr(7, 2.5, 10, 19, 2.5), "M11,18.5h2"], [], "Teléfono e internet")
I["cat_seguros"] = (["M12,3l7,3v5.5c0,4.3 -3,7.7 -7,9.3c-4,-1.6 -7,-5 -7,-9.3V6Z", "M9,12l2,2l4,-4"], [], "Seguros: el escudo")
I["cat_transporte"] = ([rr(6, 3.5, 12, 13.5, 3), "M6,11h12", "M8.5,20.5L10,17", "M15.5,20.5L14,17"], [c(9, 14, 0.9), c(15, 14, 0.9)], "Transporte: el tren")
I["cat_coche"] = (["M4,15.5v-2.7a2,2 0 0,1 0.6,-1.4L6.5,7a2,2 0 0,1 1.8,-1.2h7.4a2,2 0 0,1 1.8,1.2l1.9,4.4a2,2 0 0,1 0.6,1.4v2.7a1,1 0 0,1 -1,1H5a1,1 0 0,1 -1,-1Z", "M4.5,11.5h15", "M7,16.5v2", "M17,16.5v2"], [c(7.5, 14, 0.9), c(16.5, 14, 0.9)], "Coche")
I["cat_viajes"] = (["M20.5,3.5L3.5,10.5l7,3l3,7Z", "M10.5,13.5l10,-10"], [], "Viajes: el avión de papel")
I["cat_compras"] = (["M5.5,8h13l-0.9,11.2a1.5,1.5 0 0,1 -1.5,1.3H7.9a1.5,1.5 0 0,1 -1.5,-1.3Z", "M9,10.5V7a3,3 0 0,1 6,0v3.5"], [], "Compras: la bolsa")
I["cat_ropa"] = (["M9,3.5c0.5,1.5 1.6,2.3 3,2.3s2.5,-0.8 3,-2.3l5.5,3l-2,4l-2,-1v11h-9v-11l-2,1l-2,-4Z"], [], "Ropa y calzado: la camiseta")
I["cat_cuidado_personal"] = (["M12,3.5c0.6,4 1.5,5.5 5.5,6.25c-4,0.75 -4.9,2.25 -5.5,6.25c-0.6,-4 -1.5,-5.5 -5.5,-6.25c4,-0.75 4.9,-2.25 5.5,-6.25Z",
                              "M18,14.5c0.25,1.4 0.6,1.9 2,2.2c-1.4,0.3 -1.75,0.8 -2,2.2c-0.25,-1.4 -0.6,-1.9 -2,-2.2c1.4,-0.3 1.75,-0.8 2,-2.2Z"], [], "Cuidado personal: los destellos")
I["cat_ocio"] = (["M4,6.5h16v3a2.5,2.5 0 0,0 0,5v3H4v-3a2.5,2.5 0 0,0 0,-5Z", "M14,6.5V8", "M14,11v2", "M14,16v1.5"], [], "Ocio: la entrada")
I["cat_deporte"] = ([rr(6, 7, 3, 10, 1.2), rr(15, 7, 3, 10, 1.2), "M9,12h6", "M3.5,10v4", "M20.5,10v4"], [], "Deporte: la pesa")
I["cat_suscripciones"] = ([rr(3, 5, 18, 14, 3), "M10.5,9.5v5l4,-2.5Z"], [], "Suscripciones: el botón de reproducir")
I["cat_regalos"] = ([rr(4, 8.5, 16, 4, 1), "M5.5,12.5v7a1,1 0 0,0 1,1h11a1,1 0 0,0 1,-1v-7", "M12,8.5v12",
                     "M12,8.5c-1.5,0 -4.5,-0.5 -4.5,-2.5a1.8,1.8 0 0,1 3,-1.2c1,1 1.5,2.7 1.5,3.7c0,-1 0.5,-2.7 1.5,-3.7a1.8,1.8 0 0,1 3,1.2c0,2 -3,2.5 -4.5,2.5Z"], [], "Regalos y donaciones")
I["cat_salud"] = (["M9.5,4h5v5.5H20v5h-5.5V20h-5v-5.5H4v-5h5.5Z"], [], "Salud: la cruz")
I["cat_educacion"] = (["M12,6.5C10,5 7.5,4.5 3.5,4.5V18c4,0 6.5,0.5 8.5,2c2,-1.5 4.5,-2 8.5,-2V4.5c-4,0 -6.5,0.5 -8.5,2Z", "M12,6.5V20"], [], "Educación: el libro")
I["cat_mascotas"] = ([c(6.5, 10.5, 1.6), c(9.75, 6.75, 1.6), c(14.25, 6.75, 1.6), c(17.5, 10.5, 1.6),
                      "M12,12.5c-2.8,0 -5,3 -5,5a2,2 0 0,0 2.5,1.9c1.6,-0.5 3.4,-0.5 5,0A2,2 0 0,0 17,17.5c0,-2 -2.2,-5 -5,-5Z"], [], "Mascotas: la huella")
I["cat_impuestos"] = ([rr(5, 3.5, 14, 17, 2), "M9,15l6,-6", c(9.5, 9.5, 1.2), c(14.5, 14.5, 1.2)], [], "Impuestos: el papel con el tanto por ciento")
I["cat_comisiones"] = (["M6,3.5h12v17l-2,-1.5l-2,1.5l-2,-1.5l-2,1.5l-2,-1.5l-2,1.5Z", "M9,8h6", "M9,11.5h6", "M9,15h3.5"], [], "Comisiones del banco: el recibo")
I["cat_efectivo"] = ([rr(2.5, 6.5, 19, 11, 2), c(12, 12, 2.5), "M5.5,12h1", "M17.5,12h1"], [], "Efectivo: el billete")
I["cat_bizum"] = (["M4,5.5a2,2 0 0,1 2,-2h12a2,2 0 0,1 2,2V15a2,2 0 0,1 -2,2h-8l-4,3.5V17a2,2 0 0,1 -2,-2Z", "M14.6,7.6a3.5,3.5 0 1,0 0,5.3", "M8.5,9.4h4", "M8.5,11.1h4"], [], "Bizum: el mensaje con euros")
I["cat_nomina"] = ([rr(3.5, 7.5, 17, 12, 2.5), "M9,7.5v-2A1.5,1.5 0 0,1 10.5,4h3A1.5,1.5 0 0,1 15,5.5v2", "M3.5,12.5h17", "M12,11.5v2"], [], "Nómina: el maletín")
I["cat_ayudas"] = (["M12,19.5C7,16 4,13 4,9.5A3.8,3.8 0 0,1 12,7.5a3.8,3.8 0 0,1 8,2c0,3.5 -3,6.5 -8,10Z"], [], "Ayudas y prestaciones: el corazón")
I["cat_intereses"] = (["M5,7a7,2.5 0 1,0 14,0a7,2.5 0 1,0 -14,0", "M5,7v4c0,1.4 3.1,2.5 7,2.5s7,-1.1 7,-2.5V7", "M5,11v4c0,1.4 3.1,2.5 7,2.5s7,-1.1 7,-2.5v-4"], [], "Intereses y dividendos: las monedas")
I["cat_ventas"] = (["M4,8l8,-4l8,4v8l-8,4l-8,-4Z", "M4,8l8,4l8,-4", "M12,12v8"], [], "Ventas: el paquete")
I["cat_inversion"] = (["M12,20.5V11", "M12,13c0,-3.5 2.5,-6 7,-6c0,3.5 -2.5,6 -7,6Z", "M12,10.5c0,-3 -2,-5 -7,-5c0,3 2.5,5 7,5Z"], [], "Inversión: el brote")
I["cat_traspaso"] = (["M4,8.5h14", "M14.5,5L18,8.5L14.5,12", "M20,15.5H6", "M9.5,12L6,15.5L9.5,19"], [], "Traspaso: de una cuenta a otra")
I["cat_otros_ingresos"] = (["M12,3.5v10", "M8,9.5l4,4l4,-4", "M4,14v4.5A1.5,1.5 0 0,0 5.5,20h13a1.5,1.5 0 0,0 1.5,-1.5V14"], [], "Otros ingresos: lo que entra")
I["cat_otros_gastos"] = ([c(12, 12, 8.5)], [c(8, 12, 1.1), c(12, 12, 1.1), c(16, 12, 1.1)], "Otros gastos")
I["cat_resto"] = ([rr(4, 4, 6.5, 6.5, 1.5), rr(13.5, 4, 6.5, 6.5, 1.5), rr(4, 13.5, 6.5, 6.5, 1.5), rr(13.5, 13.5, 6.5, 6.5, 1.5)], [], "Resto: las categorías pequeñas juntas")


def xml(nombre, trazos, rellenos, comentario):
    partes = [
        '<?xml version="1.0" encoding="utf-8"?>',
        f"<!-- {comentario}. Trazo de {TRAZO:g} en la rejilla de 24 de la app (ver docs/DISENO.md, Iconografía). -->",
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
        '    android:width="24dp"',
        '    android:height="24dp"',
        '    android:viewportWidth="24"',
        '    android:viewportHeight="24">',
    ]
    for t in trazos:
        partes += [
            "    <path",
            '        android:strokeColor="#FF000000"',
            f'        android:strokeWidth="{TRAZO:g}"',
            '        android:strokeLineCap="round"',
            '        android:strokeLineJoin="round"',
            f'        android:pathData="{t}" />',
        ]
    for r in rellenos:
        partes += ["    <path", '        android:fillColor="#FF000000"', f'        android:pathData="{r}" />']
    partes.append("</vector>")
    return "\n".join(partes) + "\n"


destino = Path(sys.argv[1])
for nombre, (trazos, rellenos, comentario) in I.items():
    (destino / f"ic_{nombre}.xml").write_text(xml(nombre, trazos, rellenos, comentario), encoding="utf-8")
print(len(I), "iconos")

if len(sys.argv) > 2:
    # Una hoja de muestra con todos, para revisarlos a ojo.
    from PIL import Image, ImageDraw
    import re
    E = 6
    cols = 10
    filas = -(-len(I) // cols)
    hoja = Image.new("RGB", (cols * 40 * E, filas * 40 * E), "white")
    d = ImageDraw.Draw(hoja)
    try:
        from svgpathtools import parse_path  # noqa: F401
    except ImportError:
        pass
    print("muestra pendiente de un rasterizador de SVG")

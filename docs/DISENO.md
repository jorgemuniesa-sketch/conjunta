# Diseño de Cartera conjunta

La guía visual de la app. Manda sobre cualquier costumbre anterior de las pantallas: lo que no esté aquí se resuelve
con lo más parecido que sí esté, y si de verdad falta algo, se añade aquí y en `ui/` antes de pintarlo a mano en una
pantalla. Las cifras, las reglas y los textos los dice `docs/PLAN.md`; esta guía solo dice cómo se ven.

El código del sistema está en `app/src/main/java/es/carteraconjunta/app/ui/`:

| Archivo | Qué hay |
| --- | --- |
| `Colores.kt` | Paleta (`EsquemaClaro`, `EsquemaOscuro`) y colores con significado (`Conjunta.colores`) |
| `Tema.kt` | `TemaConjunta`, letras (`LetraTexto`, `LetraCifras`), escala, formas, `Espacio` y `Movimiento` |
| `componentes/Componentes.kt` | `Tarjeta`, `TarjetaDestacada`, `CabeceraSeccion`, `BotonVolver`, `IconoCirculo`, `ChipVariacion`, `FilaDato`, `Separador`, `Segmentado`, `SelectorVista`, `ChipOpcion`, `BarraComposicion`, `BarraProgreso`, `colorTarjeta`, `colorBaldosa`, `pulsable`, `alineadoConPrimeraLinea` |
| `componentes/Cifras.kt` | `TextoImporte`, `textoConCentimos`, `Portada` |
| `componentes/Composicion.kt` | `ComposicionPatrimonio`: de qué está hecho un patrimonio (cuentas y cartera) |
| `componentes/Ayuda.kt` | `AyudaPlegada` (un texto de ayuda detrás de una (i)) y `BotonContorno` (el botón con borde) |
| `componentes/Hojas.kt` | `HojaInferior`, `DialogoConfirmar`, `AvisoBreve`, `Asa` |
| `componentes/Transiciones.kt` | `ConInterior`, `transicionInterior` |
| `componentes/Calculo.kt` | `Cargando`, `Esqueleto`, `Hueso`, `HuesoDeFila`, `animacionesReducidas` |
| `componentes/EstadoVacio.kt` | `EstadoVacio` |
| `componentes/Categorias.kt` | `IconoCategoria`, `VisualCategoria`, `colorCategoria` |
| `componentes/Menu.kt` | `PantallaInterior`, `TituloPantalla`, `GrupoMenu`, `FilaMenu` |
| `componentes/Logo.kt` | `LogoConjunta`, `ArosConjunta` |
| `componentes/Importes.kt` | `enPantalla()`, `importeEnPantalla()`, `LocalImportesOcultos` |
| `graficos/` | `GraficoLineas`, `GraficoBarras` (`BarrasMensuales`, `BarrasDivergentes`), `GraficoDonut`, `TarjetaEvolucion`, `SelectorPeriodo`, `textoCambio` (`Cambio.kt`) |

Las capturas del sistema están en `CapturasRedisenoTest` (fotos `dis-*`): Inicio en las cuatro vistas, con los
importes tapados y con la letra al 130 %, el bloqueo, el primer arranque, la escala de letra (`dis-letra`, también al
130 %), una hoja con los componentes y todos los iconos.

## La dirección: «Pino y salvia»

Una app de dinero para dos personas que viven juntas. No es un banco ni una app de bolsa: es la libreta de casa,
bien hecha. Tiene que transmitir calma (el dinero ya da bastantes nervios), calidez (es vuestro, no de una empresa) y
claridad (las cifras se leen sin esfuerzo).

- **Un solo color de marca, el verde pino del icono**, sobre un lienzo de salvia muy clara (de noche, un verde casi
  negro). El resto es tinta: un verde muy oscuro para el texto y un gris verdoso para lo secundario. El color se
  reserva para lo que significa algo: ganar, perder, pedir atención.
- **Una sola letra, dos cortes.** Inter, la sans de las apps financieras serias: Inter Display (su tamaño óptico
  grande, más ceñido) para las cifras grandes y los títulos de pantalla; Inter de texto, con cifras de ancho fijo, para
  todo lo demás. Nada de serifas ni de letras con personalidad: la personalidad la ponen el color y las cifras.
- **Lo importante, grande y al aire.** La cifra protagonista de una pantalla no va en una tarjeta: va sobre el lienzo,
  grande, con los céntimos pequeños. Debajo, lo que la explica. Lo demás va en tarjetas blancas que respiran.
- **El símbolo son dos aros que se cruzan**: lo de cada uno y lo de los dos. Sale en el icono, en el arranque, en el
  bloqueo y en los estados vacíos; no se usa como adorno en ningún otro sitio.
- **Un único momento que se mueve solo**: los aros que se juntan al abrir la app. Todo lo demás se mueve porque la
  persona hace algo (toca, arrastra, cambia de vista), y se mueve poco y deprisa.

## Principios

1. **La cifra manda.** Cada pantalla tiene una cifra protagonista y solo una. Va en `displayLarge` (Inicio) o
   `displaySmall` (pantalla interior), sola en su línea. Nada a su lado compite con ella.
2. **Color con significado o nada.** El verde pino marca lo que se elige y lo que se toca; verde de ganancia, rojo de
   pérdida y ámbar de atención dicen eso y nada más, y siempre van con un signo, una flecha o una palabra. Lo neutro
   (traspasos, inversión, saldos) va en tinta.
3. **Respirar antes que cortar.** Mejor una tarjeta más alta que una cifra cortada o un texto en dos líneas
   apretadas. Las cifras grandes se encogen solas para caber (`TextoImporte`); los textos se dejan partir.
4. **Una forma por jerarquía.** Lienzo, tarjeta (24 dp), baldosa dentro de la tarjeta (16 dp), pastilla (redonda).
   No se inventan radios ni sombras.
5. **Lo mismo se ve igual.** Un importe, una fecha, una variación, una categoría y un botón de volver se pintan
   siempre con el mismo componente. Si dos pantallas lo pintan distinto, una de las dos está mal. Y lo mismo se llama
   igual y tiene el mismo color en todas partes (ver *Un nombre y un color por cosa*).
6. **Sin plantilla.** Nada de `TopAppBar`, `NavigationBar`, `SegmentedButton`, `FilterChip` sueltos ni
   `HorizontalDivider` a pelo: el sistema tiene los suyos.
7. **Accesible de serie.** 48 dp para tocar, contraste AA en los dos temas, letra grande sin cortes, encabezados
   marcados y nada que dependa solo del color.
8. **Cada cosa se dice una vez.** Lo que ya dice una tarjeta a la vista no lo repite otra (ver *Inicio sin
   repeticiones*), y una explicación que es siempre la misma va plegada detrás de una (i) (`AyudaPlegada`).

## Paleta

Todos los colores salen del tema: `MaterialTheme.colorScheme.*` o `Conjunta.colores.*`. **Nunca un `Color(0x…)` en una
pantalla.** La única excepción es `Color.White` dentro del panel de tinta (`TarjetaDestacada`) y del bloqueo.

### Superficies y tinta

| Token | Claro | Oscuro | Para qué |
| --- | --- | --- | --- |
| `background` / `surface` | `#F1F3F0` | `#0B110F` | El lienzo: fondo de todas las pantallas |
| `colorTarjeta()` | `#FFFFFF` (`surfaceContainerLowest`) | `#151C19` (`surfaceContainer`) | Tarjetas, hojas, diálogos, barra de pestañas |
| `colorBaldosa()` | `#F4F6F3` (`surfaceContainer`) | `#1C2521` (`surfaceContainerHigh`) | Bloques dentro de una tarjeta |
| `Conjunta.colores.trazo` | `#DDE3DE` | `#232C28` | Borde de 1 dp de las tarjetas y líneas entre filas |
| `onSurface` | `#14201A` | `#E6ECE8` | Tinta: texto y cifras |
| `onSurfaceVariant` | `#55625B` | `#A3AFA8` | Tinta secundaria: etiquetas, detalles, ejes |
| `outlineVariant` | `#D6DDD8` | `#29332E` | Bordes de campos y chips sin elegir |
| `surfaceVariant` | `#E3E8E4` | `#26302B` | Carril del `Segmentado`, pistas neutras |

### Marca y significado

| Token | Claro | Oscuro | Para qué |
| --- | --- | --- | --- |
| `primary` | `#1E5A47` | `#8FD4BA` | Verde pino: lo elegido, los enlaces y botones de texto, la línea principal de un gráfico |
| `primaryContainer` | `#D3EBDF` | `#1C4A3B` | Indicador de la pestaña elegida, fondos suaves de lo elegido |
| `Conjunta.colores.positivo` / `positivoSuave` | `#16774A` / `#DDF1E5` | `#6CD49C` / `#15301F` | Ingresos y ganancias (con `+` o flecha arriba) |
| `Conjunta.colores.negativo` / `negativoSuave` | `#B3363B` / `#FBE4E2` | `#FF8F87` / `#3A1A1A` | Gastos y pérdidas (con `-` o flecha abajo) |
| `Conjunta.colores.atencion` / `atencionSuave` | `#8F5A06` / `#FBEBD0` | `#EDB45E` / `#35270F` | Lo que pide atención: permisos que caducan, pendientes, presupuesto al límite. (`estimado` es el mismo color con su nombre antiguo) |
| `Conjunta.colores.neutro` | `#55625B` | `#A3AFA8` | Lo que cambia de sitio: traspasos e inversión |
| `Conjunta.colores.cuentas` | `#74917F` | `#6A8478` | «Cuentas», lo que hay en los bancos: su punto, su parte de la barra y su línea, en Inicio, en Patrimonio y en los gráficos (3:1 o más sobre la tarjeta, para la línea) |
| `Conjunta.colores.cartera` | `#1E5A47` | `#8FD4BA` | «Cartera», lo que valen los ETF: el pino, en todas partes |
| `Conjunta.colores.patrimonio` | `#14201A` | `#E6ECE8` | El patrimonio entero (cuentas más cartera) en los gráficos: la tinta, porque no es ni lo uno ni lo otro |
| `Conjunta.colores.aportado` | = `serie(2)` | = `serie(2)` | Lo aportado o invertido frente al valor: siempre el ámbar, y el ámbar en un gráfico no es nunca otra cosa |
| `Conjunta.colores.destacadoInicio` / `destacadoFin` | `#235F4C` → `#143A2F` | `#1D4A3C` → `#0F2A22` | El panel de tinta, el bloqueo y el logo |
| `Conjunta.colores.serie(i)` | 8 colores | 8 colores | Series de reparto (donut, leyendas). El 0 es siempre el pino; en un reparto que se pinta junto a la cartera o a lo aportado (el patrimonio por cuenta) se saltan el 0 y el 2 |

Las categorías tienen su color en `VisualCategoria.color` (por familias: comida en naranjas, casa en marrones,
moverse en azules…), legible en los dos temas.

### Contraste (WCAG 2.1, sobre lienzo / sobre tarjeta)

| | Claro | Oscuro |
| --- | --- | --- |
| Tinta | 15,0 / 16,8 | 15,9 / 14,5 |
| Tinta secundaria | 5,7 / 6,4 | 8,4 / 7,6 |
| Pino (`primary`) | 7,2 / 8,1 | 11,2 / 10,1 |
| Positivo | 5,0 / 5,6 | 10,5 / 9,5 |
| Negativo | 5,4 / 6,0 | 8,7 / 7,9 |
| Atención | 5,2 / 5,8 | 10,3 / 9,3 |
| Blanco sobre el panel de tinta | 8,1 a 11,7 | — |

Todo pasa AA para texto normal (4,5:1). `outline` y `trazo` son decorativos: nunca llevan texto.

### Un nombre y un color por cosa

| Cosa | Se llama | Color |
| --- | --- | --- |
| Lo que hay en los bancos | «Cuentas» (nunca «Efectivo», que es la categoría del cajero) | `cuentas` |
| Lo que valen los ETF | «Cartera» | `cartera` (pino) |
| Las dos cosas juntas | «Patrimonio» | `patrimonio` (tinta) en los gráficos |
| Lo metido en ETF | «Aportado» (en un gráfico) o «Invertido» (una cifra del mes) | `aportado` (ámbar) |
| Lo que ha cambiado el saldo de la conjunta | «Diferencia» (nunca «Queda», que parece lo que hay en la cuenta: eso es «Saldo hoy») | tinta, con su signo |
| Gastos e ingresos | «Gastos», «Ingresos», con su signo `−` / `+` también en los widgets | `negativo` / `positivo` |

La app habla a los dos: «¿Y si seguimos así?», «vuestras cuentas», nunca en primera persona del singular. También al
pedir algo: «Tocad», «Elegid», «Volved a probar», nunca «Toca» o «Elige». Lo que es de quien usa el móvil se dice
«este móvil» o con su nombre («la Trade Republic de este móvil»), no «tu». Las descripciones para TalkBack que dicen
qué hace un gesto van sin persona: «Al tocar el gráfico se ve el saldo de un día».

## Tipografía

Inter es OFL y va como archivos en `res/font` (instancias estáticas recortadas al latín, generadas con
`herramientas/diseno/fuentes.py` desde google/fonts), con su licencia en `assets/licencias/OFL-inter.txt`. No es una
dependencia. Hay cinco archivos y ni uno más: Inter de texto en 400, 500, 600 y 700 (`inter_*`) e Inter Display en 600
(`inter_display_semibold`).

- **Inter Display** (`LetraCifras`, tamaño óptico 32, solo 600): `display*`, `headline*` y `titleLarge`. Las cifras
  grandes y los títulos de pantalla, todos en seminegrita: lo grande tiene un solo peso y la jerarquía la dice el
  tamaño. Nunca en filas, botones, chips ni párrafos.
- **Inter** (`LetraTexto`, tamaño óptico 14, 400/500/600/700): todo lo demás.
- **Todas con `tnum`**, y `tnum` solo cambia las cifras. En Inter, `tnum` cambia también el guion, la coma, el punto,
  los paréntesis, el `+` y el espacio por glifos del ancho de una cifra (salía «- 120,00 €» y «Wi-Fi» con un hueco);
  `fuentes.py` lo recorta a las cifras al generar los archivos.
- **El signo menos lo pone la letra**: un guion delante de una cifra (y no detrás de una letra o una cifra) se dibuja
  como «−», del mismo ancho y a la misma altura que el «+». El texto sigue siendo el de `formatear()` (`-120,00 €`):
  lo leen igual los lectores de pantalla y las pruebas. Una fecha (2026-10-12) o un «COVID-19» se quedan con su guion.

| Estilo | Letra | Tamaño / interlínea | Peso | Espaciado | Para qué |
| --- | --- | --- | --- | --- | --- |
| `displayLarge` | Inter Display | 48 / 56 | 600 | −1,0 | La cifra protagonista de Inicio (`Portada`) |
| `displayMedium` | Inter Display | 40 / 48 | 600 | −0,8 | Una cifra protagonista en una pantalla con poco más |
| `displaySmall` | Inter Display | 34 / 40 | 600 | −0,6 | La cifra principal de una pantalla interior o del panel de tinta |
| `headlineLarge` | Inter Display | 30 / 36 | 600 | −0,5 | Títulos de bienvenida y del bloqueo |
| `headlineMedium` | Inter Display | 26 / 32 | 600 | −0,4 | La cifra de una tarjeta (evolución, colchón) |
| `headlineSmall` | Inter Display | 22 / 28 | 600 | −0,3 | Cifras de baldosa, centro del donut, títulos de diálogo |
| `titleLarge` | Inter Display | 22 / 28 | 600 | −0,3 | Título de una pestaña o de una pantalla interior |
| `titleMedium` | Inter | 16 / 22 | 600 | −0,15 | Título de una tarjeta; la cifra de una fila destacada |
| `titleSmall` | Inter | 14 / 20 | **500** | −0,1 | Nombre en una fila; cifra de una fila |
| `bodyLarge` | Inter | 16 / 24 | 400 | −0,15 | Texto de bienvenida o explicación larga; con 500, botones grandes y filas de menú |
| `bodyMedium` | Inter | 14 / 20 | 400 | −0,1 | Texto normal |
| `bodySmall` | Inter | 12,5 / 18 | 400 | 0 | Detalle debajo de un nombre, notas |
| `labelLarge` | Inter | 14 / 20 | 500 | −0,1 | Botones, chips, opciones del `Segmentado` |
| `labelMedium` | Inter | 12,5 / 16 | 500 | 0 | Etiquetas encima de una cifra, pestañas |
| `labelSmall` | Inter | 11,5 / 16 | 500 | +0,1 | Ejes de gráficos, fechas pequeñas |

El espaciado (en sp) sigue la métrica que recomienda Inter para su tamaño (más cerrado cuanto más grande) y algo
menos en Inter Display, que ya viene ceñida.

Reglas:

- Todo en `sp`: crece con la letra del móvil. No se fija la altura de nada que lleve texto (`heightIn(min = …)`).
- **Pesos, pocos y con sentido.** Seminegrita (600) solo para el título de una tarjeta, la cifra protagonista y lo que
  la pantalla destaca (una fila total, el título de un aviso). Medio (500) para nombres de filas, botones, chips y
  etiquetas. Normal (400) para frases. Inter en seminegrita pesa: si en una tarjeta hay más de dos cosas en 600, sobra
  alguna. Negrita (700) solo para un dato muy corto que tiene que saltar dentro de una fila (el día de hoy en un
  calendario, un tanto por ciento al límite).
- Los botones grandes (56 dp: desbloquear, empezar) llevan `bodyLarge` en 500; los normales, `labelLarge`.
- Frases en minúscula salvo la primera letra. Nada de MAYÚSCULAS para etiquetas, ni de cursivas o negritas para
  destacar una palabra dentro de una frase.
- Un título de tarjeta no lleva punto; una frase de detalle, sí si es una frase entera.
- Máximo dos estilos de cifra en una tarjeta (la grande y la de las filas).

## Números

- **La unidad nunca va sola**: entre la cifra y su `€`, `%`, `mil €`, `M€` o código de moneda va un espacio que no se
  parte (U+00A0, `Dinero.ESPACIO_FIJO`), para que con la letra grande el símbolo no baje solo a la línea siguiente. Lo
  ponen `formatear()` y los formateadores de `Formato`; en un texto nuevo con una cifra, `Formato.EUROS` o
  `Formato.POR_CIENTO`, o `\u00A0` en `strings_*.xml`. Los lectores de importes aceptan los dos espacios.
- **Fechas**: «18 feb 2026» (`Fechas.corta` / `Formato.fecha`), con los meses ene, feb, mar, abr, may, jun, jul, ago,
  sept, oct, nov, dic. Entre el día y el mes va también el espacio que no se parte (lo pone `Fechas.sinAno`): «el
  último, 1» no se queda al final de una línea con «oct» en la siguiente. Sin año («18 feb») solo al decir cuándo pasó o pasará algo y si es de este año
  (`Formato.fecha(fecha, hoy)`); en un «del … al …», el año en los dos extremos o en ninguno. Ejes y etiquetas de
  periodo, sin año (`Formato.fechaCorta`), salvo si el periodo cruza de año: entonces en los dos extremos
  (`Formato.extremos`). Los encabezados con día de la semana («Viernes, 2 de octubre») y la voz de
  TalkBack, con el mes entero. Nunca «18/02/2026» en pantalla: dd/mm/aaaa solo en los campos que se escriben y en el CSV
  (`Fechas.escrita`, que lee `Fechas.parsearCorta`).
- **Se formatean siempre igual**: `Dinero.formatear()` (`1.234,56 €`), `Formato.porcentaje` (`12,5 %`),
  `Formato.compacto` para ejes (`1,2 mil €`). En Inicio, a través de `enPantalla()` o `importeEnPantalla()`, que los
  tapan con `••••` si la persona lo pide.
- **Cifras de ancho fijo** en filas y columnas (todos los estilos llevan `tnum`): los importes de una
  lista se alinean solos a la derecha.
- **Céntimos pequeños en las cifras grandes**: `TextoImporte(texto, estilo = …)` pinta `,04 €` sobre la misma línea
  base, al 55 % en las cifras de portada (40 sp o más) y al 60 % en las de tarjeta y baldosa (`proporcionCentimos`):
  así la parte entera manda arriba y los céntimos de una baldosa no se quedan en nada. Solo en `display*` y
  `headline*`; en las filas, el importe entero al mismo tamaño (`proporcion = 1f` si se usa `TextoImporte`). El texto
  para lectores y pruebas no cambia.
- **El signo siempre explícito** cuando hay dirección: `+1.052,89 €` para lo que entra, `-1.710,90 €` para lo que sale.
  En el código es el guion de `formatear()` (las pruebas buscan ese texto); en pantalla la letra lo dibuja como «−»
  (ver *Tipografía*). Con color y, si cabe, flecha.
- **Una cifra grande nunca se corta**: `TextoImporte` encoge la letra hasta que cabe en una línea (millones, letra al
  200 %).
- **Variaciones con `ChipVariacion`**: flecha, signo, importe y tanto por ciento en una pastilla de su color suave. Solo
  para una ganancia o una pérdida de verdad de la cartera (o de un ETF): lo que vale menos lo que costó. Ver
  *Ganancias y cambios*.
- **Aproximado** con `≈` delante y leído «unos …» (ver `TarjetaProximosCargos.Importe`).

### Ganancias y cambios

Un saldo, un patrimonio o el valor de la cartera cambian también con lo que entra (las nóminas), lo que sale (los gastos)
y lo que se aporta. Eso no es ganar ni perder, y pintarlo en verde o rojo con un tanto por ciento lo parece. Por eso:

- **`ChipVariacion` (verde o rojo, con flecha) solo para la ganancia o la pérdida real de la cartera**: la de la cartera
  de una vista, la de cada ETF, lo que ha hecho la bolsa. Nunca para un saldo, un patrimonio o un «valor de la cartera
  desde el día X» que lleva dentro lo aportado.
- **Un cambio de saldo o de patrimonio va en una frase en tinta secundaria** (`textoCambio`): «Ha subido 3.819,88 €
  desde el 23 jul 2026, con lo que ha entrado y salido de las cuentas.» Si lleva dentro lo aportado, lo dice: «…, con
  100,00 € aportados.» Sin tanto por ciento: el de un patrimonio con las nóminas dentro no dice nada. Lo usan
  `TarjetaEvolucion` (en Inicio, en Patrimonio y en «Aportado y valor») y la portada de Patrimonio.
- **La ganancia de la cartera va junto a «Cartera»**, nunca debajo de la cifra del patrimonio, que no es lo que gana: en
  la portada de Inicio, debajo de su fila (`ComposicionPatrimonio(deLaCartera = …)`), con lo invertido y la rentabilidad
  que cuenta cuándo entró cada euro.
- **Lo ganado al vender va aparte**, en una línea discreta debajo de la ganancia (`GanadoAlVender`): «Ganado al vender»
  o «Perdido al vender» en tinta secundaria y el importe con su signo en verde de ganancia o rojo de pérdida (en blanco
  sobre el panel de tinta). Solo si se ha vendido con ganancia o pérdida. El chip es la ganancia de lo que queda; las
  dos juntas son la ganancia total, que no se repite. En Inicio va solo en la portada, junto a «Cartera».
- **La misma fecha de inicio en todas**: un «desde el …» de lo que ha cambiado el patrimonio es siempre el primer día del
  que se sabe todo (el de la pantalla del patrimonio). Lo que cuenta desde el principio de la cartera (su ganancia, su
  rentabilidad) no lleva fecha: es «en total». Así no hay dos «desde» distintos para lo mismo. Dentro de un gráfico de
  evolución la frase dice «en este periodo» (las fechas van en su eje) o, con un día elegido, «del 24 jul al 15 sept»
  (`textoCambioEnPeriodo`).
- Un cambio de saldo no se colorea tampoco en una cifra suelta: la diferencia de la conjunta va en tinta, con su signo.

## Espaciado y rejilla

Rejilla de 4 dp. Solo los valores de `Espacio`:

| Token | dp | Para qué |
| --- | --- | --- |
| `Espacio.xs` | 4 | Entre una etiqueta y su cifra |
| `Espacio.s` | 8 | Entre elementos de un grupo (chips, baldosas) |
| `Espacio.m` | 12 | Entre filas de una tarjeta; entre icono y texto |
| `Espacio.l` | 16 | Entre bloques dentro de una tarjeta |
| `Espacio.margen` | 16 | Margen de los lados de cada pantalla |
| `Espacio.entreTarjetas` | 16 | Entre una tarjeta y la siguiente |
| `Espacio.relleno` | 20 | Relleno de una tarjeta |
| `Espacio.xl` | 24 | Relleno del panel de tinta; aire antes de una sección nueva |
| `Espacio.xxl` | 32 | Final de una pantalla (para que lo último no quede pegado a la barra) |

Anatomía de una pestaña:

```
┌──────────────────────────────────────┐
│ [aros] Título (Inter Display 22) (👁) │  Cabecera, 64 dp, sobre el lienzo
├──────────────────────────────────────┤
│ ( Ana | Luis | Conjunta | Total )    │  Segmentado, 48 dp
│ Actualizado hace 35 min              │  labelMedium, tinta secundaria
│                                      │
│ Patrimonio · Total ›                 │  Portada: al aire, sin tarjeta
│ 39.320,04 €                          │  displayLarge, céntimos al 60 %
│ ▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬     │  ComposicionPatrimonio: la barra
│ ● Cuentas              10.663,63 €   │  y una fila por parte
│ ● Cartera              28.658,45 €   │
│   (↑ +5.044 € · +21,4 %) sobre …     │  la ganancia, con la cartera
│   Rentabilidad anual (TIR): …        │
│ ┌──────────────────────────────────┐ │
│ │ Título de tarjeta            ›   │ │  Tarjeta: 24 dp de radio, 20 de relleno
│ │ ┌────────────┐ ┌────────────┐    │ │  Baldosas: 16 dp de radio
│ │ └────────────┘ └────────────┘    │ │
│ └──────────────────────────────────┘ │
├──────────────────────────────────────┤
│  ⌂ Inicio  ⇅ Movimientos  ◔ Cartera ⚙│  BarraPestanas, 68 dp + barra del móvil
└──────────────────────────────────────┘
```

En Inicio, la línea de frescura («Actualizado hace 35 min»), la `Portada` y los títulos de las tarjetas empiezan en la
misma vertical que el texto de las tarjetas o en el margen, nunca a 4 dp de él: un desajuste de unos pocos dp se ve más
que uno grande. La portada va 24 dp por debajo de la frescura, sin relleno propio arriba; el saludo de una app recién
instalada, alineado con el margen. Las cifras de debajo de la portada (cuentas y cartera) van en `titleMedium` 500,
alineadas a la derecha: acompañan a la cifra grande, no compiten con ella. En una vista sin cartera (la conjunta) todo
está en las cuentas y no hay composición: debajo de la cifra no se repite la misma cifra. Los primeros pasos usan el mismo relleno de 20 dp que el resto de
tarjetas y la `BarraProgreso` del sistema.

Anatomía de una pantalla interior: `BotonVolver` arriba (alineado con el borde del contenido), título en
`titleLarge` (o `TituloPantalla`), una frase si hace falta, la cifra principal y debajo las tarjetas. Todo con
`Espacio.margen` a los lados y `Espacio.entreTarjetas` entre bloques. `PantallaInterior` ya lo hace.

## Formas y radios

| Forma | Radio | Para qué |
| --- | --- | --- |
| `shapes.extraLarge` | 32 | Panel de tinta |
| Hojas y diálogos | 28 (arriba en las hojas) | `HojaInferior`, `DialogoConfirmar` |
| `shapes.large` | 24 | `Tarjeta` |
| `shapes.medium` | 16 | Baldosas dentro de una tarjeta, fichas, filas resaltadas |
| `shapes.small` | 12 | Recuadros pequeños (la fecha de un cargo), campos |
| `shapes.extraSmall` | 10 | Campos de texto, menús |
| `IconoCirculo` | 32 % del lado | La baldosa de un icono («squircle»): nunca un círculo |
| `CircleShape` | redondo | Pastillas: chips, `Segmentado`, botones, barras de progreso, puntos de leyenda |

Lo de dentro de una tarjeta lleva un radio menor que ella (24 − relleno ≈ 16), para que las curvas vayan paralelas.

## Elevación y superficies

No hay sombras en la app (salvo el `AvisoBreve`, que flota sobre todo). La profundidad se dice con superficies:

1. **Lienzo** (`background`): el fondo. Encima, al aire, la `Portada`, los selectores y los títulos.
2. **Tarjeta** (`colorTarjeta()` + borde de 1 dp en `trazo`): lo que agrupa. En claro, blanca sobre salvia; en
   oscuro, pizarra verdosa sobre casi negro.
3. **Baldosa** (`colorBaldosa()`, sin borde): un bloque dentro de una tarjeta.
4. **Panel de tinta** (`TarjetaDestacada`): el verde de la marca con una luz arriba. Solo para la cifra principal de
   una pantalla interior que necesite destacar sobre otras tarjetas (cuenta, ETF, colchón). En Inicio la cifra principal
   va al aire, en `Portada`, y en la pantalla del patrimonio también (`Portada` en `displaySmall`): es la misma cifra y
   se ve igual, con los mismos colores de cuentas y cartera que no se podrían pintar sobre el verde.
5. **Lo que flota** (hojas, diálogos, aviso): la superficie de las tarjetas sobre un velo `scrim` al 42 %.

## Iconografía

77 iconos propios en `res/drawable/ic_*.xml`, generados con el mismo sistema:

- Rejilla de 24 × 24 con 2 dp de margen (zona viva de 20 × 20).
- Trazo de 1,75 dp, extremos y uniones redondos, sin relleno. Solo los puntos pequeños (ojos, puntos del
  calendario) van rellenos.
- Formas simples, de frente, sin perspectiva. Rectángulos con radio 2–3; círculos enteros.
- Un icono por idea. Las 32 categorías tienen el suyo (carro, tenedor y cuchillo, edificio, rayo, sofá, móvil,
  escudo, tren, coche, avión de papel, bolsa, camiseta, destellos, entrada, pesa, reproducir, regalo, cruz, libro,
  huella, papel con %, recibo, billete, mensaje con €, maletín, corazón, monedas, paquete, brote, flechas cruzadas,
  bandeja, tres puntos) y «Resto» lleva cuatro cuadros.
- Tamaños: 22 dp en la barra de pestañas, 18 en una `CabeceraSeccion`, 16 en etiquetas y chevrons, y el 52 % del lado
  dentro de `IconoCirculo`.
- **Toda cabecera de tarjeta lleva su icono**, también las de Inicio, y la misma tarjeta lleva el mismo icono y el mismo
  subtítulo donde salga («Cómo va la bolsa», monedas, en Inicio y en Cartera). En Inicio: Cómo va la bolsa
  `ic_cat_intereses`, Destacado `ic_avisos`, Este mes `ic_movimientos`, Próximos cargos `ic_calendario`, Cuentas
  `ic_cuentas`, Cuenta conjunta `ic_inicio`, Objetivos `ic_objetivo_meta`, Vuestro colchón `ic_objetivo_colchon`,
  Evolución `ic_grafico`, Reparto `ic_cartera`, Ganancia por ETF `ic_grafico`, Por ETF `ic_cat_inversion`. Las tarjetas
  que son una sola fila (un aviso pendiente, la invitación a crear un objetivo) llevan su `IconoCirculo` en vez de
  cabecera.
- Un icono delante de un texto que se puede partir en dos líneas va arriba y centrado en la primera línea, no en medio
  del bloque: fila con `Alignment.Top` y `Modifier.alineadoConPrimeraLinea(estiloDelTexto, ladoDelIcono)`, que sigue a
  la letra grande.
- Color: el de su significado o la tinta secundaria. Un icono que significa algo lleva `contentDescription`; uno que
  acompaña a un texto, `null`.

Los genera `herramientas/diseno/iconos.py`: para añadir uno se escribe su entrada (sus trazos con las mismas
reglas), se ejecuta y se comprueba en la foto `dis-iconos` junto a los demás. Las fuentes, igual, con
`herramientas/diseno/fuentes.py`.

El icono de la app (`mipmap-anydpi/ic_launcher.xml`) es adaptativo: fondo en degradado pino
(`ic_launcher_fondo`), dos aros blancos que se cruzan (`ic_launcher_frente`, el de la derecha en verde muy claro y
detrás) y una versión de un color para los iconos temáticos de Android 13 o posterior (`ic_launcher_mono`). Android
12 o posterior arranca con su pantalla de arranque en `@color/arranque_fondo` y los aros (`values-v31/themes.xml` y
`values-night-v31/themes.xml`); el bloqueo usa el mismo verde, así que no hay salto.

## Gráficos

Los de `ui/graficos/`, siempre. Reglas comunes:

- **Rejilla de líneas finísimas** en `trazo`, sin discontinuas; ejes en `labelSmall`, tinta secundaria, a la derecha.
  Tres marcas como mucho.
- **Líneas suaves** (`curva()`: cada tramo pasa por el punto medio entre dos días, sin pasarse de lo que hubo), de
  2,25 dp, con un degradado debajo del 22 % al 0 % de su color. La serie de referencia (lo aportado) va discontinua y
  sin área. En los gráficos de la cartera (la evolución de Inicio y «Aportado y valor») es siempre la misma: lo que
  valía la cartera al empezar el periodo más lo aportado en él (`SerieEvolucion.deLoAportado`), con la leyenda
  «Valor» y «Aportado», para que la distancia entre las dos líneas sea lo que ha hecho la bolsa. Lo invertido desde
  siempre es una cifra suelta (la cabecera de Cartera, la portada), no una línea.
- **Barras** con las puntas redondas; la elegida entera y las demás al 30 %.
- **Donut** de 11 % de grosor con huecos de 2,4° entre porciones; la elegida, más gruesa. En el centro, la cifra en
  `headlineSmall` (Inter Display).
- **Animación de entrada**: se dibujan en `Movimiento.GRAFICO` (900 ms) con la curva de llegada; las barras crecen de
  izquierda a derecha, un poco escalonadas. Solo la primera vez y al cambiar los datos, nunca en bucle.
- **Tocar y arrastrar** elige el día más cercano, con una guía vertical y un punto; cada día nuevo da un toque háptico
  muy leve.
- **Colores**: el de cada cosa, el mismo en todas las pantallas (ver *Un nombre y un color por cosa*): el patrimonio en
  `patrimonio` (tinta), la cartera en `cartera` (pino), las cuentas en `cuentas` (salvia) y lo aportado en `aportado`
  (ámbar); un saldo sin más, en `primary`; las de reparto en `Conjunta.colores.serie(i)`; ingresos y gastos en
  `positivo` y `negativo`. Cada serie tiene su nombre en la leyenda.
- **Lo que ha cambiado en el periodo**, en una frase en tinta debajo de la cifra (`textoCambio`), nunca en
  `ChipVariacion`. Si la cifra del último día ya está grande encima (la portada de Inicio o de Patrimonio),
  `TarjetaEvolucion(cifraGrande = false)` la pone pequeña: no se repite en grande.
- **Para lectores de pantalla**, cada gráfico lleva una descripción con lo que enseña (inicio, fin, máximo y mínimo).
- **Con los importes ocultos** se queda la forma y desaparecen las cifras de los ejes.

## Movimiento

Emparejar: los dos aros (uno por móvil) se acercan con cada paso de Nearby y se cruzan al terminar, con una marca de hecho en el cruce (`ArosEmparejar`); solo se mueven cuando avanza el emparejamiento. Bloqueo, primer arranque y app: fundido de `MEDIO` al pasar de uno a otro (`MainActivity`). Un aviso que deshace algo sobre muchos movimientos sigue 10 s a la vista (tiempo suficiente para TalkBack, WCAG 2.2.1).

Duraciones y curvas en `Movimiento`:

| Token | Valor | Para qué |
| --- | --- | --- |
| `Movimiento.CORTO` | 120 ms | Un color que cambia, un chip que se marca, lo que se va |
| `Movimiento.MEDIO` | 220 ms | Un fundido entre contenidos, la pastilla del `Segmentado`, cambiar de vista |
| `Movimiento.LARGO` | 340 ms | Entrar y salir de una pantalla interior |
| `Movimiento.GRAFICO` | 900 ms | Un gráfico o una barra que se dibujan al aparecer |
| `Movimiento.Llegada` | `cubic(0.2, 0, 0, 1)` | Lo que llega: rápido al principio, se posa despacio |
| `Movimiento.Salida` | `cubic(0.3, 0, 1, 1)` | Lo que se va: arranca despacio y se acelera |
| `Movimiento.Estandar` | `cubic(0.2, 0, 0, 1)` | Lo que cambia de sitio sin salir |

Qué se anima:

- **Entre pestañas**: la que se va desaparece en 90 ms; la que llega aparece con un leve acercamiento (98,5 % → 100 %)
  en 220 ms. Nada se desliza: son hermanas.
- **Pantalla interior**: entra desde la derecha (un octavo de pantalla) mientras aparece; la de debajo se aparta a la
  izquierda y se apaga. Al volver, al revés. Con `ConInterior(interior, principal = { … }, pantalla = { … })`; el
  estado que tiene que sobrevivir (posición de la lista, lo calculado) se recuerda fuera.
- **Cambiar de vista**: fundido de 220 ms del contenido; la pastilla del selector se desliza.
- **La barra de pestañas**: el indicador se desliza con un muelle suave.
- **Pulsar una tarjeta o una baldosa**: se hunde al 98,5 % (97 % una baldosa) mientras el dedo está encima
  (`Modifier.pulsable`).
- **La cifra de la portada** cambia con un fundido cuando cambia (otra vista, otro día).
- **El bloqueo**: los dos aros llegan cada uno desde su lado hasta cruzarse; el nombre y el botón aparecen después.
  Es el único movimiento que no responde a un gesto.

Qué no se anima: las listas al desplazarse, los textos que se actualizan solos (la frescura), los números (no hay
contadores que suben), los esqueletos más allá de su brillo, nada en bucle salvo el brillo del esqueleto y el
indicador de actualizar.

Con las animaciones del móvil quitadas (`animacionesReducidas()`), el bloqueo sale ya montado, el esqueleto no brilla y
las tarjetas no se hunden.

## Estados vacíos y de carga

- **Mientras carga, esqueleto; nunca un spinner ni ceros.** `Cargando()` para una pantalla, `Cargando(compacto =
  true)` para un trozo de tarjeta, y para algo con forma propia, un `Esqueleto { Hueso(…) }` con la misma forma que lo
  que va a llegar (ver `EsqueletoInicio`). El brillo cruza todos los huesos a la vez.
- **Vacío solo cuando se sabe que no hay.** `EstadoVacio(titulo, texto, accion = "Conectar banco" to { … })`: los aros
  (o el icono de lo que falta) en su baldosa, un título que dice qué pasa, un texto que dice qué hacer y, si se puede
  hacer desde ahí, el botón. `compacto = true` dentro de una tarjeta.
- **Errores**: en la tarjeta o fila afectada, en `atencion` o `negativo` según lo grave, con lo que pasa y cómo se
  arregla. Sin pedir perdón y sin signos de exclamación.

## Hápticos

Además de la tabla: encender o apagar un interruptor da `ToggleOn` / `ToggleOff`, y confirmar que el código de emparejamiento coincide da `Confirm`.

Pocos y suaves, con `LocalHapticFeedback`:

| Cuándo | Tipo |
| --- | --- |
| Cambiar de pestaña o de opción en un `Segmentado` | `SegmentTick` |
| Cada día nuevo al arrastrar sobre un gráfico | `SegmentFrequentTick` |
| Ocultar o mostrar los importes | `ToggleOn` / `ToggleOff` |
| Soltar para actualizar | `GestureThresholdActivate` |
| Confirmar algo que borra | `Confirm` (en `DialogoConfirmar`, a cargo de quien lo usa) |

Nada de vibraciones al llegar datos, al terminar una lectura ni en errores.

## Accesibilidad

- **48 dp** de alto para todo lo que se toca (`heightIn(min = 48.dp)`); filas de lista de 64 dp.
- **Letra grande**: se comprueba al 130 % (`dis-inicio-letra-130` y, en cada pasada de las pruebas, Inicio entero en las
  cuatro vistas, vuestro patrimonio, la cuenta conjunta y la pantalla de un ETF con `CifrasConLetraGrandeTest`, que falla si una cifra no cabe, acaba en «…» o se parte). Nada de alturas fijas con texto; las cifras
  grandes se encogen solas, los nombres de las pestañas también; el resto se parte en dos líneas.
- **TalkBack**: encabezados con `semantics { heading() }` (ya lo hacen `CabeceraSeccion`, `TituloPantalla` y la
  cabecera de cada pestaña); filas con `mergeDescendants`; `contentDescription` en iconos que significan algo y en
  gráficos; las pestañas son `Role.Tab`, las opciones de un `Segmentado` son `Role.RadioButton` con su estado.
- **Nada solo por color**: signo, flecha, marca de verificación o palabra.
- **Contraste AA** en los dos temas (tabla de arriba).
- **Animaciones reducidas** respetadas (ver *Movimiento*).

Arrastrar por un gráfico solo cambia de día al pasar a otro; nunca suelta el elegido (tocarlo otra vez, sí). Lo que va
encima del gráfico va en `SinEncoger(datos)`, para que el gráfico no se mueva bajo el dedo; si arrastrar cambia algo de
más arriba (el calendario), se pone al soltar (`alArrastrar`). Una cifra que sigue al dedo no funde.

## Hojas, diálogos y avisos

- **Hoja inferior** (`HojaInferior(alCerrar, titulo) { … }`) para todo lo que tiene contenido: el detalle de un
  movimiento, elegir de una lista, un formulario corto. Se abre entera, con asa, en la superficie de las tarjetas.
- **Diálogo** (`DialogoConfirmar(titulo, texto, confirmar, alConfirmar, cancelar, alCancelar, destructivo)`) solo para
  confirmar algo sin vuelta atrás. El botón dice el verbo («Borrar»), nunca «Aceptar».
- **Aviso** (`AvisoBreve(texto, accion = "Deshacer" to { … })`) para decir lo que acaba de pasar, abajo, encima de la
  barra de pestañas; quien lo pinta lo quita a los 4 s (o al tocar la acción).

`HojaInferior(desplazable = true)` para las hojas con formulario y sin lista perezosa: con la letra grande en un móvil
pequeño, el botón de abajo sigue alcanzándose.

## Componentes

### Tarjeta

```kotlin
Tarjeta(alTocar = { abrir() }) {
    CabeceraSeccion("Cuentas", icono = R.drawable.ic_cuentas, accion = { TextButton(onClick = gestionar) { Text("Gestionar") } })
    FilaDato("Saldo hoy", saldo.formatear())
}
```

`relleno = 0.dp` cuando las filas llegan al borde (listas que se tocan): entonces cada fila lleva
`padding(horizontal = Espacio.relleno)` y los `Separador` empiezan donde el texto. Así el título y el texto de todas
las tarjetas de una pantalla caen en la misma vertical (a 20 dp del borde de la tarjeta): una tarjeta con otro relleno
se nota en cuanto hay dos seguidas.

La tarjeta pone su contenido en tinta (`LocalContentColor` = `onSurface`), como una `Surface`: un `Text` sin color
dentro de una tarjeta se lee igual sobre el lienzo, en una hoja o en un diálogo. Fuera de una tarjeta, sobre el lienzo,
un título o una cifra fijan su color (`onSurface`): sin él heredan el de lo que los envuelve, y en oscuro salía negro
sobre negro (el nombre de una cuenta en su pantalla).

`CabeceraSeccion` mide lo que su título si no tiene acción, y 32 dp si la tiene (para centrar título y botón). Su
título es lo único en seminegrita de la cabecera; el subtítulo, en `bodySmall` y tinta secundaria.

### Portada (la cifra protagonista)

```kotlin
Portada(
    etiqueta = stringResource(R.string.diseno_patrimonio_de, nombreVista),
    cifra = cifras.patrimonio.enPantalla(),
    alTocar = { abrirPatrimonio() },
    accion = stringResource(R.string.inicio_ver_patrimonio),
) {
    ComposicionPatrimonio(cuentas = cifras.efectivo, cartera = cifras.valor) {
        ChipVariacion(cifras.ganancia, cifras.rentabilidad)   // la ganancia es de la cartera: con ella
    }
}
```

En pantallas interiores, `estilo = MaterialTheme.typography.displaySmall`. Lo de debajo de la cifra explica la cifra: si
es un cambio, en una frase (`textoCambio`); si es una ganancia, solo la de la cartera y junto a «Cartera».

### Panel de tinta

```kotlin
TarjetaDestacada {
    Text(stringResource(R.string.etf_valor), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.8f))
    TextoImporte(valor.formatear(), estilo = MaterialTheme.typography.displaySmall)
    ChipVariacion(ganancia, rentabilidad, sobreDestacado = true)   // la ganancia de un ETF
}
```

Sobre el panel de una cuenta, lo que ha cambiado el saldo va en una frase (`textoCambio`), no en `ChipVariacion`.

### Cifras

```kotlin
TextoImporte(total.formatear(), estilo = MaterialTheme.typography.headlineSmall, color = Conjunta.colores.negativo)
FilaDato("Lo más bajo", minimo.formatear(), destacada = true)
ChipVariacion(ganancia, rentabilidad)
```

`FilaDato` normal: etiqueta en `bodyMedium` y tinta secundaria, valor en `bodyMedium` 500. `destacada` (un total, la
fila que importa): etiqueta en `titleSmall` y en tinta, valor en `titleMedium` 600. Una sola destacada por bloque.

### Baldosas

```kotlin
Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
    Column(
        Modifier.weight(1f).fillMaxHeight().clip(MaterialTheme.shapes.medium).background(colorBaldosa())
            .padding(horizontal = Espacio.m, vertical = 14.dp),
    ) { … }
}
```

Las que se tocan: `Modifier.pulsable(interaccion, 0.97f).clickable(interaccion, ripple(), role = Role.Button, …)`
(ver `Baldosa` en `movimientos/GraficosMovimientos.kt`).

### Elegir

```kotlin
SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, app.preferencias::elegirVista)
Segmentado(listOf("Por ETF", "Por índice"), modo.ordinal, { modo = ModoReparto.entries[it] })
SelectorPeriodo(periodo) { periodo = it }        // 1M / 3M / 1A / Todo
ChipOpcion("Este año", elegida = periodo == ANO, alElegir = { periodo = ANO })   // para listas largas de filtros
```

`Segmentado` para 2–4 opciones hermanas que caben en una línea; `ChipOpcion` para filtros que se desplazan o se
combinan.

### Ayuda y botones con borde

```kotlin
AyudaPlegada(stringResource(R.string.mercado_nota))                                // «(i) Cómo se cuenta»
AyudaPlegada(texto, etiqueta = "¿Lo invertido es un gasto?")
BotonContorno(onClick = abrir, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Abrir el ajuste del móvil") }
```

Un texto de ayuda que es siempre el mismo («Lo invertido no es un gasto…», «El porcentaje de cada ETF es…», «El TER ya va
descontado…») no se repite cada día en la tarjeta: va plegado detrás de su (i), que dice de qué trata y lo despliega
al tocarla. Lo que cambia con los datos (un aviso, lo que falta) sí se dice entero.

El botón con borde es `BotonContorno`, nunca `OutlinedButton` a pelo: el de Material lleva el texto en la tinta
secundaria, que en oscuro parece un botón apagado. El nuestro lo lleva en el pino. Una acción secundaria dentro de una
hoja (crear una regla, volver a la automática) es un enlace (`TextButton`, pino, con su icono), no un botón grande: lo
principal de la hoja es la fila que se toca.

### Iconos y categorías

```kotlin
IconoCirculo(R.drawable.ic_info, Conjunta.colores.atencion, tamano = 40.dp)
IconoCategoria(movimiento.categoria, tamano = 40.dp)
```

### Progreso

```kotlin
BarraProgreso(gastado / limite, colorPresupuesto(estado))
```

### Volver y pantallas interiores

```kotlin
PantallaInterior(volverA = stringResource(R.string.inicio), alVolver = alVolver, titulo = "Recibos") { … }
// o, a mano:
BackHandler(onBack = alVolver)
BotonVolver(stringResource(R.string.inicio), alVolver)
```

Para que la pantalla entre y salga con la transición del sistema, quien la abre usa `ConInterior`.

Con una pantalla interior abierta, la cabecera de la pestaña se aparta (se pliega hacia arriba): la interior ya dice a
dónde se vuelve y cuál es su título, y el nombre de la pestaña encima sobraría. `ConInterior` lo avisa solo; una
pestaña que lleve sus interiores a su manera llama a `AvisarInterior(abierto)` fuera de cualquier lista.

### Vacío y carga

```kotlin
if (lista == null) Cargando() else if (lista.isEmpty()) EstadoVacio(titulo, texto, accion = etiqueta to accion)
```

La ilustración por defecto de `EstadoVacio` son los dos aros del logo (el de la derecha detrás y más claro) sobre su
baldosa; con `icono`, el icono de lo que falta.


### Encender y apagar

```kotlin
FilaInterruptor("Ocultar los importes de Inicio", encendido = ocultos, alCambiar = { … }, ayuda = "Para abrir la app delante de otros.", icono = R.drawable.ic_importes_ocultos)
Interruptor(encendido, alCambiar = { … }, Modifier.semantics { contentDescription = nombre })
```

El interruptor de la marca (`componentes/Interruptores.kt`): encendido, pista pino y marca de hecho dentro; apagado, pista de baldosa con borde. Una fila de ajustes es entera el interruptor (`Role.Switch`, 48 dp). Da los toques `ToggleOn` / `ToggleOff`.

### Formularios cortos

```kotlin
DialogoFormulario(titulo, confirmar = "Guardar", alConfirmar = { … }, cancelar = "Cancelar", alCancelar = { … }, activo = valido) { Text(ayuda); OutlinedTextField(…) }
```

Para escribir algo corto que se guarda de una vez (una clave, una dirección). Un botón que se apaga mientras falta algo
dice debajo qué falta («Escribe los dos nombres para seguir»), como en el primer arranque: nunca un botón gris sin
explicación. Mismo aspecto que `DialogoConfirmar`. El teclado no es fiable dentro de una `ModalBottomSheet` con varios campos; con uno solo, `HojaInferior` con el campo enfocado.

### Avisos que se quedan

```kotlin
BandaAviso(texto, titulo = "El saldo no cuadra con los movimientos")                 // ámbar
BandaAviso(texto, gravedad = Gravedad.INFORMACION, accion = "Reintentar" to { … })
PastillaEnCurso("Leyendo los bancos…", activo = true)
```

`componentes/Avisos.kt`: un aviso que se queda en pantalla, siempre con icono y texto (nunca solo color), en ámbar, rojo o información. Su título va en `titleSmall` 600 y en el color del aviso. `PastillaEnCurso` dice que algo está pasando, con un punto que late.

### Líneas de referencia en un gráfico

```kotlin
GraficoLineas(fechas, lineas, seleccion, alSeleccionar, descripcion, referencias = listOf(0L))   // el cero marcado
```

Líneas de lado a lado, más firmes que la rejilla, sin punto y siempre dentro de la escala.

### Filas de movimientos

```kotlin
CabeceraDia(fecha, total = conSigno(neto))
FilaMovimiento(m, cuenta, anotacion, Modifier.tramoDeTarjeta(primera = i == 0, ultima = i == ultimo)) { abrir(m) }
```

En `movimientos/PiezasLista.kt`: un movimiento se ve igual en todas las listas (64 dp, icono de 40, importe a la derecha con cifras de ancho fijo, traspaso e inversión sin color). `tramoDeTarjeta` deja que una lista perezosa pinte fila a fila su trozo de tarjeta. En Cartera, `MarcaEtf` (el ticker sobre una baldosa del color de su serie) y `GananciaDeFila` están en `cartera/PiezasCartera.kt`.

### Menús

```kotlin
GrupoMenu("Datos", listOf(EntradaMenu("Sincronizar", "Emparejado con el móvil de Luis", R.drawable.ic_sincronizar) { abrir() }))
```

Cada fila: icono en su baldosa de 40, nombre en `bodyLarge` 500 (un menú entero en seminegrita pesa demasiado), su
estado debajo en tinta secundaria (en ámbar y con icono si pide atención) y el chevron. 68 dp de alto como mínimo.

### Widgets

Los widgets no son Compose: copian a mano los tokens en `colors_escritorio.xml` (claro y noche) y usan la letra del sistema, porque `RemoteViews` no carga fuentes propias. El logo es el mismo que el icono de la app. Las cifras van como en Inicio: lo gastado con su `−` y en `negativo`, lo ingresado con su `+` y en `positivo`.

## Inicio sin repeticiones

Inicio se mira a diario: cada cosa sale una vez, en la tarjeta que le toca.

- **Destacado no repite lo que dice otra tarjeta a la vista** (`sinRepetir`): con «Este mes», ni la previsión del
  presupuesto del gasto total ni lo invertido; con «Próximos cargos», ni la cuenta que se quedaría en negativo que su
  pie ya avisa. Si esa otra tarjeta está oculta, el destacado sí sale.
- **La evolución no repite en grande la cifra de la portada**: su valor va pequeño (`cifraGrande = false`).
- **Una vista que no puede tener cartera (la conjunta) no pinta tarjetas de cartera**, ni un aviso de que no la tiene;
  una que puede tenerla y aún no tiene ETF lleva un solo aviso, en el sitio de la primera.
- **Las explicaciones fijas, plegadas** detrás de su (i) (`AyudaPlegada`).
- **Lo pendiente no tapa la cifra**: en Cartera, el resumen va arriba y lo que espera una decisión, debajo, plegado en
  una línea en ámbar sobre `atencionSuave` («2 cosas por decidir · Ver», «1 cosa por decidir» en singular, con el
  icono (i) y el chevron), que despliega ahí mismo sus tarjetas (`PorDecidir`); es un botón con su estado (plegado o
  desplegado) y sin nada pendiente no sale. El aviso de Inicio («Pendiente en Cartera») dice lo mismo con las mismas
  palabras y la misma cuenta, y abre Cartera con lo pendiente desplegado. Con un posible split no se pliega y la línea lo
  nombra («Posible split · 2 cosas por decidir»). Lo que no pide nada (planes iguales de los que la app ya eligió cuál
  sigue) no cuenta: si es lo único, la línea va en gris sobre la baldosa («1 plan dado por terminado · Ver»).
- **La conjunta, en bruto**: «Entra» dice qué llega de vuestras cuentas (traspasos) y qué de fuera, que es lo que explica
  que no dé lo mismo que «Este mes», que no cuenta los traspasos. En la vista conjunta va en lugar de «Este mes», con su
  presupuesto: el mismo mes no se cuenta dos veces. Su «Saldo hoy» solo sale si «Cuentas» está oculta.
- **Cada cifra de la cartera, en una tarjeta**: con «Por ETF» a la vista el reparto va en tantos por ciento y su centro
  dice cuántos ETF hay (el valor de la cartera ya lo dice la portada); con «Ganancia o pérdida por ETF» a la vista, «Por
  ETF» no repite la ganancia. Si la otra está oculta, la cifra vuelve.
- **Inicio corto de fábrica**: patrimonio, «Este mes», «Destacado», «Próximos cargos», «Cuentas» y «Cuenta conjunta»; lo
  demás, en su sitio y oculto, se enseña en Personalizar, cuyo editor dice cuántas hay ocultas («Hay 7 ocultas: se
  enseñan con su interruptor.»).
- **Una sola cuenta sin cartera no se repite**: en una vista sin cartera con una sola cuenta (la conjunta con su
  Ibercaja), el patrimonio ya es su saldo y «Cuentas» no sale, salvo que esa cuenta tenga algo que avisar; la portada
  abre entonces la pantalla de esa cuenta.

## Cómo pasar una pantalla al sistema nuevo

1. Quitar los colores a pelo y los `MaterialTheme.colorScheme.*Container` usados como fondo de bloques: tarjetas con
   `Tarjeta`, bloques con `colorBaldosa()`, separadores con `Separador()`.
2. Cambiar `SegmentedButton`, `FilterChip`, `TopAppBar`, `HorizontalDivider` y `LinearProgressIndicator` por
   `Segmentado`, `ChipOpcion`, cabecera propia, `Separador` y `BarraProgreso`.
3. La cifra principal, con `Portada` (o `TarjetaDestacada` + `TextoImporte` en `displaySmall`). Las cifras de
   baldosa, con `TextoImporte` en `headlineSmall`.
4. Rellenos: tarjetas con el de serie (`Espacio.relleno`); márgenes de pantalla `Espacio.margen`; entre tarjetas
   `Espacio.entreTarjetas`.
5. Iconos de cabecera en tinta secundaria (lo hace `CabeceraSeccion`); `IconoCirculo` en vez de círculos propios.
6. Hojas y diálogos con `HojaInferior` y `DialogoConfirmar`; avisos con `AvisoBreve`.
7. Pantallas interiores con `ConInterior` desde quien las abre.
8. Mirar las fotos en claro, en oscuro y con la letra al 130 % (`LetraGrande` en `CapturasRedisenoTest`).

## Lo que no se hace

- Sombras, degradados de adorno, brillos, cristal esmerilado.
- Más de una cifra protagonista por pantalla.
- Texto sobre fondos de color salvo el panel de tinta y el bloqueo.
- Emojis, signos de exclamación, mayúsculas sostenidas.
- Iconos de Material ni de ninguna biblioteca: solo los de `res/drawable`, con estas reglas.
- Animaciones que no responden a nada (salvo el arranque).

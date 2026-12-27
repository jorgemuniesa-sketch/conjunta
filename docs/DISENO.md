# Diseño de Cartera conjunta

La guía visual de la app: el sistema «Dos tintas». Lo que no esté aquí se resuelve con lo más parecido que sí esté; si de
verdad falta algo, se añade aquí y en `ui/` antes de pintarlo a mano en una pantalla. Las cifras y las reglas de dinero las
dice `docs/PLAN.md`; esta guía dice cómo se ven y cómo se cuentan.

## La idea

Dos personas, dos tintas. Lo de la primera se imprime en azul, lo de la segunda en naranja y, donde se pisan, sale el
ciruela de lo que es de los dos. Todo lo demás es papel y tinta negra, como un libro de cuentas.

- **Papel.** Nada de tarjetas, baldosas, sombras ni degradados. Una pantalla es una hoja: secciones que abren con su título
  sobre una raya de tinta de borde a borde, y filas separadas por líneas finas.
- **Una frase primero.** Cada pantalla abre diciendo lo que pasa, con lo que importa en negrita: «Este mes habéis gastado
  **1.234,50 €**, 210 € menos que en noviembre». La cifra va dentro de la frase, no en un recuadro con su etiqueta.
- **Los importes, en una columna.** A la derecha, tras una línea vertical, siempre en el mismo sitio: se leen de arriba
  abajo sin buscar.
- **Un signo.** Los dos círculos que se pisan dicen de quién es algo: se rellena la parte que toca y lo demás queda en
  hueco. Es el icono, el selector de vista, el dibujo de emparejar y lo que lleva delante cada cuenta. No se usa de adorno.
- **La app se tiñe de lo que se mira.** En la vista de una persona, los botones, las barras y los gráficos van en su tinta;
  en la conjunta, en ciruela; en el total, en negro.

## Reglas

1. **Una cosa importante por pantalla**, y es la frase. Nada a su lado compite con ella.
2. **El color dice de quién.** El verde y el rojo solo dicen lo que gana o pierde la cartera (y el rojo, además, una cuenta
   en negativo, un error o borrar). Gastar no es un error ni cobrar un premio: ingresos y gastos van en tinta con su signo.
3. **Lo que espera algo de vosotros va en ciruela** (`atencion`): un permiso que caduca, un movimiento por revisar. Lo dice
   también el texto.
4. **Cada cosa se dice una vez** y en un solo sitio. Una explicación que siempre es la misma va plegada (`AyudaPlegada`).
5. **Menos texto.** Una frase corta mejor que un párrafo; un botón que hace las dos cosas mejor que explicar cuál tocar.
   «Emparejar» busca por Bluetooth y por la wifi a la vez: no hay que elegir.
6. **Nada por debajo de 13 sp** ni en gris más claro que `onSurfaceVariant`.
7. **Lo mismo se ve igual**: un importe, una fecha, una fila y una vuelta atrás se pintan siempre con el mismo componente.
8. **Accesible de serie**: 48 dp para tocar, AA en los dos temas, la letra al 130 % sin cortes, encabezados marcados y nada
   que dependa solo del color.

## Dónde está

`app/src/main/java/es/carteraconjunta/app/ui/`:

| Archivo | Qué hay |
| --- | --- |
| `Colores.kt` | Las tintas (`tintaDe`), el esquema de Material de cada vista (`esquemaDe`) y `Conjunta.colores` |
| `Tema.kt` | `TemaConjunta`, letras (`LetraTexto`, `LetraCenida`), escala, formas, `Espacio` y `Movimiento` |
| `componentes/Frase.kt` | `Frase`, `conNegritas`, `FilaLibro`, `Dato`, `Cifras`, `Tira`, `lineaDeLibro`, `ImporteDeFila` |
| `componentes/Componentes.kt` | `Seccion`, `CabeceraSeccion`, `Raya`, `Tarjeta`, `aSangre`, `SelectorVista`, `Segmentado`, `ChipOpcion`, `BarraProgreso`, `BarraComposicion`, `ChipVariacion`, `BotonVolver` |
| `componentes/Circulos.kt` | `Circulos`, `CirculosDeFila`, `LogoConjunta`, `dosCirculos`, `vistaDe` |
| `componentes/Menu.kt` | `PantallaInterior`, `CabeceraInterior`, `GrupoMenu`, `FilaMenu`, `Entrar` |
| `componentes/Avisos.kt` | `BandaAviso`, `BandaPendiente`, `PastillaEnCurso` |
| `componentes/Botones.kt`, `Interruptores.kt` | `Boton`, `BotonContorno`, `BotonTexto`, `FilaInterruptor`, `InterruptorDeLibro` |
| `componentes/Hojas.kt` | `HojaInferior`, `DialogoConfirmar`, `DialogoFormulario`, `AvisoBreve` |
| `componentes/Ventana.kt` | `Ventana`: la app como una hoja centrada, con los lados apartados |
| `componentes/Cifras.kt`, `Importes.kt` | `TextoImporte`, `enPantalla()`, `importeEnPantalla()` |
| `componentes/Transiciones.kt` | `ConInterior`, `CabeceraDePestana` |
| `componentes/Calculo.kt`, `EstadoVacio.kt` | `Cargando`, `Esqueleto`, `EstadoVacio`, `animacionesReducidas` |
| `graficos/` | `GraficoLineas`, `GraficoBarras`, `TarjetaEvolucion`, `SelectorPeriodo`, `textoCambio` |

`CapturasDosTintasTest` (fotos `tintas-*`) recorre toda la app con datos inventados; es lo primero que hay que mirar tras
cambiar algo de aquí.

## Color

Todos salen del tema: `MaterialTheme.colorScheme.*` o `Conjunta.colores.*`. Nunca un `Color(0x…)` en una pantalla.

| | Claro | Oscuro | Para qué |
| --- | --- | --- | --- |
| Papel (`background`) | `#FFFFFF` | `#101116` | Todas las pantallas |
| Tinta (`onSurface`, `raya`) | `#15171C` | `#EFF0F3` | Texto, rayas, ejes |
| Gris (`onSurfaceVariant`) | `#5C606B` | `#A9ADB8` | Lo secundario |
| Línea (`trazo`) | `#E1E4EA` | `#282B34` | Entre filas y la columna de importes |
| Hueco (`hueco`) | `#D9DBE1` | `#363A45` | El círculo que no toca, lo que falta en una barra |
| Persona 1 (`uno`) | `#2453D6` | `#7EA2FF` | Su círculo y su vista |
| Persona 2 (`dos`) | `#F08A24` | `#FFA24D` | Su círculo y su vista (para texto y botones, `#A94E08` en claro) |
| Los dos (`ambos`) | `#54274F` | `#8E4A86` | Lo que se pisan los círculos |
| Atención (`atencion`) | `#6B2C64` | `#D7A3D0` | Lo que espera una decisión |
| Gana (`positivo`) | `#0C7A4D` | `#5FD39C` | Solo la cartera |
| Pierde (`negativo`) | `#C02A2A` | `#FF8A80` | La cartera, un saldo bajo cero, un error, borrar |

Si en el móvil se ha pedido más contraste (Android 14, *Accesibilidad*), los grises se acercan a la tinta y las líneas y los
bordes se oscurecen; las tintas no cambian. `ContrasteTest` comprueba que todo lo que se lee llega a AA en las cuatro vistas.

`primary` es la tinta de la vista que se mira. Los contrastes están en `Colores.kt`; el naranja vivo no llega a AA sobre el
papel, así que solo va en dibujos y con letra en tinta encima. Un reparto usa `Conjunta.colores.serie(i)`: la tinta de la
vista cada vez más clara, nunca una paleta de colores.

## Letra

**Archivo** (OFL, `res/font/`), en dos anchos. La **ceñida** (`LetraCenida`) para las frases, los títulos y las cifras
grandes, en dos pesos: fino lo que se dice, negrita lo que importa. La **normal** (`LetraTexto`) para filas y textos, con
cifras de ancho fijo. Las genera `herramientas/diseno/fuentes.py`.

| Estilo | sp | Para qué |
| --- | --- | --- |
| `displayLarge` · `Medium` · `Small` | 48 · 40 · 34 | La única cifra enorme (un movimiento, el código de emparejar), la bienvenida |
| `headlineLarge` | 30 | La frase de una pantalla (`Frase`) |
| `headlineMedium` | 25 | Una frase dentro de una pantalla |
| `headlineSmall` | 22 | Las cifras de `Cifras` |
| `titleLarge` | 24 | El título de una pantalla, en la cabecera |
| `titleMedium` | 19 | El título de una sección, sobre su raya |
| `titleSmall` | 16 | El nombre de una fila y su importe |
| `bodyLarge` · `Medium` · `Small` | 16 · 15 · 14 | Texto corrido, lo de debajo de una frase, el detalle de una fila |
| `labelLarge` · `Medium` · `Small` | 15 · 14 · 13 | Botones, etiquetas, ejes |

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
- **Una ganancia o una pérdida** de la cartera va con signo, flecha y color (`ChipVariacion`, `GananciaDeFila`). Un
  cambio de saldo o de patrimonio, no: va en una frase en gris (`textoCambio`), sin color ni tanto por ciento, porque lleva
  dentro lo que se cobra y lo que se aporta. Un cambio de cero no lleva signo.
- **Aproximado** con `≈` delante y leído «unos …».
- **La misma fecha de inicio en todas**: un «desde el …» de lo que ha cambiado el patrimonio es siempre el primer día del
  que se sabe todo. Lo que cuenta desde el principio de la cartera no lleva fecha: es «en total».
- **Lo ganado al vender va aparte** («Ganado al vender»), solo si se ha vendido.

## Nombres

| Cosa | Se llama |
| --- | --- |
| Lo que hay en los bancos | «Cuentas» (nunca «Efectivo», que es la categoría del cajero) |
| Lo que valen los ETF | «Cartera» |
| Las dos cosas juntas | «Patrimonio» |
| Lo metido en ETF | «Aportado» en un gráfico, «Invertido» como cifra de un mes |
| Lo que ha cambiado el saldo de la conjunta | «Diferencia» (nunca «Queda») |
| Un archivo con los datos | «Copia» (se guarda y se recupera) |

La app habla a los dos: «vuestras cuentas», «Tocad», «Volved a probar». Lo que es de quien usa el móvil se dice «este móvil»
o con su nombre. Un botón se llama como lo que hace, y en el otro móvil se llama igual. Un fallo dice qué ha pasado y qué
hacer, sin pedir perdón ni signos de exclamación.

## La hoja

- **Margen** de 20 dp a los lados (`Espacio.margen`): todo empieza en la misma vertical. Las rayas, las filas y los gráficos
  cruzan el margen hasta el borde (`Modifier.aSangre()`).
- **Entre secciones**, 36 dp (24 en Ajustes); el resto, en la rejilla de 4.
- **A escuadra.** Solo se redondea lo que se toca o flota: botones y campos (8 dp), hojas y diálogos (16).
- **640 dp de ancho como mucho** (`Ventana`): con el móvil tumbado o en una tableta la hoja va centrada, y la cámara y las
  barras de los lados se apartan para todo a la vez. Con el teclado abierto, lo de en medio se acorta y el campo y su botón
  siguen a la vista: lo hace el armazón, ninguna pantalla pone `imePadding`.
- **Tres pestañas** con su nombre y sin icono, abajo sobre una raya. Ajustes, en el botón de la cabecera. El selector de
  vista (los círculos y el nombre) va arriba y vale para toda la app.

### Una pestaña

Cabecera (el nombre o, en Movimientos, el mes con sus flechas), el selector de vista, la frase, su dibujo si ayuda y las
secciones.

### Una pantalla interior

```kotlin
PantallaInterior(volverA, alVolver, titulo = "Colchón") {
    Frase("Tenéis para **7 meses** sin cobrar.")
    Seccion("De dónde sale") {
        FilaLibro("Cuenta nómina", "4.210,00 €", icono = { CirculosDeFila(Vista.P1) }) { abrir() }
        FilaLibro("Total", "9.830,00 €", total = true)
    }
}
```

La cabecera (la flecha y el título) no se desplaza: la punta de la flecha cae en el margen y el título, en la vertical de los
nombres de las filas con icono. Entra desde la derecha con `ConInterior`. La flecha y el botón atrás llevan a donde se estaba:
si se ha entrado directamente (desde los primeros pasos de Inicio o un aviso), a esa pantalla y no a un menú que no se ha visto.

### Filas

| Componente | Cuándo |
| --- | --- |
| `FilaLibro` | Algo con su importe: nombre, detalle en gris, importe en la columna |
| `Dato` | Una ficha: qué es, en gris a la izquierda, y lo que vale al lado |
| `FilaMenu` / `GrupoMenu` | Algo que se abre, con cómo está ahora debajo |
| `InterruptorDeLibro` | Algo que se enciende o se apaga; se toca la fila entera |
| `Cifras` | Dos o tres cifras hermanas en columnas |
| `Tira` | De qué está hecho un total, con cada nombre debajo de su trozo y siempre a su tamaño |

Toda fila mide al menos 56 dp. La que se toca y no lleva importe tiene su flecha. La columna de los importes mide lo mismo en
toda la app y crece con la letra del móvil (`columnaDeImportes`). Lo que ya dice el título de una lista no se repite en cada
fila (`LoSabido`).

La pantalla de una cifra (una categoría, una etiqueta, los gastos del mes) abre con `FraseDeCifra`: la frase, lo que hay que
saber de ella y, plegado, qué cuenta y qué no.

### Avisos

`BandaPendiente` (ciruela, se toca entera) para lo que espera una decisión; `BandaAviso` para lo que hay que saber, con el
botón que lo arregla. Nunca más de una banda a la vez si se puede contar en la frase: «Hay **dos cosas** que mirar.»

### Botones

Uno relleno por pantalla (`Boton`, en la tinta de la vista): lo que toca hacer. `BotonContorno` para la otra cosa que se
puede hacer y `BotonTexto` para lo de menos peso; borrar va en rojo. Un botón apagado dice debajo qué falta. Si lo mismo se
puede hacer para los dos (la clave de cada uno), relleno va solo lo de quien usa el móvil.

### Elegir

`Segmentado` (dos a cuatro opciones, con una raya debajo de la elegida) y `ChipOpcion` para filtros que se combinan.

## Emparejar y sincronizar

Los dos círculos, enormes, uno por móvil: el azul siempre a la izquierda en los dos móviles, para que las pantallas se
comparen de un vistazo. Se acercan con cada paso y se pisan al terminar (`ArosEmparejar`, `cercania`). El código de seis
cifras va dentro, tres en cada uno. Debajo, siempre en el mismo sitio, una frase y lo que toca hacer; mientras se busca, una
fila por camino (Bluetooth y wifi de casa) que dice cómo va o qué le falta y que, al tocarla, abre el ajuste que lo arregla.
Si falla, cada círculo vuelve a su lado.

## Gráficos

- **Línea** de 2 dp en la tinta de la vista sobre un área muy suave; lo aportado, en gris y a trazos. **Barras** a escuadra;
  la elegida entera y las demás más claras.
- La base es una raya de tinta; la rejilla, líneas de `trazo`, tres como mucho, con sus cifras a la derecha en `labelSmall`.
- Van de borde a borde y, si dicen lo mismo que la frase de encima, no repiten la cifra.
- Tocar y arrastrar elige el día más cercano; tocar otra vez cerca de su guía lo suelta. Lo que sale encima al elegir un día
  tiene su sitio guardado desde el principio (`SinEncoger`, `reserva`): el gráfico no se mueve bajo el dedo. Con los importes
  tapados queda la forma sin cifras.
- Cada gráfico lleva su descripción para lectores de pantalla y se recorre como un control que sube y baja, día a día.
- La leyenda (`LeyendaDeLinea`) enseña cada línea tal como va dibujada, sin repetir la cifra que ya dice la frase.
- Un trozo de una `Tira` mide lo que es del total, por pequeño que sea; el que se corre es su nombre. Si la tira dice los
  tantos por ciento, las filas de debajo no los repiten.

## Iconos

Los de `res/drawable/ic_*.xml`: rejilla de 24, trazo de 1,75 dp, extremos redondos, sin relleno. Los genera
`herramientas/diseno/iconos.py`. Se usan poco: en acciones de la cabecera, en categorías y en avisos. Un título o una fila
no llevan icono porque sí.

El icono de la app (`mipmap-anydpi/ic_launcher.xml`) son los dos círculos sobre papel blanco, con una versión de un solo
color para los iconos temáticos. El arranque (`arranque_circulos`, `values-v31/themes.xml`) usa los mismos sobre el papel de
cada tema, igual que la pantalla de bloqueo, así que de uno a otra no hay salto.

## Widgets

Los widgets no son Compose: copian a mano los colores en `colors_escritorio.xml` y `colors.xml` (claro y noche) y usan la
letra del sistema, porque `RemoteViews` no carga fuentes propias. Papel, los círculos de la vista arriba a la izquierda y
las cifras en tinta; solo la última sesión de la cartera lleva verde o rojo. En «Cuentas», cada fila lleva los círculos de
su titular.

## Movimiento

| Token | Valor | Para qué |
| --- | --- | --- |
| `Movimiento.CORTO` | 120 ms | Un color que cambia, lo que se va |
| `Movimiento.MEDIO` | 220 ms | Un fundido, la raya del `Segmentado`, cambiar de vista |
| `Movimiento.LARGO` | 340 ms | Entrar y salir de una pantalla interior |
| `Movimiento.GRAFICO` | 900 ms | Un gráfico que se dibuja al aparecer |

Se mueve lo que la persona toca, poco y deprisa. Hay un solo momento que se mueve solo: los círculos que llegan cada uno
desde su lado en el bloqueo y en la bienvenida. Nada de contadores que suben ni animaciones en bucle, salvo el brillo del
esqueleto y el indicador de que se está buscando. Con las animaciones del móvil quitadas (`animacionesReducidas()`), todo
sale ya en su sitio.

## Notificaciones

Llevan la marca (`ic_marca`, los dos círculos en un solo color) y tocarlas abre el sitio donde se arregla lo que dicen
(`DestinoAviso`): la cuenta que hay que reconectar, *Sincronizar*, *Cuadrar*, Movimientos… Nunca «abrid la app y buscad».

## Vacío, carga y errores

- **Mientras carga, esqueleto**; nunca ceros. Los `Hueso` van a escuadra y donde irá el texto.
- **Vacío solo cuando se sabe que no hay**: una frase que dice qué pasa y, si se puede hacer algo, el botón. En Inicio, una
  sección sin nada que decir no sale.
- **Un error** va donde ha pasado, con lo que hay que hacer.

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

- **48 dp** para todo lo que se toca. Filas enteras como un solo botón, con lo que hacen (`onClickLabel`).
- **Letra grande** al 130 % sin cortes (`CifrasConLetraGrandeTest`): las cifras grandes se encogen; el resto se parte en
  líneas. Nada de alturas fijas con texto. Desde el 140 % (`LETRA_ENORME`) lo que va en dos columnas se apila: en un
  `FilaLibro` el importe baja debajo del nombre y en un `Dato` el nombre sube encima (`LetraEnormeTest`).
  `CapturasExtremosTest` pinta la app al 200 %, en un móvil pequeño, tumbado y en una tableta.
- **TalkBack**: encabezados en frases, títulos y secciones; filas que se leen de una vez; el código de emparejar, entero.
  Lo que cambia solo (buscando, conectando) se anuncia sin interrumpir.
- **Nada solo por color**: signo, flecha, palabra o la forma del círculo que falta.

## Lo que no se hace

- Tarjetas, baldosas de icono, sombras, degradados, cristal.
- Una cifra enorme con una etiqueta pequeña encima: la cifra va en la frase.
- Un color por categoría o por serie.
- Emojis, exclamaciones, mayúsculas sostenidas, flechas escritas en los botones.
- Componentes de Material a pelo donde hay uno nuestro (`TopAppBar`, `NavigationBar`, `FilterChip`, `HorizontalDivider`).

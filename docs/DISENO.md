# Diseño de Cartera conjunta

La guía visual de la app: el sistema «Bloques». Lo que no esté aquí se resuelve con lo más parecido que sí esté; si de verdad
falta algo, se añade aquí y en `ui/` antes de pintarlo a mano en una pantalla. Las cifras y las reglas de dinero las dice
`docs/PLAN.md`; esta guía dice cómo se ven y cómo se cuentan.

## La idea

El dinero de dos personas, en bloques de color que se reconocen sin leer.

- **Lo primero, cuánto hay.** Inicio abre con el dinero de todas las cuentas, enorme, y debajo cada cuenta con lo suyo. Es lo
  que se viene a mirar: no se puede quitar ni mover (decidido por el dueño el 28 de diciembre de 2026).
- **Un color por persona y uno para lo de los dos.** Cielo la primera, melocotón la segunda, limón la conjunta y lila el
  total. El bloque de una cuenta es del color de su titular, y al elegir una vista la app entera toma el suyo.
- **El color va en superficies, no en letras.** Un bloque grande de color con texto oscuro encima (`Noche`), igual de día y de
  noche. Todo lo demás es fondo tranquilo y tarjetas lisas, para que los bloques canten.
- **Redondo y grande.** Esquinas amplias, una cifra que manda en cada pantalla y sitio para respirar.
- **Un signo.** Los dos círculos que se pisan asoman por la esquina de una portada: los dos en el total, uno en lo demás. Son el
  icono, el arranque, el bloqueo y el dibujo de emparejar.

## Reglas

1. **Una portada por pantalla**, con lo que se viene a mirar. Nada a su lado compite con ella: ni otra cifra de su tamaño ni
   otro bloque grande.
2. **Cada color dice algo.** De quién es (cielo, melocotón, limón, lila), lo que entra o crece (menta), lo que espera algo de
   vosotros (rosa). Las categorías van por familias, siempre con su icono y su nombre al lado.
3. **Gastar no es un error.** Los gastos van en el color del texto con su signo; el verde, solo para lo que entra o gana, y el
   rojo para lo que pierde la cartera, una cuenta en negativo, un error o borrar.
4. **Encima de un bloque, siempre `Noche`.** Los pasteles no se leen sobre blanco: de día, el texto y las líneas usan la versión
   honda del mismo color (`primary`, `acento`).
5. **Cada cosa se dice una vez** y en un solo sitio. Una explicación que siempre es la misma va plegada (`AyudaPlegada`).
6. **Menos texto.** Una frase corta mejor que un párrafo; un botón que hace las dos cosas mejor que explicar cuál tocar.
7. **Nada por debajo de 13 sp** ni en gris más claro que `onSurfaceVariant`.
8. **Lo mismo se ve igual**: un importe, una fecha, una fila y una vuelta atrás se pintan siempre con el mismo componente.
9. **Accesible de serie**: 48 dp para tocar, AA en los dos temas, la letra al 130 % sin cortes, encabezados marcados y nada
   que dependa solo del color.

## Dónde está

`app/src/main/java/es/carteraconjunta/app/ui/`:

| Archivo | Qué hay |
| --- | --- |
| `Colores.kt` | `Noche`, el color de cada vista (`tintaDe`), el esquema de Material (`esquemaDe`) y `Conjunta.colores` |
| `Tema.kt` | `TemaConjunta`, letras (`LetraCifras`, `LetraTexto`), escala, formas, `Espacio` y `Movimiento` |
| `componentes/Portada.kt` | `Portada`, `BloqueDePortada`, `BloqueDeColor`, `RejillaDeFichas` |
| `componentes/Componentes.kt` | `Tarjeta`, `Seccion`, `TrozoDeTarjeta`, `CabeceraSeccion`, `FichaIcono`, `FichaDia`, `Pastilla`, `SelectorVista`, `SelectorVistaFijo`, `nieblaArriba`, `Segmentado`, `ChipOpcion`, `BarraProgreso`, `BotonRedondo`, `BotonVolver` |
| `componentes/Frase.kt` | `Frase`, `conNegritas`, `FilaLibro`, `Dato`, `Cifras`, `Tira`, `ImporteDeFila` |
| `componentes/Menu.kt` | `PantallaInterior`, `CabeceraInterior`, `GrupoMenu`, `FilaMenu`, `RejillaDeAtajos` |
| `componentes/Categorias.kt` | `VisualCategoria` (icono y bloque de cada categoría), `IconoCategoria` |
| `componentes/Avisos.kt` | `BandaAviso`, `BandaPendiente`, `PastillaEnCurso` |
| `componentes/Botones.kt`, `Interruptores.kt` | `Boton`, `BotonContorno`, `BotonPequeno`, `BotonTexto`, `Interruptor`, `InterruptorDeLibro` |
| `componentes/Hojas.kt` | `HojaInferior`, `DialogoConfirmar`, `DialogoFormulario`, `AvisoBreve` |
| `componentes/Circulos.kt` | `PuntoDeVista`, `dosCirculos`, `vistaDe` |
| `componentes/Logo.kt` | `LogoConjunta` |
| `componentes/Ventana.kt` | `Ventana`: la app como una hoja centrada, con los lados apartados |
| `componentes/Cifras.kt`, `Importes.kt` | `TextoImporte`, `enPantalla()`, `importeEnPantalla()` |
| `componentes/Transiciones.kt` | `ConInterior`, `AvisarInterior` |
| `componentes/Calculo.kt`, `EstadoVacio.kt` | `Cargando`, `Esqueleto`, `EstadoVacio`, `animacionesReducidas` |
| `graficos/` | `GraficoLineas`, `GraficoBarras`, `TarjetaEvolucion`, `curvaSuave`, `SelectorPeriodo`, `textoCambio` |

`CapturasBloquesTest` (fotos `bloques-*`) recorre toda la app con datos inventados; es lo primero que hay que mirar tras
cambiar algo de aquí.

## Color

Todos salen del tema: `MaterialTheme.colorScheme.*` o `Conjunta.colores.*`. Nunca un `Color(0x…)` en una pantalla.

**Los bloques**, iguales en los dos temas y siempre con `Noche` (`#1B1626`) encima:

| Bloque | | Para qué |
| --- | --- | --- |
| Lila (`total`) | `#CBB8FF` | El total; en las categorías, la casa |
| Cielo (`uno`) | `#9FD0FF` | La primera persona; moverse |
| Melocotón (`dos`) | `#FFB492` | La segunda persona; el supermercado |
| Limón (`conjunta`) | `#F5DF76` | La cuenta conjunta; luz, teléfono y suscripciones |
| Menta (`menta`) | `#A9EBC4` | Lo que entra y lo que crece: ingresos y cartera |
| Rosa | `#FFC7DE` | Lo que espera algo de vosotros; restaurantes, salud y regalos |
| Laguna | `#9FE3E0` | Compras y tiempo libre |
| Arena | `#DDD3C2` | Lo neutro: traspasos, Bizum, comisiones, lo que no se sabe |

Los círculos que se pisan dan `#FFDBE6` (`ambos`). El color de una categoría es solo el de su ficha: el nombre va siempre escrito,
y un color que coincide con el de una persona no dice de quién es el gasto (eso lo dice la cuenta).

**Lo tranquilo:**

| | Claro | Oscuro | Para qué |
| --- | --- | --- | --- |
| Fondo (`background`) | `#F2EFF7` | `#16131C` | Todas las pantallas |
| Tarjeta (`surfaceContainerLow`) | `#FFFFFF` | `#231F2D` | Lo que descansa sobre el fondo |
| Un punto por encima (`surfaceContainer`) | `#EBE6F3` | `#322C3F` | Lo de dentro de una tarjeta: una ficha, un selector |
| Texto (`onSurface`) | `#1B1626` | `#F8F5FC` | |
| Gris (`onSurfaceVariant`) | `#625B73` | `#B0A8C0` | Lo secundario |
| Entra o gana (`positivo`) | `#14693F` | `#A9EBC4` | Con su signo |
| Pierde (`negativo`) | `#B3261E` | `#FF9A94` | La cartera, un saldo bajo cero, un error, borrar |
| Atención (`atencion`) | `#9E1F5C` | `#FFA9CC` | Lo que espera una decisión, sobre `atencionSuave` |

Cada vista tiene tres tonos (`Tinta`): el `bloque`, el `acento` para líneas y barras sobre una tarjeta y el `primary` para lo que
se lee y se toca. De noche son el mismo; de día, cada uno más hondo. `ContrasteTest` comprueba que todo lo que se lee llega a AA
en las cuatro vistas. Si en el móvil se ha pedido más contraste (Android 14, *Accesibilidad*), los grises se acercan al texto y
los bordes se ven. Un reparto usa `Conjunta.colores.serie(i)`; el de categorías, el bloque de cada una.

## Letra

**Gabarito** para los títulos y las cifras: redonda, con unos números que se reconocen de lejos. **Figtree** para leer. Las dos
son OFL (`res/font/`, con sus licencias en la APK) y las genera `herramientas/diseno/fuentes.py`.

| Estilo | sp | Para qué |
| --- | --- | --- |
| `displayLarge` | 68 | La cifra de una portada |
| `displayMedium` · `Small` | 48 · 36 | El código de emparejar, la bienvenida, la cifra de una tarjeta |
| `headlineLarge` · `Medium` | 27 · 23 | Una frase, con lo que importa en negrita |
| `headlineSmall` | 25 | La cifra de una ficha |
| `titleLarge` | 26 | El título de una pantalla |
| `titleMedium` | 21 | El título de una tarjeta |
| `titleSmall` | 16 | El nombre de una fila |
| `EstiloImporte` | 18 | El importe de una fila |
| `bodyLarge` · `Medium` · `Small` | 16 · 15 · 14 | Texto corrido, ayudas, el detalle de una fila |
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
  base, a la mitad en una portada y algo mayores en una ficha (`proporcionCentimos`): así la parte entera manda y los céntimos
  de una ficha no se quedan en nada. Solo en `display*` y `headline*`; en las filas, el importe entero al mismo tamaño. El texto
  para lectores y pruebas no cambia.
- **El signo siempre explícito** cuando hay dirección: `+1.052,89 €` para lo que entra, `-1.710,90 €` para lo que sale.
  En el código es el guion de `formatear()` (las pruebas buscan ese texto); en pantalla la letra lo dibuja como «−»
  (ver *Letra*). Con color y, si cabe, flecha.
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

## La pantalla

- **Margen** de 18 dp a los lados (`Espacio.margen`), el mismo que el de dentro de una tarjeta. **12 dp entre tarjetas**; el
  resto, en la rejilla de 4.
- **Esquinas**: 36 dp una portada o una hoja, 28 una tarjeta o una ficha, 16 a 20 lo de dentro; botones, pastillas y selectores,
  redondos del todo.
- **Sin sombras** salvo la de la barra de abajo, que es lo único que flota.
- **640 dp de ancho como mucho** (`Ventana`): con el móvil tumbado o en una tableta la hoja va centrada, y la cámara y las
  barras de los lados se apartan para todo a la vez. Con el teclado abierto, lo de en medio se acorta y el campo y su botón
  siguen a la vista: lo hace el armazón, ninguna pantalla pone `imePadding`.
- **Tres pestañas** en una barra que flota, con su icono y su nombre; la elegida, en una pastilla del color de la vista que se
  desliza. Lo que pasa por debajo se funde. Ajustes, en el botón redondo de la cabecera. El selector de vista va arriba, vale
  para toda la app y no se va al bajar (`SelectorVistaFijo`): lo que se desplaza se funde al llegar a él (`nieblaArriba`), como
  abajo al llegar a la barra.

### Inicio

1. El día, el ojo y los ajustes. 2. La vista. 3. **La portada**: «Dinero en las cuentas», con lo que suma con la cartera en una
pastilla. 4. **Una ficha por cuenta**, del color de su titular, y la de la cartera en menta (`cartera/ElDinero.kt`). 5. Si hay que
hacer algo, dicho. 6. Las tarjetas de cada uno, en su orden (`Personalizar`). 7. El resto, en una rejilla de atajos.

### Una pestaña o una pantalla interior

```kotlin
PantallaInterior(volverA, alVolver, titulo = "Recibos y suscripciones") {
    Portada("Recibos al mes", "≈ 1.146 €", vista) { Pastilla("≈ 13.752 € al año") }
    Seccion("Suscripciones") {
        FilaLibro("Netflix", "13,99 €", detalle = "cada mes · 4 ene", icono = { IconoCategoria(SUSCRIPCIONES) }) { abrir() }
    }
}
```

La portada lleva una cifra (`Portada`) o, si lo que hay que decir es más que una cifra, una frase (`BloqueDePortada` con una
`Frase`). La de un movimiento, un recibo o una categoría es del color de su categoría (`BloqueDeColor`). La cabecera no se
desplaza. Entra desde la derecha con `ConInterior`; la flecha y el botón atrás llevan a donde se estaba.

### Tarjetas y filas

| Componente | Cuándo |
| --- | --- |
| `Tarjeta` / `Seccion` | Todo lo que va junto, con su título dentro. Una dentro de otra no se dibuja: solo agrupa |
| `TrozoDeTarjeta` | Las filas de una lista larga, que forman una tarjeta sin pintarla entera |
| `FilaLibro` | Algo con su importe: su ficha, nombre, detalle en gris y el importe a la derecha |
| `Dato` | Qué es, en gris a la izquierda, y lo que vale al lado |
| `FilaMenu` / `GrupoMenu` | Algo que se abre, con cómo está ahora debajo |
| `InterruptorDeLibro` | Algo que se enciende o se apaga; se toca la fila entera |
| `Cifras` | Dos o tres cifras hermanas, cada una en su ficha |
| `Tira` | De qué está hecho un total: trozos de color y su leyenda debajo |

Las filas se separan con aire, sin líneas; solo la suma de una lista lleva una encima. Toda fila mide al menos 56 dp. La que se
toca y no lleva importe tiene su flecha. Lo que ya dice el título de una lista no se repite en cada fila (`LoSabido`).

### Avisos

`BandaPendiente` (rosa, se toca entera) para lo que espera una decisión; `BandaAviso` para lo que hay que saber, con el botón que
lo arregla. Nunca más de una banda a la vez si se puede contar en una frase: «Hay **dos cosas** que mirar.»

### Botones

Uno relleno por pantalla (`Boton`, el bloque de la vista): lo que toca hacer. `BotonContorno` para la otra cosa que se puede
hacer, `BotonPequeno` para una acción dentro de una fila o debajo de una lista y `BotonTexto` para lo de menos peso; borrar va en
rojo. Un botón apagado dice debajo qué falta.

### Elegir

`Segmentado` (dos a cuatro opciones, con una pastilla que se desliza) y `ChipOpcion` para filtros que se combinan.

## Emparejar y sincronizar

Los dos círculos, enormes, uno por móvil: el cielo siempre a la izquierda en los dos móviles, para que las pantallas se
comparen de un vistazo. Se acercan con cada paso y se pisan al terminar (`ArosEmparejar`, `cercania`). El código de seis
cifras va dentro, tres en cada uno. Debajo, siempre en el mismo sitio, una frase y lo que toca hacer; mientras se busca, una
fila por camino (Bluetooth y wifi de casa) que dice cómo va o qué le falta y que, al tocarla, abre el ajuste que lo arregla.
Si falla, cada círculo vuelve a su lado.

## Gráficos

- **Línea** curva de 4 dp (`curvaSuave`: pasa por todos los puntos sin inventar picos) con un área que se apaga hacia abajo y un
  anillo en el último día; lo aportado, en gris y a puntos. **Barras** redondas; la elegida entera y las demás más claras.
- La cartera va en menta y todo lo demás en el color de la vista. La rejilla, tres líneas muy suaves como mucho, con sus cifras a
  la derecha en `labelSmall`.
- Van de borde a borde de su tarjeta y, si dicen lo mismo que la portada, no repiten la cifra.
- Tocar y arrastrar elige el día más cercano; tocar otra vez cerca de su guía lo suelta. Lo que sale encima al elegir un día
  tiene su sitio guardado desde el principio (`SinEncoger`, `reserva`): el gráfico no se mueve bajo el dedo. Con los importes
  tapados queda la forma sin cifras.
- La curva de lo gastado abre los gastos con un toque; por eso su día se elige **dejándola pulsada** o arrastrando de lado, y al
  levantar el dedo vuelve a hoy (`GastoDelMes`).
- Cada gráfico lleva su descripción para lectores de pantalla y se recorre como un control que sube y baja, día a día.
- La leyenda (`LeyendaDeLinea`) enseña cada línea tal como va dibujada, sin repetir la cifra que ya dice la portada.
- Un trozo de una `Tira` mide lo que es del total, por pequeño que sea. Si la tira dice los tantos por ciento, las filas de
  debajo no los repiten.

## Iconos

Los de `res/drawable/ic_*.xml`: rejilla de 24, trazo de 2 dp, extremos redondos, sin relleno. Los genera
`herramientas/diseno/iconos.py`. Van en una ficha de color (`FichaIcono`): la de una categoría, una cuenta o una entrada de menú.
Sobre un bloque, la ficha es `Noche` al 12 %.

El icono de la app (`mipmap-anydpi/ic_launcher.xml`) son **dos anillos enlazados, uno por persona**, cada uno de su color: el azul y
el melocotón. Cada uno pasa por encima del otro en un cruce y por debajo en el otro, con un hueco que deja ver lo de detrás. Van
en diagonal, con el de la derecha más arriba, sobre violeta vivo para que se encuentre entre los demás. Lo genera
`herramientas/diseno/icono_app.py`, con su versión de un solo color para los iconos temáticos, la del arranque (`arranque_marca`,
en un círculo violeta) y la marca de la barra de estado (`ic_marca`, con los anillos más finos y más aire en los cruces). En la app
es `LogoConjunta` (`componentes/Logo.kt`, con los mismos trazados): solo en el bloqueo y en la bienvenida, donde se dibuja un anillo
y después el otro, que se enlaza con él. Es el mismo signo que los dos círculos de lo que es de los dos (portadas, emparejar,
`ic_conjunta`). Se ven todos juntos en `CapturasIconoTest`.

## Widgets

Los widgets no son Compose: copian a mano los colores en `colors_escritorio.xml` y `colors.xml` (claro y noche) y usan la letra del
sistema, porque `RemoteViews` no carga fuentes propias. «Cuentas» es un bloque del color de la vista, con sus cuentas en un panel
claro y el punto de su titular; «Cartera», un bloque menta; «Este mes», una tarjeta con su barra.

## Movimiento

| Token | Valor | Para qué |
| --- | --- | --- |
| `Movimiento.CORTO` | 120 ms | Un color que cambia, lo que se va |
| `Movimiento.MEDIO` | 220 ms | Un fundido, la pastilla de un selector, cambiar de vista |
| `Movimiento.LARGO` | 340 ms | Entrar y salir de una pantalla interior |
| `Movimiento.GRAFICO` | 900 ms | Un gráfico que se dibuja al aparecer |

Se mueve lo que la persona toca, poco y deprisa: un bloque que se toca cede un poco (`pulsable`) y la pastilla del selector se
desliza. Hay un solo momento que se mueve solo: los círculos que llegan cada uno desde su lado en el bloqueo y en la bienvenida.
Nada de contadores que suben ni animaciones en bucle, salvo el brillo del esqueleto y el indicador de que se está buscando. Con
las animaciones del móvil quitadas (`animacionesReducidas()`), todo sale ya en su sitio.

## Notificaciones

Llevan la marca (`ic_marca`, los dos círculos en un solo color) y tocarlas abre el sitio donde se arregla lo que dicen
(`DestinoAviso`): la cuenta que hay que reconectar, *Sincronizar*, *Cuadrar*, Movimientos… Nunca «abrid la app y buscad».

## Vacío, carga y errores

- **Mientras carga, esqueleto** con la forma de lo que va a llegar; nunca ceros.
- **Sin leer no es sin gastar.** Si una cuenta lleva días sin leerse, se dice hasta cuándo se sabe y cómo arreglarlo, en vez de
  «0 €» (`AvisoSinLeer`, `mesSinLeer`).
- **Un total a medias lo dice.** Si faltan las cuentas de la otra persona, una banda bajo el dinero lo dice y lleva a donde se
  arregla (`AvisoFaltaElOtro`).
- **Vacío solo cuando se sabe que no hay**: una tarjeta con su icono que dice qué pasa y, si se puede hacer algo, el botón. En
  Inicio, una tarjeta sin nada que decir no sale.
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
  líneas. Nada de alturas fijas con texto. Desde el 140 % (`LETRA_ENORME`) lo que va en dos columnas se apila: las fichas van de
  una en una, en un `FilaLibro` el importe baja debajo del nombre y en un `Dato` el nombre sube encima (`LetraEnormeTest`).
  `CapturasExtremosTest` pinta la app al 200 %, en un móvil pequeño, tumbado y en una tableta.
- **TalkBack**: encabezados en portadas, frases y títulos; filas que se leen de una vez; el código de emparejar, entero.
  Lo que cambia solo (buscando, conectando) se anuncia sin interrumpir.
- **Nada solo por color**: signo, flecha, icono o palabra.

## Lo que no se hace

- Un pastel como color de texto, texto gris sobre un bloque, dos bloques grandes seguidos.
- Degradados, cristal, sombras por adorno, bordes alrededor de una tarjeta.
- Líneas entre filas.
- Emojis, exclamaciones, mayúsculas sostenidas, flechas escritas en los botones, enlaces subrayados.
- Componentes de Material a pelo donde hay uno nuestro (`TopAppBar`, `NavigationBar`, `FilterChip`, `HorizontalDivider`).

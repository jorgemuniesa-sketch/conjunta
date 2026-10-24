# Novedades de la próxima versión (rama `version-15`)

Todo lo hecho en octubre de 2026 sin minutos de GitHub. Se publica en noviembre con un solo PR de `version-15` contra
`main`. Pasa en local el lote de CI (`:core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`) y las
capturas. La base de datos pasa a la **versión 10**: los dos móviles tienen que actualizar para volver a sincronizar.

## Cifras y dinero
- **Ventas de ETF:** de lo invertido se resta el coste medio de lo vendido, y lo ganado (o perdido) al vender se ve
  aparte en Inicio, Cartera y la pantalla del ETF. Una venta total deja lo invertido en 0. La rentabilidad anual sigue
  con el dinero que entra y sale de verdad.
- **Bizum y devoluciones:** un Bizum que entra cada mes o una devolución ya no se esperan como ingreso en «Este mes»,
  el widget, el calendario ni los avisos.
- **Previsión de fin de mes:** nunca baja de lo gastado más los recibos que faltan (también el último día del mes), y es
  la misma en Inicio, el análisis, los presupuestos, los avisos y el widget. El análisis dice cuándo la marcan los recibos.
- **Ahorro previsto antes de cobrar:** con la nómina que falta, sin rojo antes de cobrar, igual en todas las pantallas.
- **Traspasos y categorías:** palabras genéricas, traspasos sin pareja o que no lo son, reglas por la cuenta de destino
  («Pasar a regla por cuenta», «Quitar la palabra»), «Es un Bizum», compras supuestas por revisar, ventas, primer mes
  de cada cuenta y la pantalla de una categoría con la misma cifra que el análisis.
- **Cartera:** cuadre del día del plan, posible split, precios sin cierre, festivos largos, planes gemelos y parados, el
  CSV que ya no borra la partida, y Saveback y redondeos a un ETF elegido por persona.

## Bancos, sincronización y avisos
- **Base de datos 10:** la categoría puesta a mano viaja con su propio sello y nunca la pisa una relectura del banco.
  El recálculo automático ya no pisa los datos nuevos del banco que leyó el otro móvil.
- Lo guardado mientras se envía ya no se pierde; el motivo de un fallo de sincronización se dice claro.
- Sesiones caducadas que se avisan al abrir, lecturas por la última vez leída, avisos al titular y a horas fijas.
- Pantalla **«Estado de este móvil»** y avisos de sincronización atascada, cuentas sin leer y notificaciones apagadas.
- Notificaciones de Trade Republic: dos planes a la vez son dos, «inversión» no es un ETF, y se puede asignar una
  notificación a mano.
- Copias con contraseña opcional (cifradas en el móvil) que distinguen un archivo cortado.

## Lo que se ve
- Inicio corto de fábrica (lo oculto se cuenta), nada repetido, la conjunta una vez.
- Verde solo para ganancias; un nombre y un color por cosa; cifras en cero sin signo; ingresos con «+».
- La app habla a los dos («vuestro», «tenéis») y sin jerga; fechas que no se parten; letra al 130 % sin cortes.
- TalkBack: filas que dicen qué hacen; el indicador de actualizar que no se queda asomando.

## Para probar en el móvil
- Versión de pruebas aparte («Cartera (pruebas)», paquete `.prueba`) con datos inventados (`DemoActivity`), que no
  toca la app de verdad.

## Pendiente de datos reales
- Textos de la notificación del Saveback (supuestos; hace falta una de verdad).
- Bizum enviados desde Trade Republic, que no dejan notificación.
- Una pasada de TalkBack en un móvil real.

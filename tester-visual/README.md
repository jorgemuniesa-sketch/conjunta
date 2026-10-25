# Tester visual

App Android aparte, solo para el dueño, que recorre «Cartera conjunta» en el móvil y la revisa con Claude (API de Anthropic, modelo `claude-opus-5-5` con esfuerzo alto). Al terminar deja dos cosas: un informe ordenado por gravedad y un prompt de arreglo planificado para pegarlo en el chat de Claude Code que mantiene Cartera conjunta.

No forma parte de la app ni de su CI: es un proyecto Gradle independiente (`applicationId` `es.carteraconjunta.tester`) que no está en el `settings.gradle.kts` del repo.

**Gasta tokens de la API de quien pone la clave.** Cada paso manda una captura reducida y el árbol de la pantalla; una revisión completa de unos 80 pasos puede rondar el millón de tokens. Los límites de pasos y de tokens se cambian en la pantalla de inicio, y al final se ven los tokens gastados.

## Instalar

1. Compila la APK de depuración (abajo) o coge `app/build/outputs/apk/debug/app-debug.apk`.
2. Pásala al móvil e instálala (hay que permitir instalar apps de esa fuente).

## Permiso de accesibilidad y ajustes restringidos

El tester usa un servicio de accesibilidad propio para hacer capturas (`takeScreenshot`), leer lo que hay en pantalla y pulsar. Como se instala a mano y no desde Play, Android 13 o posterior bloquea ese permiso como «ajuste restringido»:

1. En el tester, «Permiso de accesibilidad» → «Abrir Accesibilidad». Busca «Tester visual» (en «Apps descargadas» o «Aplicaciones instaladas») e intenta activarlo: Android dirá que es un ajuste restringido.
2. «Abrir la información de la app» → menú ⋮ arriba a la derecha → «Permitir ajustes restringidos». Confirma con la huella o el PIN.
3. Vuelve a Accesibilidad y activa «Tester visual».

El servicio solo admite los paquetes `es.carteraconjunta.app` y `es.carteraconjunta.app.prueba`, y al empezar una revisión se limita al elegido. Las notificaciones son opcionales: sirven para ver el progreso y el botón «Parar» sin abrir el tester.

## Uso

1. **Clave**: pega una clave de la API de Anthropic. Se guarda cifrada con el Android Keystore, nunca se muestra entera, no va en logs ni copias, y solo se envía a `api.anthropic.com`. «Probar la clave» hace una llamada mínima; «Borrar la clave» la quita del móvil. La pantalla lleva `FLAG_SECURE`.
2. **App**: por defecto, Cartera conjunta (la de verdad): las capturas con los datos reales se envían a Anthropic. También se puede elegir «Cartera (pruebas)» y cargar antes sus datos inventados.
3. **Empezar la revisión**. El tester abre la app y Claude la recorre: pestañas, vistas de Inicio, detalles, Cartera, un ETF, Ajustes… anotando hallazgos (colores y contraste, legibilidad, uso, intuitivo, coherencia, textos, accesibilidad, rendimiento percibido y mejoras). Si la app pide la huella, ponla. Si se sale, el tester la vuelve a abrir.
4. **Progreso**: en la notificación (paso, pantalla, hallazgos y tokens). Abrir el tester pone la revisión en pausa; «Volver a la revisión» la sigue. «Parar» corta y conserva lo hallado.
5. **Resultado**: informe, prompt de arreglo y hallazgos, con «Copiar prompt», «Compartir» y «Copiar informe». Se guardan las diez últimas revisiones en el almacenamiento privado de la app.
   - El prompt y el informe salen de dos llamadas finales en streaming, primero el prompt y luego el informe, con un tope de 64.000 tokens cada una. Los hallazgos repetidos van agrupados.
   - Si una se corta por largo, se repite una vez pidiendo más concisión. Si vuelve a cortarse, acaba con «(cortado: faltan hallazgos; ver informe local)».
   - La pestaña «Reserva local» siempre tiene el prompt y el informe armados en el móvil, con todos los hallazgos.

Para revisar el tema oscuro, pon el móvil en modo oscuro y haz otra pasada: el tester no cambia ajustes del sistema ni de la app.

## Lo que nunca hace

- Escribir en un campo de texto (no tiene forma de hacerlo).
- Pulsar algo que cambie datos, ajustes, sesiones de banco o la sincronización: campos, interruptores, casillas, listas de opciones, el tema y botones como Borrar, Quitar, Guardar, Añadir, Cambiar, Conectar, Desconectar, Emparejar, Desemparejar, Sincronizar, Leer ahora, Restaurar, Importar, Exportar o Aceptar. El filtro está en el código (`logica/Filtros.kt`) y se aplica antes de cada pulsación, diga lo que diga Claude.
- Actuar sobre otra app que no sea la elegida.
- Hablar con otro servidor que no sea `api.anthropic.com` (sin texto plano ni analítica).

Las pantallas con `FLAG_SECURE` de Cartera conjunta (Ajustes) salen en negro: Claude lo sabe y las revisa solo por el árbol.

## Compilar y probar (sin conexión, con el paquete de `/opt/android-dev`)

```
tester-visual/herramientas/gradle-local.sh :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Con conexión, desde `tester-visual/`, vale `./gradlew` con las mismas tareas (JDK 17 o posterior y el SDK de Android). La APK de depuración va firmada con la clave debug de ese entorno.

# Cartera conjunta

App de Android para seguir nuestro dinero conjunto: cartera de ETF, cuentas de Ibercaja y Trade Republic, ingresos, gastos, inversiones, ganancias y pérdidas. Sin servidor ni nube: cada móvil guarda sus datos, lee los bancos directamente y los dos móviles se sincronizan solos en la wifi de casa.

- Plan completo, pasos pendientes y reglas de cálculo: [`docs/PLAN.md`](docs/PLAN.md)
- Reglas para quien programa (personas o Claude): [`CLAUDE.md`](CLAUDE.md)

## Estado

| Fase | Estado |
| --- | --- |
| 1 a 3 · Base, bloqueo, claves, datos locales y cartera | Hechas |
| 4 · Precios diarios | Hecha |
| 5 y 6 · Conexión y lectura automática de los bancos | Hechas; Ibercaja probada con el banco real |
| 7 · Emparejar y sincronizar los dos móviles | Hecha; falta probarla con los dos móviles reales |
| 8 a 10 · Categorías, inversiones automáticas, panel y resumen | Hechas |
| 11 · Avisos, copias y seguridad | En curso |

## Instalación y actualizaciones

Cada fusión a `main` publica una APK firmada en *Releases* (`cartera-conjunta-1.0.N.apk`). Se instala encima de la anterior sin perder nada: desde el móvil (con acceso al repo), pasándola por Quick Share o con `adb install -r` desde un PC.

## Mantenimiento

| Cuándo | Quién | Qué hacer |
| --- | --- | --- |
| Cada 90 días | Cada uno | Renovar el permiso de su Trade Republic: *Cuentas* → *Reconectar* cuando la app avise |
| Cada 180 días | jorge | Renovar el permiso de la Ibercaja conjunta igual, y sincronizar con el otro móvil |
| Cada mes | Uno de los dos | *Ajustes* → *Exportar datos* y guardar el archivo fuera del móvil |
| Cada año (o al caducar) | jorge | Renovar el token de EODHD y pegarlo en *Ajustes* → *Precios* |
| Cada mes | Claude o jorge | Revisar y fusionar el PR de Dependabot si CI está en verde |

### Si se pierde o se cambia un móvil

1. En el panel de Enable Banking, el dueño de cada clave genera una clave nueva para su aplicación y descarga el `.pem`.
2. En el móvil nuevo: instalar la APK, primer arranque, importar la clave nueva y emparejar con el otro móvil (o restaurar la última exportación).
3. Volver a conectar los bancos de esa persona desde *Cuentas*.

### Claves y direcciones

- **Firma de la APK:** copia en `Documents\conjunta-firma` del PC de jorge y como secretos `ANDROID_KEYSTORE_*` de GitHub Actions. Sin ella no se puede publicar una actualización que se instale encima: guardarla en un gestor de contraseñas o un USB.
- **Enable Banking:** una aplicación por persona en modo *Production* restringido, con las *Redirect URLs* `https://localhost/vuelta` y `https://jorgemuniesa-sketch.github.io/conjunta-legal/vuelta.html`.
- **Páginas públicas** (privacidad, condiciones y vuelta del banco): repositorio público [`conjunta-legal`](https://github.com/jorgemuniesa-sketch/conjunta-legal), servido con GitHub Pages. No contiene datos.
- **Ninguna clave va nunca en el código, en GitHub ni por chat**: el `.pem` y el token se importan en *Ajustes* y viajan al otro móvil solo por el emparejamiento cifrado.

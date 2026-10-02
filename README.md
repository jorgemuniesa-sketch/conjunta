# Cartera conjunta

App de Android para seguir nuestro dinero conjunto: cartera de ETF, cuentas de Ibercaja y Trade Republic, ingresos, gastos, inversiones, ganancias y pérdidas. Sin servidor ni nube: cada móvil guarda sus datos, lee los bancos directamente y los dos móviles se sincronizan solos en la wifi de casa.

- Plan completo, pasos pendientes y reglas de cálculo: [`docs/PLAN.md`](docs/PLAN.md)
- Reglas para quien programa (personas o Claude): [`CLAUDE.md`](CLAUDE.md)

## Estado

| Fase | Estado |
| --- | --- |
| 1 · Base de la app Android | Hecha |
| 2 · Primer arranque, bloqueo y Ajustes | Hecha |
| 3 · Datos locales y cartera | Hecha |
| 4 a 11 | En curso (lógica en `core` hecha en paralelo; falta conectarla a la app) |

## Instalación

Cada fusión a `main` publica una APK firmada en *Releases*. Se descarga desde el móvil y se instala encima de la anterior.

# Cartera conjunta

App web privada para seguir nuestro dinero conjunto: cartera de ETF, cuentas de Ibercaja y Trade Republic, ingresos, gastos y avisos al móvil. Vive en Cloudflare (plan gratuito) y solo entramos nosotros dos.

- Plan completo, pasos pendientes y reglas de cálculo: [`docs/PLAN.md`](docs/PLAN.md)
- Reglas para quien programa (personas o Claude): [`CLAUDE.md`](CLAUDE.md)

## Estado

| Fase | Estado |
| --- | --- |
| 1 · Base del proyecto | En curso |
| 2 a 11 | Pendientes |

## Desarrollo en local

Necesitas Node 22.

```sh
npm ci
npx wrangler d1 migrations apply DB --local
npm run dev        # http://localhost:8787
npm run check      # tipos, lint y pruebas
```

En local no hacen falta claves: la app funciona con una D1 local vacía y las pruebas usan datos inventados.

## Despliegue

Cada fusión a `main` la publica Cloudflare con `npm run deploy`, que crea la base `cartera` si no existe, aplica las migraciones y despliega el Worker `cartera-conjunta`. Las claves solo existen como secretos del Worker en Cloudflare.

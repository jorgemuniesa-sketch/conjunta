import { getJson, HttpError, type Health } from "./api";

const estado = document.querySelector<HTMLElement>("#estado");
const detalle = document.querySelector<HTMLElement>("#estado-detalle");

function pintar(tipo: "ok" | "error", texto: string, extra = ""): void {
  if (!estado || !detalle) return;
  estado.dataset.tipo = tipo;
  estado.textContent = texto;
  detalle.textContent = extra;
}

async function comprobar(): Promise<void> {
  try {
    const salud = await getJson<Health>("/api/health");
    pintar("ok", "Todo funciona", salud.schema ? `Base de datos al día (${salud.schema})` : "Base de datos sin migraciones aplicadas");
  } catch (err) {
    if (err instanceof HttpError && err.status === 503) {
      pintar("error", "La base de datos no responde");
    } else if (err instanceof HttpError) {
      pintar("error", "El servidor ha devuelto un error", `Código ${String(err.status)}`);
    } else {
      pintar("error", "No se puede contactar con el servidor", "Comprueba la conexión");
    }
  }
}

void comprobar();

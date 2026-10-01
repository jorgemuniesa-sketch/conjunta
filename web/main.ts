import { getJson, type Health } from "./api";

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
    if (salud.ok && salud.db) {
      pintar("ok", "Servidor y base de datos funcionando", salud.schema ? `Última migración: ${salud.schema}` : "Sin migraciones aplicadas");
    } else {
      pintar("error", "La base de datos no responde");
    }
  } catch {
    pintar("error", "No se puede contactar con el servidor");
  }
}

void comprobar();

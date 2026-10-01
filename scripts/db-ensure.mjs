// Crea la base D1 "cartera" si todavía no existe en la cuenta de Cloudflare.
// Lo ejecuta `npm run deploy` antes de aplicar las migraciones. Solo crea la base
// cuando la lista de la cuenta confirma que no está; cualquier otro error para el despliegue.
import { execFileSync } from "node:child_process";

const NOMBRE = "cartera";
const WRANGLER = "./node_modules/.bin/wrangler";

const salida = execFileSync(WRANGLER, ["d1", "list", "--json"], {
  encoding: "utf8",
  stdio: ["ignore", "pipe", "inherit"],
});
const bases = JSON.parse(salida.slice(salida.indexOf("[")));

if (bases.some((base) => base.name === NOMBRE)) {
  console.log(`La base D1 "${NOMBRE}" ya existe.`);
} else {
  console.log(`La base D1 "${NOMBRE}" no existe: se crea en Europa occidental.`);
  execFileSync(WRANGLER, ["d1", "create", NOMBRE, "--location", "weur", "--update-config=false"], {
    stdio: "inherit",
  });
}

import { cpSync, existsSync, mkdirSync, rmSync, writeFileSync } from "node:fs";
import { resolve, join } from "node:path";
const backendUrl = (process.env.CHAMBACERCA_BACKEND_URL || process.argv[2] || "").trim().replace(/\/+$/, "");
if (!/^https:\/\/[a-z0-9.-]+(?::\d+)?$/i.test(backendUrl)) {
  throw new Error("Configura CHAMBACERCA_BACKEND_URL con la URL HTTPS publica de Railway (sin rutas), por ejemplo https://mi-servicio.up.railway.app");
}
const root = resolve(import.meta.dirname, "..");
const source = join(root, "src", "main", "resources", "static");
const dest = join(root, "netlify-public");
if (!existsSync(join(source, "index.html"))) throw new Error("No se encontro el frontend de ChambaCerca");
rmSync(dest, { recursive: true, force: true });
mkdirSync(dest, { recursive: true });
cpSync(source, dest, { recursive: true });
writeFileSync(join(dest, "_redirects"), `/api/* ${backendUrl}/api/:splat 200\n/catalogo ${backendUrl}/catalogo 200\n`, "utf8");
console.log("Frontend preparado para Netlify en netlify-public/");
console.log(`Proxy de /api/* -> ${backendUrl}/api/*`);

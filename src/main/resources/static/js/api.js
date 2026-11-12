"use strict";
let springSessionAvailable = true;
let originalSupabaseRpc = null;
function apiEnabled() { return springSessionAvailable && Boolean(window.CHAMBACERCA_CONFIG?.apiBaseUrl); }
async function verifySpringSession() {
 if(!db || !user)return;
 // No degradar una sesión 401/403 a acceso directo a Supabase.
 // Un error de permisos debe impedir el acceso, no cambiar de proveedor.
 await loadAppRole();
}
async function apiRequest(path, { method = "GET", body } = {}) {
  if (!apiEnabled()) throw new Error("No se detectó la URL del backend. Abre la web desde Spring Boot (localhost:8080) o publica Netlify con el proxy /api configurado.");
  const config = window.CHAMBACERCA_CONFIG;
  const session = db ? (await db.auth.getSession()).data.session : null;
  if (!path.startsWith("/api/auth/") && path !== "/api/registro-dni" && !session?.access_token && !["/api/catalogos/distritos","/api/catalogos/oficios","/api/publicaciones/abiertas"].includes(path) && !/^\/api\/(?:resenas\/|perfiles\/[^/]+\/publico$)/.test(path)) throw new Error("Debes iniciar sesión para continuar.");
  const headers = { "Accept": "application/json" };
  if (body !== undefined) headers["Content-Type"] = "application/json";
  const publicRequest = method === "GET" && (
    path.startsWith("/api/catalogos/") || path === "/api/publicaciones/abiertas" ||
    path.startsWith("/api/resenas/") || /^\/api\/perfiles\/[^/]+\/publico$/.test(path)
  );
  if (session?.access_token && !publicRequest) headers.Authorization = `Bearer ${session.access_token}`;
  let response;
  try {
    response = await fetch(config.apiBaseUrl.replace(/\/$/, "") + path, {
      method, headers, body: body === undefined ? undefined : JSON.stringify(body)
    });
  } catch (_) { throw new Error("No se pudo conectar con Spring Boot. Comprueba que está ejecutándose en el puerto 8080."); }
  if (response.status === 204) return null;
  const kind = response.headers.get('content-type') || '';
  if (!kind.includes('json') && path.startsWith('/api/')) {
    throw new Error('La ruta API no está conectada a Spring Boot. En local abre http://localhost:8080; en Netlify activa el proxy /api con CHAMBACERCA_BACKEND_URL y publica de nuevo.');
  }
  const data = await response.json().catch(() => ({}));
  if (!response.ok) {
    if (response.status === 401 && method === 'GET' && db) {
      const refreshed = await db.auth.refreshSession().catch(() => ({ data: null, error: true }));
      const newToken = refreshed.data?.session?.access_token;
      if (newToken && newToken !== session?.access_token) {
        const retried = await fetch(config.apiBaseUrl.replace(/\/$/, '') + path, {
          method, headers: { ...headers, Authorization: `Bearer ${newToken}` }
        });
        if (retried.ok) return retried.status === 204 ? null : retried.json();
      }
    }
    const details = data.fields ? ": " + Object.entries(data.fields).map(([k, v]) => `${k}: ${v}`).join(", ") : "";
    const failure = new Error((data.error || data.detail || `Error HTTP ${response.status}`) + details);
    failure.status = response.status;
    throw failure;
  }
  return data;
}

const springRpcNames = new Set(["postular","aceptar_postulacion","cambiar_estado","calificar","programar_publicacion","iniciar_conversacion_directa","confirmar_servicio_directo","calificar_servicio_directo","proponer_reserva_directa","responder_reserva_directa","cancelar_reserva_agenda","bandeja_mensajes","marcar_mensajes_leidos"]);
function installSpringRpc() {
  if(!apiEnabled() || !db) return;
  const original=db.rpc.bind(db);
  originalSupabaseRpc = original;
  db.rpc=(name,params={})=>springRpcNames.has(name)
    ? apiRequest(`/api/rpc/${name}`,{method:'POST',body:params}).then(data=>({data,error:null})).catch(error=>({data:null,error}))
    : original(name,params);
}

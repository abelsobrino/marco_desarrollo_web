"use strict";
let springSessionAvailable = true;
let sessionRequestEpoch=0,sessionClosing=false;
const privateRequests=new Set();
function abortSessionRequests(){sessionRequestEpoch++;for(const c of privateRequests)c.abort();privateRequests.clear();}
function beginSessionLogout(){sessionClosing=true;abortSessionRequests();}
function endSessionLogout(){sessionClosing=false;}
function sessionAbort(){return new DOMException('Sesión cambiada','AbortError');}
function apiEnabled() { return springSessionAvailable && Boolean(window.CHAMBACERCA_CONFIG?.apiBaseUrl); }
async function verifySpringSession() {
 if(!db || !user)return;

 await loadAppRole();
}
async function apiRequest(path, { method = "GET", body, permit } = {}) {
  if (!apiEnabled()) throw new Error("No se detectó la URL del backend. Abre la web desde Spring Boot (localhost:8080) o publica Netlify con el proxy /api configurado.");
  const config = window.CHAMBACERCA_CONFIG;
  const publicRequest = method === "GET" && (
    path.startsWith("/api/catalogos/") || path.startsWith("/api/explorar/trabajadores") ||
    path.startsWith("/api/resenas/") || /^\/api\/perfiles\/[^/]+\/publico$/.test(path)
  );
  const authRequest=path.startsWith('/api/auth/')||path==='/api/registro-dni';
  const guarded=!publicRequest&&!authRequest;
  const epoch=sessionRequestEpoch;
  const verify=()=>{if(guarded&&(sessionClosing||epoch!==sessionRequestEpoch))throw sessionAbort();};
  verify();
  const controller=guarded?new AbortController():null;
  if(controller)privateRequests.add(controller);
  try{
  let session = db && !publicRequest ? (await db.auth.getSession()).data.session : null;
  verify();
  if(session?.access_token && !['/api/auth/login','/api/auth/admin/verify','/api/auth/admin/resend','/api/auth/desbloquear','/api/registro-dni'].includes(path)){

    let issued=0;try{const part=session.access_token.split('.')[1].replace(/-/g,'+').replace(/_/g,'/');issued=Number(JSON.parse(atob(part)).iat||0);}catch(_){}
    if(issued&&Date.now()/1000-issued>=870){verify();const refreshed=await db.auth.refreshSession();if(refreshed.error)throw new Error('Tu sesión venció. Inicia sesión nuevamente.');session=refreshed.data.session;}
  }
  if (!path.startsWith("/api/auth/") && path !== "/api/registro-dni" && !session?.access_token && !["/api/catalogos/distritos","/api/catalogos/oficios"].includes(path) && !path.startsWith("/api/explorar/trabajadores") && !/^\/api\/(?:resenas\/|perfiles\/[^/]+\/publico$)/.test(path)) throw new Error("Debes iniciar sesión para continuar.");
  const headers = { "Accept": "application/json" };
  const multipart=typeof FormData!=="undefined" && body instanceof FormData;
  if (body !== undefined && !multipart) headers["Content-Type"] = "application/json";
  if (permit) headers["X-Operation-Permit"] = permit;
  verify();
  if (session?.access_token && !publicRequest) headers.Authorization = `Bearer ${session.access_token}`;
  let response;
  try {
    response = await fetch(config.apiBaseUrl.replace(/\/$/, "") + path, {
      method, headers, signal:controller?.signal, cache: "no-store", body: body === undefined ? undefined : multipart ? body : JSON.stringify(body)
    });
  } catch (error) { if(error.name==="AbortError")throw error;verify();throw new Error("No se pudo conectar con Spring Boot. Comprueba que está ejecutándose en el puerto 8080."); }
  verify();
  if (response.ok && method !== "GET" && !/^\/api\/(auth|sesion|permisos|notificaciones|chats|directas)(\/|$)/.test(path)) invalidateReadCache();
  if (response.status === 204) return null;
  const kind = response.headers.get('content-type') || '';
  if (response.ok && !kind.includes('json') && path.startsWith('/api/')) {
    throw new Error('La ruta API no está conectada a Spring Boot. En local abre http://localhost:8080; en Netlify activa el proxy /api con CHAMBACERCA_BACKEND_URL y publica de nuevo.');
  }
  const data = await response.json().catch(() => ({}));
  verify();
  if (!response.ok) {
    if ((response.status===401||response.status===403)&&path.startsWith('/api/admin/')&&appRole==='ADMIN') { const status=await apiRequest('/api/auth/admin/status').catch(()=>null); if(status?.remaining_seconds===0)void lockAdmin(); }
    if (response.status === 401 && method === 'GET' && session?.access_token && db) {
      verify();
      const refreshed = await db.auth.refreshSession().catch(() => ({ data: null, error: true }));
      verify();
      const newToken = refreshed.data?.session?.access_token;
      if (newToken && newToken !== session?.access_token) {
        const retried = await fetch(config.apiBaseUrl.replace(/\/$/, '') + path, {
          method, signal:controller?.signal, cache: "no-store", headers: { ...headers, Authorization: `Bearer ${newToken}` }
        });
        verify();
        if (retried.ok) return retried.status === 204 ? null : retried.json();
      }
    }
    const details = data.fields ? ": " + Object.entries(data.fields).map(([k, v]) => `${k}: ${v}`).join(", ") : "";
    const failure = new Error((data.error || data.detail || `Error HTTP ${response.status}`) + details);
    failure.status = response.status;
    throw failure;
  }
  return data;
  } finally {if(controller)privateRequests.delete(controller);}
}

const springRpcNames = new Set(["aceptar_postulacion","cambiar_estado","programar_publicacion","iniciar_conversacion_directa","proponer_reserva_directa","responder_reserva_directa","cancelar_reserva_agenda"]);
function businessRpc(name,params={}) {
  if(!springRpcNames.has(name)) return Promise.resolve({data:null,error:new Error('Operación no permitida')});
  return apiRequest(`/api/rpc/${name}`,{method:'POST',body:params}).then(data=>({data,error:null})).catch(error=>({data:null,error}));
}

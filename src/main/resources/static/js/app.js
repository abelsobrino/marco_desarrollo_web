"use strict";
async function start() {
  const config = window.CHAMBACERCA_CONFIG;
  if (!config?.supabaseUrl || !config?.supabaseKey) {
    notice(
      "Falta conectar Supabase. Completa js/config.js. No se están mostrando datos de ejemplo.",
    );
    $("#resultados").innerHTML =
      "<article><h2>Conecta tu proyecto</h2><p>Configura Supabase con la URL y la clave publicable.</p></article>";
    return;
  }
  if (!window.supabase)
    throw new Error(
      "No se pudo cargar Supabase. Revisa tu conexión a Internet.",
    );

  const authKey = `sb-${new URL(config.supabaseUrl).hostname.split('.')[0]}-auth-token`;
  try { for (const suffix of ['', '-code-verifier', '-user']) localStorage.removeItem(authKey + suffix); } catch (_) {}

  const previousMeta=tabSessionRead();
  const hadTab=tabCanRestore(previousMeta);
  if(!hadTab)tabSessionClear(authKey);
  const restoreRoute=history.state?.ccRoute;
  recoverySession=hadTab && !!previousMeta.recovery;
  lastHumanActivity=hadTab?previousMeta.lastActivity:Date.now();
  db = window.supabase.createClient(config.supabaseUrl, config.supabaseKey, {
    auth: { storage: tabAuthStorage(), storageKey: authKey, persistSession: true, autoRefreshToken: true, detectSessionInUrl: true }
  });
  installSpringRpc();
  db.auth.onAuthStateChange((event, session) => {
    if (event === "PASSWORD_RECOVERY") { recoverySession = true; appRole = null; }
    if (event === "SIGNED_OUT") { tabSessionClear(authKey); clearSecurityTime(); recoverySession = false; appRole = null; profile = null; userSkills = []; window.userCoords = null; }
    if(session?.user){
      if(!user && !(hadTab&&previousMeta.userId===session.user.id&&event==='INITIAL_SESSION'))lastHumanActivity=Date.now();
      tabRememberUser(session,recoverySession);
    }
    user = session?.user || null;
    syncUser();
    if (event === "PASSWORD_RECOVERY")
      setTimeout(() => run(() => view("recuperacion")), 0);
    if (event === "SIGNED_OUT") {
      clearInterval(chatTimer);
      conversation = null;
      if (!["acceso", "registroVista"].includes(activeView) && !pendingAdminChallenge)
        setTimeout(() => run(() => view("acceso",{historyMode:"replace"})), 0);
    }
  });
  const session = await checked(db.auth.getSession());
  user = session.session?.user || null;
  if(user && hadTab && previousMeta.userId!==user.id && !recoverySession){await db.auth.signOut({scope:'local'});user=null;}
  if(user && hadTab && !recoverySession){
    try {await apiRequest('/api/sesion/restaurar');}
    catch(error){await db.auth.signOut({scope:'local'});tabSessionClear(authKey);user=null;notice('Vuelve a iniciar sesión para continuar.',true);}
  }
  if(!user && previousMeta && !hadTab)notice('Tu sesión anterior venció. Inicia sesión nuevamente.',true);
  syncUser();
  async function loadCatalog(name, endpoint) {
    if (apiEnabled()) {
      try {
        const rows = await apiRequest(endpoint);
        if (Array.isArray(rows) && rows.length > 0 && rows.every(row => row && row.id != null && row.nombre)) return rows;
      } catch (error) {
        console.warn(`Catálogo ${name}: Spring no respondió correctamente; consultando Supabase.`, error);
      }
    }
    const result = await db.from(name).select("*").order("nombre");
    if (result.error) throw new Error(`No se pudo cargar ${name}: ${result.error.message}`);
    return result.data || [];
  }
  const [districts, skills] = await Promise.all([
    loadCatalog("distritos", "/api/catalogos/distritos"),
    typeof cachedRead === "function" ? cachedRead("catalog:oficios", 60000, () => apiRequest("/api/catalogos/oficios")) : apiRequest("/api/catalogos/oficios"),
  ]);
  if(!Array.isArray(skills)||!skills.length||!skills.every(o=>o.categoria_id!=null))throw new Error("Catálogo no migrado. Ejecuta sql/2026-11-28-categorias.sql en Supabase.");
  catalogs = { distritos: districts, oficios: skills };
  document
    .querySelectorAll("select[name=distrito],select[name=distrito_id]")
    .forEach((s) =>
      fillSelect(
        s,
        districts,
        s.name === "distrito"
          ? "Todos los distritos"
          : "Selecciona un distrito",
      ),
    );
  setupCategories();
  if (user && recoverySession) {
    await view("recuperacion");
  } else if (user && activeView !== "recuperacion") {
    try {
      await verifySpringSession();
      syncUser();
      if(appRole!=='ADMIN'){
        await loadSessionProfile();
        await chooseMode(initialMode(),false);
      }
      if(restoreRoute?.owner===user.id && !adminLocked)await restoreNavigation(restoreRoute);
      else await view(appRole==='ADMIN'?'admin':'explorar',{historyMode:'replace'});
    } catch (error) {

      await db.auth.signOut();
      user=null;appRole=null;syncUser();
      await view('acceso',{historyMode:'replace'});
      notice('Por seguridad, vuelve a iniciar sesión para verificar tu correo.',true);
    }
  } else {
    await view(previousMeta?"acceso":"explorar",{historyMode:"replace"});
    if (!user && pendingAdminChallenge) {
      $('#adminOtpEmail').textContent=pendingAdminChallenge.email;
      await view('adminOtp');
    } else if(!user && pendingRecoveryEmail){
      $("#correoRecuperacion").textContent=pendingRecoveryEmail;
      await view("codigoRecuperacion");
    } else if(!user && pendingVerificationEmail){
      $('#correoVerificacion').textContent=pendingVerificationEmail;
      await view('verificacion');
    }
  }
}
run(start);

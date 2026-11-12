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
  db = window.supabase.createClient(config.supabaseUrl, config.supabaseKey);
  installSpringRpc();
  db.auth.onAuthStateChange((event, session) => {
    user = session?.user || null;
    syncUser();
    if (event === "PASSWORD_RECOVERY")
      setTimeout(() => run(() => view("recuperacion")), 0);
    if (event === "SIGNED_OUT") {
      clearInterval(chatTimer);
      conversation = null;
      if (!["explorar", "acceso", "registroVista", "adminOtp"].includes(activeView) && !pendingAdminChallenge)
        setTimeout(() => run(() => view("acceso")), 0);
    }
  });
  const session = await checked(db.auth.getSession());
  user = session.session?.user || null;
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
    loadCatalog("oficios", "/api/catalogos/oficios"),
  ]);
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
  document
    .querySelectorAll("select[name=oficio],select[name=oficio_id]")
    .forEach((s) =>
      fillSelect(
        s,
        skills,
        s.name === "oficio" ? "Todos los oficios" : "Selecciona un oficio",
      ),
    );
  if (user && activeView !== "recuperacion") {
    try {
      await verifySpringSession();
      syncUser();
      if(appRole==='ADMIN')await view('admin');
      else {
        await loadSessionProfile();
        await chooseMode(initialMode());
      }
    } catch (error) {
      // Una sesión administrativa anterior sin OTP verificado NO se reutiliza.
      await db.auth.signOut();
      user=null;appRole=null;syncUser();
      await view('acceso');
      notice('Por seguridad, vuelve a iniciar sesión para verificar tu correo.',true);
    }
  } else {
    await search(false);
    if (!user && pendingAdminChallenge) {
      $('#adminOtpEmail').textContent=pendingAdminChallenge.email;
      await view('adminOtp');
    } else if(!user && pendingVerificationEmail){
      $('#correoVerificacion').textContent=pendingVerificationEmail;
      await view('verificacion');
    }
  }
}
run(start);

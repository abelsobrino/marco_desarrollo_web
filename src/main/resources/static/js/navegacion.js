"use strict";
async function view(id) {
  if(adminLocked && user && appRole==='ADMIN')id="adminOtp";
  if (recoverySession && user) id="recuperacion";
  if (id === "recuperacion" && !recoverySession) id="acceso";
  if (
    [
      "perfil",
      "panel",
      "publicar",
      "chat",
      "detalle",
      "recuperacion",
      "eleccion",
      "bandeja",
      "notificaciones",
      "admin",
    ].includes(id) &&
    !user
  ) {
    notice("Inicia sesión o regístrate para continuar.");
    id = "acceso";
  }
  if(user && appRole==='ADMIN' && !['admin','recuperacion','adminOtp'].includes(id))id='admin';
  if(user && appRole!=='ADMIN' && id==='admin')throw new Error('Panel exclusivo para administradores.');
  if(id==='publicar' && user && !['CLIENTE','TRABAJADOR'].includes(appRole))throw new Error('No puedes publicar.');
  if (id === "bandeja" && activeView !== "bandeja") inboxPeer = null;
  activeView = id;
  if(id!=="explorar")searchGeneration++;
  clearInterval(chatTimer);
  chatTimer = null;
  document
    .querySelectorAll(".view")
    .forEach((el) => (el.hidden = el.id !== id));
  if (db && ["perfil","publicar","explorar"].includes(id) && catalogs.oficios.length) {
    catalogs.oficios=await apiRequest("/api/catalogos/oficios");setupCategories();
  }
  if (id === "perfil") await loadProfile();
  if (id === "admin") await loadAdmin();
  if (id === "publicar") {updatePublishLabels(); if(!permitState.get(permitScope())||permitState.get(permitScope()).deadline<=Date.now())await obtainPermit(permitScope());}
  if (id === "notificaciones") await refreshNotifications();
  if (id === "panel") { await loadPanel(); await loadAgenda(); }
  if (id === "bandeja") await refreshInbox();
  if (id === "explorar" && db) await search(true);
  if (id === "chat") {
    $("#mensajes").textContent = "Cargando conversación…";
    await loadMessages();
    chatTimer = setInterval(() => {
      if (!document.hidden) run(loadMessages);
    }, 5000);
  }
  document.querySelectorAll(".mobile-nav-item").forEach((button) => {
    button.classList.toggle("active", button.dataset.view === id && !button.dataset.scrollTarget);
    if (button.dataset.view !== id) button.removeAttribute("aria-current");
    else if (!button.dataset.scrollTarget) button.setAttribute("aria-current", "page");
  });
  window.scrollTo({ top: 0, behavior: "smooth" });
}
document
  .querySelectorAll("[data-view]")
  .forEach((b) =>
    b.addEventListener("click", () => run(async () => {
      await view(b.dataset.view);
      if (b.dataset.scrollTarget) {
        document.querySelectorAll(".mobile-nav-item").forEach(item => {
          item.classList.toggle("active", item === b);
          item.removeAttribute("aria-current");
        });
        b.setAttribute("aria-current", "page");
        document.getElementById(b.dataset.scrollTarget)?.scrollIntoView({ behavior: "smooth", block: "start" });
      }
    }, b)),
  );
function syncUser() {
  document.body.classList.toggle("recovery-session", recoverySession);
  document.body.classList.toggle("signed-in", !!user && !recoverySession);
  document.body.classList.toggle("admin-session",!!user && appRole==="ADMIN");
  // Primero sincronizar los elementos privados, y DESPUÉS ocultar los controles
  // exclusivos de cuentas normales. El orden inverso mostraría 'Cambiar de modo' a ADMIN.
  document.querySelectorAll(".private").forEach((el) => (el.hidden = !user));
  if($("#cambiarModo"))$("#cambiarModo").hidden=!user || !['CLIENTE','TRABAJADOR'].includes(appRole);
  if($("#navegacionMovil"))$("#navegacionMovil").hidden=!user||!['CLIENTE','TRABAJADOR'].includes(appRole);
  if($('#seleccionModo'))$('#seleccionModo').hidden=!!user;
  if($('#selectoresBusqueda'))$('#selectoresBusqueda').hidden=!!user;
  $("#salir").hidden = !user;
  $("#entrar").hidden = !!user;
  if (!user) {
    mode = "trabajadores";
    $("#modoEtiqueta").textContent = "SERVICIOS Y TRABAJO EN TU DISTRITO";
    $("#explorarTitulo").textContent = "¿Necesitas ayuda o buscas una chamba?";
    $("#explorarDescripcion").textContent =
      "Conectamos a quienes necesitan un trabajo con las personas que saben hacerlo.";
    $("#accionesModo").hidden = true;
    $("#verTrabajadores").classList.add("primary");
    $("#verTrabajos").classList.remove("primary");
  }
  if (sessionOwner !== (user?.id || null)) {
    clearInterval(inboxTimer);
    stopNotifications();
    inboxRows = [];
    sessionOwner = user?.id || null;
    $("#badgeMensajes").hidden = true;
    $("#badgeMensajesMovil").hidden = true;
    $("#listaConversaciones").replaceChildren();
    $("#mensajes").replaceChildren();
    $("#misPublicaciones").replaceChildren();
    $("#misPostulaciones").replaceChildren();
    if (user && !recoverySession) startNotifications();
  }
  // El administrador solo usa notificaciones: nunca consultar chats de servicio.
  // Al iniciar sesión appRole puede ser null; activar el buzón únicamente
  // cuando loadAppRole() confirme que se trata de una cuenta normal.
  const userCanUseInbox = !recoverySession && !!user && ['CLIENTE', 'TRABAJADOR'].includes(appRole);
  if (!userCanUseInbox) {
    clearInterval(inboxTimer);
    inboxTimer = null;
  } else if (!inboxTimer) {
    setTimeout(() => {
      if (user && ['CLIENTE', 'TRABAJADOR'].includes(appRole))
        refreshInbox().catch(() => {});
    }, 0);
    inboxTimer = setInterval(() => {
      if (!document.hidden && user && ['CLIENTE', 'TRABAJADOR'].includes(appRole))
        refreshInbox().catch(() => {});
    }, 5000);
  }
}

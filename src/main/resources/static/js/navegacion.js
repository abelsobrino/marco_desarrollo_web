"use strict";
const routeNames={explorar:'explorar',acceso:'acceso',registroVista:'registro',eleccion:'eleccion',recuperacion:'recuperacion',perfil:'perfil',perfilPublico:'trabajador',publicar:'publicar',panel:'actividad',detalle:'detalle',bandeja:'mensajes',chat:'chat',notificaciones:'notificaciones',verificacion:'verificacion',codigoRecuperacion:'codigo-recuperacion',adminOtp:'admin/verificacion',admin:'admin'};
let detailRouteId=null, adminRouteTab='usuarios', restoringNavigation=false;
function navigationState(id){
 return {id,owner:user?.id||null,mode,detail:id==='detalle'?detailRouteId:null,worker:id==='perfilPublico'?perfilPublicoConsultado:null,origin:id==='perfilPublico'?perfilPublicoOrigen:null,chat:id==='chat'?conversation:null,tab:id==='admin'?adminRouteTab:null};
}
function recordNavigation(id,historyMode='push'){
 if(restoringNavigation||historyMode==='none'||!routeNames[id])return;
 const route=navigationState(id), old=history.state?.ccRoute;
 const url='#/'+routeNames[id]+(id==='admin'&&route.tab?'/'+route.tab:'');
 if(JSON.stringify(old)===JSON.stringify(route)&&location.hash===url)return;
 const replace=historyMode==='replace'||!old||old.owner!==route.owner||id==='adminOtp'||id==='recuperacion';
 history[replace?'replaceState':'pushState']({ccRoute:route},'',url);
}
async function restoreNavigation(route){
 if(!route||!routeNames[route.id])return view(user?(appRole==='ADMIN'?'admin':'explorar'):'acceso',{historyMode:'replace'});
 if(route.owner!==(user?.id||null))return view(user?(appRole==='ADMIN'?'admin':'explorar'):'acceso',{historyMode:'replace'});
 restoringNavigation=true;
 try{
  document.querySelectorAll('dialog[open]').forEach(d=>d.close());
  document.querySelectorAll('.modal.show').forEach(d=>window.bootstrap?.Modal.getInstance(d)?.hide());
  if(user&&appRole!=='ADMIN'&&['trabajos','trabajadores'].includes(route.mode)&&route.mode!==mode)await chooseMode(route.mode==='trabajos'?'trabajar':'contratar',false);
  if(adminLocked||recoverySession)await view(adminLocked?'adminOtp':'recuperacion');
  else if(route.id==='perfilPublico'&&route.worker){await openWorkerProfile(route.worker);perfilPublicoOrigen=route.origin||'explorar';}
  else if(route.id==='detalle'&&route.detail&&user)await loadDetail(route.detail);
  else if(route.id==='chat'&&route.chat&&user)await openConversation(route.chat);
  else if(['perfilPublico','detalle','chat'].includes(route.id))await view(user?'panel':'explorar');
  else if(route.id==='adminOtp'&&!pendingAdminChallenge)await view(user&&appRole==='ADMIN'?'admin':'acceso');
  else {await view(route.id);if(activeView==='admin'&&route.tab)selectAdminTab(route.tab,false);}
 }catch(error){if(error?.name==="AbortError")return;await view(user&&appRole!=='ADMIN'?'explorar':user?'admin':'acceso');notice(errorText(error),true);}
 finally{restoringNavigation=false;recordNavigation(activeView,'replace');}
}
window.addEventListener('popstate',event=>{if(db)void run(()=>restoreNavigation(event.state?.ccRoute));});

async function view(id,{historyMode="push"}={}) {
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
  if(user && appRole!=='ADMIN' && ['admin','adminOtp','acceso','registroVista','verificacion','codigoRecuperacion'].includes(id))id='explorar';
  if(!user&&id==='adminOtp'&&!pendingAdminChallenge)id='acceso';
  if(id==='publicar' && user && !['CLIENTE','TRABAJADOR'].includes(appRole))throw new Error('No puedes publicar.');
  if (id === "bandeja" && activeView !== "bandeja") inboxPeer = null;
  activeView = id;
  recordNavigation(id,historyMode);
  if(id!=="explorar")searchGeneration++;
  clearInterval(chatTimer);
  chatTimer = null;
  document
    .querySelectorAll(".view")
    .forEach((el) => (el.hidden = el.id !== id));
  if (db && ["perfil","publicar","explorar"].includes(id) && catalogs.oficios.length) {
    const next = typeof cachedRead === "function" ? await cachedRead("catalog:oficios", 60000, () => apiRequest("/api/catalogos/oficios")) : await apiRequest("/api/catalogos/oficios");
    if (activeView !== id) return;
    if (JSON.stringify(next) !== JSON.stringify(catalogs.oficios)) { invalidateReadCache(); catalogs.oficios=next; setupCategories(); }
  }
  if (id === "perfil") await loadProfile();
  if (id === "admin") await loadAdmin();
  if (id === "publicar") {updatePublishLabels(); if(!permitState.get(permitScope()))await obtainPermit(permitScope());updateSecurityClocks();}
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
    abortSessionRequests();
    if (typeof invalidateReadCache === "function") invalidateReadCache();
    searchGeneration++;
    $("#resultados")?.replaceChildren();
    directInboxRows=[];conversation=null;clearInterval(chatTimer);chatTimer=null;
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

const homeLink = document.querySelector('a.brand');
if (homeLink) homeLink.addEventListener('click', event => {
  event.preventDefault();
  run(() => view(user && appRole === 'ADMIN' ? 'admin' : 'explorar'));
});

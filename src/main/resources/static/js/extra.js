"use strict";
let dniValidated = null, directInboxRows = [], notificationTimer = null, notificationChannel = null;
window.userCoords = null;
function distanciaAlDestino(distritoId) {
  const dest = distritoCoords(distritoId);
  const orig = window.userCoords || (profile?.distrito_id ? distritoCoords(profile.distrito_id) : null);
  return orig && dest ? distanciaKm(orig.lat, orig.lon, dest.lat, dest.lon) : null;
}
$("#verTerminos").onclick = () => $("#terminosDialog").showModal();
$("#cerrarTerminos").onclick = () => $("#terminosDialog").close();
$("#registroDni").addEventListener("input", () => {
  dniValidated = null; $("#registroNombre").value = "";
  $("#estadoDni").textContent = "Verifica el DNI antes de registrarte.";
});
$("#validarDni").onclick = () => run(async () => {
  requireDB();
  const dni = $("#registroDni").value.trim();
  if (!/^\d{8}$/.test(dni)) throw new Error("El DNI debe tener ocho números.");
  const {data, error} = {data:await apiRequest('/api/registro-dni',{method:'POST',body:{accion:'validar',dni}}),error:null};
  if (error || data?.error) throw new Error(data?.error || "No se pudo consultar el DNI.");
  if (!data?.ok || !data?.nombre) throw new Error("No se encontraron los nombres del DNI.");
  dniValidated = {dni, nombre:data.nombre};
  $("#registroNombre").value = data.nombre;
  $("#estadoDni").textContent = "✓ Datos encontrados. Completa tu fecha de nacimiento.";
}, $("#validarDni"));
function bindDirectButtons() {
  $("#resultados").querySelectorAll("[data-direct]").forEach(button => button.onclick = () => run(async () => {
    requireUser();
    const {data, error} = await businessRpc("iniciar_conversacion_directa", {p_destinatario:button.dataset.direct});
    if(error) throw error;
    await openConversation("direct:" + data);
  }, button));
}
async function refreshDirectInbox() {
  const owner=user?.id;const rows=await apiRequest('/api/directas');if(owner===user?.id&&!sessionClosing)directInboxRows=rows;
}
function appendDirectInbox(){
  const list = $("#listaConversaciones");
  if(!list) return;
  for (const r of directInboxRows) {
    const button = document.createElement("button"); button.className="conversation-row";
    button.innerHTML = `<span class="person-initial" aria-hidden="true"><i class="fa-solid fa-user"></i></span><span class="conversation-text"><strong>${esc(r.nombre)}</strong><small>Conversación directa</small><span>Ver mensajes y reservas</span></span><span class="conversation-meta"><i class="fa-solid fa-chevron-right" aria-hidden="true"></i></span>`;
    button.onclick = () => run(()=>openConversation("direct:"+r.id),button);
    list.append(button);
  }
}
async function loadDirectMessages(){
  const id = conversation.slice(7);
  const rows = await apiRequest(`/api/directas/${id}/mensajes`);
  if(conversation !== "direct:"+id) return;
  $("#mensajes").innerHTML = rows.map(m=>`<div class="message ${m.autor_id===user.id?"mine":""}"><strong>${m.autor_id===user.id?"Tú":"Contacto"}</strong><p>${esc(m.contenido)}</p><small>${esc(new Date(m.creado_en).toLocaleString("es-PE"))}</small></div>`).join("") || "<p>Inicia la conversación para coordinar el servicio.</p>";

}
async function sendDirectMessage(f,form){
  const message = String(f.get("contenido")||"").trim();
  if(!message || message.length>2000) throw new Error("Mensaje inválido.");
  await apiRequest(`/api/directas/${conversation.slice(7)}/mensajes`,{method:'POST',body:{contenido:message}});
  form.reset(); await loadDirectMessages(); await refreshInbox();
}
async function refreshNotifications(){
  if(!user || !db) return;
  const rows = await apiRequest('/api/notificaciones');
  const pending=rows.filter(r=>!r.leida).length;
  const badge=$("#badgeNotificaciones"); badge.textContent=pending>99?"99+":pending;badge.hidden=!pending;
  if(activeView!=="notificaciones")return;
  const list=$("#listaNotificaciones");
  list.innerHTML=rows.map((r,i)=>`<article class="notification-item ${r.leida?'':'pending'}"><strong>${esc(r.titulo)}</strong><p>${esc(r.detalle)}</p><small>${esc(new Date(r.creada_en).toLocaleString('es-PE'))}</small><div class="notification-actions">${r.leida?'':`<button data-notification="${esc(r.id)}">Marcar leída</button>`}${r.cc_tipo==='seguimiento'&&r.cc_objetivo?`<button class="primary" data-notification-open="${i}">Ver seguimiento</button>`:r.cc_tipo==='publicacion'&&r.cc_objetivo?`<button class="primary" data-notification-open="${i}">Ver postulantes</button>`:r.cc_tipo==='reserva'&&r.cc_objetivo?`<button class="primary" data-notification-open="${i}">Ver propuesta y horario</button>`:/horario|reserva|postulaci|propuesta/i.test(r.titulo)?`<button data-notification-open="${i}">Ver mi actividad</button>`:''}</div></article>`).join('')||'<p>Sin notificaciones por ahora.</p>';
  list.querySelectorAll('[data-notification]').forEach(b=>b.onclick=()=>run(async()=>{await apiRequest(`/api/notificaciones/${b.dataset.notification}/leida`,{method:'PATCH'});await refreshNotifications();},b));
  list.querySelectorAll('[data-notification-open]').forEach(b=>b.onclick=()=>run(async()=>{const r=rows[Number(b.dataset.notificationOpen)];if(!r.leida)await apiRequest(`/api/notificaciones/${r.id}/leida`,{method:'PATCH'});if(r.cc_tipo==='publicacion'&&r.cc_objetivo)await loadDetail(r.cc_objetivo);else if(r.cc_tipo==='reserva'&&r.cc_objetivo){const dest=await apiRequest(`/api/contrataciones/reservas/${r.cc_objetivo}/destino`);await focusContract(dest.tipo,dest.id);}else if(r.cc_tipo==='seguimiento'&&r.cc_objetivo)await focusContract('publicacion',r.cc_objetivo);else{contractFilter='todas';await view('panel');$('#contratosPanel')?.scrollIntoView({block:'start'});}},b));
}
$("#leerTodas").onclick=()=>run(async()=>{
  requireUser(); await apiRequest('/api/notificaciones/leer-todas',{method:'POST'});await refreshNotifications();
});
function stopNotifications(){clearInterval(notificationTimer); notificationTimer=null;if(notificationChannel&&db)db.removeChannel(notificationChannel);notificationChannel=null;$("#badgeNotificaciones").hidden=true;}
function startNotifications(){
  stopNotifications();
  refreshNotifications().catch(()=>{});
  notificationTimer=setInterval(()=>{if(!document.hidden)refreshNotifications().catch(()=>{});},10000);
  notificationChannel=db.channel("alertas-"+user.id).on("postgres_changes",{event:"INSERT",schema:"public",table:"notificaciones",filter:"usuario_id=eq."+user.id},payload=>{
    if(document.hidden || !user) return;
    notice(payload.new?.titulo||"Tienes una nueva notificación");
    refreshNotifications().catch(()=>{});
  }).subscribe();
}
async function directServiceActions(){
 if(!conversation?.startsWith('direct:'))return;
 const id=conversation.slice(7),box=$('#chatTrabajo');if(!box)return;
 if(!directInboxRows.some(r=>r.id===id))await refreshDirectInbox();
 if(conversation!=='direct:'+id)return;
 const row=directInboxRows.find(r=>r.id===id);box.replaceChildren(document.createTextNode('Conversación directa · Acuerda los detalles antes de comenzar. '));
 if(row?.cliente_id===user.id){const b=document.createElement('button');b.type='button';b.className='primary';b.textContent='Proponer fecha y horario';b.onclick=()=>proposeSchedule(`/api/contrataciones/directas/${id}/horario`,null,today(),async()=>{await refreshDirectInbox();});box.append(b);}
 const actividad=document.createElement('button');actividad.type='button';actividad.textContent='Ver contrataciones';actividad.onclick=()=>run(async()=>{await view('panel');$('#contratosPanel')?.scrollIntoView({block:'start'});},actividad);box.append(' ',actividad);
}

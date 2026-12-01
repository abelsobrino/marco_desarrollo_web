"use strict";
async function loadMessages() {
  requireUser();

  if (messagesPending || !conversation) {
    return;
  }

  messagesPending = true;

  if (conversation.startsWith("direct:")) { try { await loadDirectMessages(); } finally { messagesPending = false; } return; }
  const id = conversation;
  const owner = user.id;

  try {
    const pageSize = 500;
    let from = 0;
    let rows = [];

    while (true) {
      const batch=await apiRequest(`/api/chats/postulaciones/${encodeURIComponent(id)}/mensajes?offset=${from}`);

      rows.push(...batch);

      if (batch.length < pageSize) {
        break;
      }

      from += pageSize;
    }

    if (id !== conversation || owner !== user?.id || activeView !== "chat") {
      return;
    }

    const box = $("#mensajes");

    const nearBottom = box.scrollHeight - box.scrollTop - box.clientHeight < 70;

    box.innerHTML =
      rows
        .map(
          (m) => `
            <div class="message ${m.autor_id === owner ? "mine" : ""}">

              <strong>
                ${esc(m.perfiles?.nombre || "Usuario")}
              </strong>

              <p>
                ${esc(m.contenido)}
              </p>

              <small>
                ${esc(new Date(m.creado_en).toLocaleString("es-PE"))}
              </small>

            </div>
          `,
        )
        .join("") ||
      `
        <p>
          Aún no hay mensajes.
          Saluda y coordina los detalles del trabajo.
        </p>
      `;

    if (nearBottom) {
      box.scrollTop = box.scrollHeight;
    }

    const pending = rows
      .filter((m) => m.autor_id !== owner && !m.leido_en)
      .map((m) => m.id);

    if (pending.length && !document.hidden) {
      await apiRequest(`/api/chats/postulaciones/${encodeURIComponent(id)}/leidos`,{method:'POST'});

      await refreshInbox();
    }
  } finally {
    messagesPending = false;
  }
}
onSubmit("#mensajeForm", async (f, form) => {
  requireUser();
  if (conversation?.startsWith("direct:")) { await sendDirectMessage(f, form); return; }
  await apiRequest(`/api/chats/postulaciones/${encodeURIComponent(conversation)}/mensajes`,{method:'POST',body:{contenido:String(f.get('contenido')||'').trim()}});
  form.reset();
  await loadMessages();
  await refreshInbox();
  $("#mensajes").scrollTop = $("#mensajes").scrollHeight;
});
async function refreshInbox() {

  if (!user || !db || inboxPending || !['CLIENTE', 'TRABAJADOR'].includes(appRole)) return;
  inboxPending = true;
  const owner = user.id;
  try {
    const [jobsResult, directResult] = await Promise.allSettled([
      apiRequest("/api/chats/postulaciones").then(data=>({data,error:null})).catch(error=>({data:null,error})),
      refreshDirectInbox(),
    ]);
    if (owner !== user?.id) return;
    const jobs = jobsResult.status === "fulfilled" ? jobsResult.value : null;

    const resolvedJobs = jobs;
    inboxRows = resolvedJobs && !resolvedJobs.error ? resolvedJobs.data || [] : [];
    if (directResult.status === "rejected") directInboxRows = [];
    const directCount=await apiRequest('/api/directas/no-leidos');
    if (owner !== user?.id) return;
    const count = inboxRows.reduce((sum, r) => sum + Number(r.no_leidos), 0)
      + (!directCount.error ? Number(directCount.count || 0) : 0);
    const badge = $("#badgeMensajes");
    badge.textContent = count > 99 ? "99+" : String(count);
    badge.hidden = count === 0;
    const mobileBadge = $("#badgeMensajesMovil");
    if (mobileBadge) { mobileBadge.textContent = badge.textContent; mobileBadge.hidden = count === 0; }
    $("#btnMensajes").setAttribute("aria-label", count ? `Mensajes, ${count} sin leer` : "Mensajes");
    $("#btnMensajes").title = count ? `${count} mensajes sin leer` : "Mensajes";
    $("#estadoBandeja").textContent = resolvedJobs?.error && !directInboxRows.length
      ? (resolvedJobs.error.status === 403
        ? "Tu sesión no tiene permiso para consultar los mensajes. Comprueba el rol y la versión del backend."
        : "No se pudieron cargar los chats. Revisa el estado del servidor.")
      : "";
    if (activeView === "bandeja") renderInbox();
  } catch (e) {
    if (owner === user?.id) $("#estadoBandeja").textContent = "No se pudieron actualizar todos los mensajes. Intenta de nuevo.";
    throw e;
  } finally {
    inboxPending = false;
  }
}

let inboxTipo = "directas";
function groupInbox(jobs,direct,archived){
 const rows=[...jobs.map(r=>({...r,chat:r.conversacion_id})),...direct.map(r=>({...r,chat:'direct:'+r.id,conversacion_id:'direct:'+r.id,ultima_fecha:r.creado_en,ultimo_mensaje:'Ver mensajes y reservas',titulo:r.titulo||'Conversación directa'}))].filter(r=>Boolean(r.archivado)===archived).sort((a,b)=>String(b.ultima_fecha).localeCompare(String(a.ultima_fecha)));
 const groups=new Map();for(const r of rows){if(!groups.has(r.persona_id))groups.set(r.persona_id,[]);groups.get(r.persona_id).push(r);}return groups;
}
function renderInbox() {
 const list=$('#listaConversaciones');const archived=inboxTipo==='postulaciones';
 document.querySelectorAll('[data-inbox-tab]').forEach(button=>{const selected=button.dataset.inboxTab===inboxTipo;button.classList.toggle('btn-primary',selected);button.classList.toggle('btn-outline-primary',!selected);button.setAttribute('aria-pressed',String(selected));});
 const groups=groupInbox(inboxRows,directInboxRows,archived);
 if(inboxPeer&&!groups.has(inboxPeer))inboxPeer=null;
 const threads=inboxPeer?groups.get(inboxPeer):null;
 const rows=threads||[...groups.values()].map(group=>({...group[0],no_leidos:group.reduce((n,r)=>n+Number(r.no_leidos||0),0),thread_count:group.length}));
 list.innerHTML=(threads?'<button type="button" id="volverPersonas" class="text-button">← Todas las personas</button>':'')+rows.map(r=>`<button type="button" class="conversation-row" data-peer="${esc(r.persona_id)}" data-conversation="${esc(r.chat)}"><span class="person-initial" aria-hidden="true">${esc(r.nombre?.slice(0,1)?.toUpperCase()||'?')}</span><span class="conversation-text"><strong>${esc(r.nombre)}</strong><small>${r.thread_count>1?`${r.thread_count} conversaciones · Selecciona un chat`:esc(r.titulo)}</small><span>${esc(r.ultimo_mensaje||'Ver conversación')}</span></span><span class="conversation-meta"><small>${esc(new Date(r.ultima_fecha).toLocaleDateString('es-PE'))}</small>${Number(r.no_leidos)?`<span class="unread-count">${Number(r.no_leidos)}</span>`:''}</span></button>`).join('');
 if(!rows.length)list.innerHTML=`<article class="empty-inbox"><h2>${archived?'No tienes chats anteriores':'No tienes conversaciones activas'}</h2><p>${archived?'Los chats de trabajos terminados o cancelados se conservan aquí.':'Las conversaciones de trabajos pendientes o activos se muestran aquí.'}</p></article>`;
 $('#volverPersonas')?.addEventListener('click',()=>{inboxPeer=null;renderInbox();});
 list.querySelectorAll('[data-conversation]').forEach(b=>b.onclick=()=>run(async()=>{if(!inboxPeer&&(groups.get(b.dataset.peer)||[]).length>1){inboxPeer=b.dataset.peer;renderInbox();}else await openConversation(b.dataset.conversation);},b));
}
document.querySelectorAll("[data-inbox-tab]").forEach(button => {
  button.onclick = () => { inboxTipo = button.dataset.inboxTab; inboxPeer = null; renderInbox(); };
});

async function openConversation(id) {
  requireUser();

  if(!inboxRows.some(r=>r.conversacion_id===id)&&!directInboxRows.some(r=>"direct:"+r.id===id)){await refreshInbox();}
  conversation = id;

  const thread = inboxRows.find((r) => r.conversacion_id === id);

  const directo = id.startsWith("direct:") ? directInboxRows.find(r=>r.id===id.slice(7)) : null;
  $("#chatNombre").textContent = thread?.nombre || directo?.nombre || "Conversación";
  $("#chatTrabajo").textContent = directo ? "Conversación directa · Coordina los detalles con tu contacto." : (thread?.titulo || "Coordina aquí los detalles del trabajo.");

  await view("chat");
  if(id.startsWith("direct:")) await directServiceActions();
  else if(thread){
   const box=$('#chatTrabajo');const progress=document.createElement('button');progress.type='button';progress.textContent='Ver seguimiento';progress.onclick=()=>run(()=>focusContract('publicacion',thread.publicacion_id),progress);box.append(' ',progress);
   if(thread.cliente_id===user.id&&thread.estado==='abierta'&&!thread.archivado){const b=document.createElement('button');b.type='button';b.className='primary';b.textContent='Proponer fecha y horario';b.onclick=()=>proposeSchedule(`/api/contrataciones/postulaciones/${id}/horario`,thread.titulo,thread.fecha,()=>focusContract('publicacion',thread.publicacion_id),thread.precio_propuesto??thread.pago);box.append(' ',b);}
  }
}
$("#actualizarBandeja").onclick = () =>
  run(refreshInbox, $("#actualizarBandeja"));
document.addEventListener("visibilitychange", () => {
  if (!document.hidden && user) {
    refreshInbox().catch(() => {});
    if (activeView === "chat") run(loadMessages);
  }
});

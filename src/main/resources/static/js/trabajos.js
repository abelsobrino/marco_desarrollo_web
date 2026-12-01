"use strict";
function updatePublishLabels(){
 const helper=mode==='trabajos';
 $('#tituloPublicar').textContent=helper?'Busca un ayudante para tu trabajo':'Publica el trabajo que necesitas';
 $('#descripcionPublicar').textContent=helper?'Eres trabajador: solicita apoyo para una tarea concreta. Tu publicación se identificará como «Ayudante requerido» y otros trabajadores podrán proponerse.':'Eres cliente: indica el oficio, la fecha y el pago para recibir propuestas de trabajadores.';
 $('#precioNegociableLabel').hidden=helper;
 $('#imagenesReferenciaLabel').hidden=helper;
 $('#botonPublicar').innerHTML=helper?'<i class="fa-solid fa-people-group"></i> Publicar búsqueda de ayudante':'<i class="fa-solid fa-circle-plus"></i> Publicar trabajo';
 $('#publicacionForm [name=titulo]').placeholder=helper?'Busco ayudante para instalación eléctrica':'Necesito reparar una fuga en la cocina';
}
onSubmit("#publicacionForm", async (f, form) => {
  requireUser();
  if(!['CLIENTE','TRABAJADOR'].includes(appRole))throw new Error('El administrador no puede publicar.');
  const scope=permitScope(), permit=permitHeader(scope);
  const nuevaPublicacion = {
    titulo: String(f.get("titulo")).trim(),
    descripcion: String(f.get("descripcion")).trim(),
    oficio_id: Number(f.get("oficio_id")),
    distrito_id: Number(f.get("distrito_id")),
    fecha: f.get("fecha"),
    hora_requerida: f.get("hora_requerida") || null,
    pago: Number(f.get("pago")),
    modalidad_pago: f.get("modalidad_pago"),
    precio_negociable: f.has('precio_negociable'),
    imagen_paths: []
  };
  if (solicitudVencida(nuevaPublicacion)) throw new Error("La fecha u hora de la solicitud ya pasó.");
  if(mode==='trabajos'){
    try{await apiRequest('/api/trabajador/ayudantes',{method:'POST',body:nuevaPublicacion,permit});}catch(e){if(e.status===403)clearPermit(scope);throw e;}
    notice('Búsqueda de ayudante publicada.');
  }else{
    const files=Array.from($('#imagenesReferencia').files || []);
    if(files.length>3)throw new Error('Puedes añadir hasta tres imágenes.');
    const uploaded=[];
    try{
      for(const file of files){
        if(file.size>5*1024*1024 || !['image/jpeg','image/png','image/webp'].includes(file.type))
          throw new Error('Cada imagen debe ser JPG, PNG o WebP y pesar como máximo 5 MB.');
        const extension=file.type==='image/jpeg'?'jpg':file.type.split('/')[1];
        const path=`${user.id}/${crypto.randomUUID()}.${extension}`;
        await checked(db.storage.from('referencias').upload(path,file,{upsert:false,contentType:file.type}));
        uploaded.push(path);
      }
      nuevaPublicacion.imagen_paths=uploaded;
      await apiRequest('/api/publicaciones',{method:'POST',body:nuevaPublicacion,permit});
    }catch(error){
      if(error.status===403)clearPermit(scope);
      if(uploaded.length)await db.storage.from('referencias').remove(uploaded).catch(()=>{});
      throw error;
    }
    notice('Trabajo publicado.');
  }
  clearPermit(scope);
  form.reset();
  configureCategory(form);
  await view('panel');
});
$("#publicacionForm [name=fecha]").min = today();
onSubmit("#filtros", async () => {
  requireDB();
  invalidateReadCache();
  await search(true);
});
function workerCard(p) {
  const skills = p.perfil_oficios || [];
  const ratings = [...(p.calificaciones || []), ...(p.calificaciones_directas || [])];

  const avg = ratings.length
    ? (ratings.reduce((s, r) => s + r.puntuacion, 0) / ratings.length).toFixed(
        1,
      )
    : null;

  const photo = p.foto_path
    ? db.storage.from("avatares").getPublicUrl(p.foto_path).data.publicUrl
    : null;

  const km = distanciaAlDestino(p.distrito_id);
  const distrito = nameOf("distritos", p.distrito_id) || "Distrito no indicado";
  const ubicacionTxt = `<p class="worker-distance">📍 ${esc(distrito)}${km !== null ? ` · A ${km.toFixed(1)} km de ti aproximadamente` : ""}</p>`;

  return `
    <article class="worker-card">

      ${
        photo
          ? `<img
              class="avatar"
              src="${esc(photo)}"
              alt="Foto de ${esc(p.nombre)}"
              loading="lazy"
            >`
          : ""
      }

      <h2>${esc(p.nombre)}</h2>

      ${ubicacionTxt}

      <div>
        ${skills
          .map(
            (s) => `
              <span class="tag">
                ${esc(nameOf("oficios", s.oficio_id))}
                · ${s.experiencia} años
              </span>
            `,
          )
          .join("")}
      </div>

      <p>
        ${esc(p.presentacion || "Sin presentación todavía.")}
      </p>

      <p class="worker-reviews">
        ${
          avg
            ? `★ ${avg} / 5 · ${ratings.length} reseñas`
            : "Sin calificaciones aún"
        }
      </p>

      <p class="muted">${Number(p.trabajos_realizados || 0)} trabajos finalizados · <strong>${esc(reputationLevel(p.trabajos_realizados,p.total_resenas,p.promedio,p.cumplimiento))}</strong></p>
      <div class="d-flex flex-wrap gap-2">
        <button type="button" data-worker-profile="${esc(p.id)}"><i class="fa-solid fa-user" aria-hidden="true"></i> Perfil y reseñas</button>
        ${user && user.id !== p.id ? `<button class="primary" data-direct="${esc(p.id)}"><i class="fa-solid fa-comment-dots" aria-hidden="true"></i> Enviar mensaje</button>` : user?.id === p.id ? "" : "<small>Inicia sesión para conversar.</small>"}
      </div>
    </article>
  `;
}
function etiquetaEstado(value) {
  const labels = { abierta: "Abierto", asignada: "Asignado", finalizada: "Finalizado", cancelada: "Cancelado", pendiente: "Pendiente", confirmada: "Confirmado", programado: "Programado", cancelado: "Cancelado" };
  const text = String(value || "").toLowerCase();
  return labels[text] || (text ? text.charAt(0).toUpperCase() + text.slice(1) : "Sin estado");
}
function vencimientoSolicitud(p) {
  const raw=String(p.hora_requerida||"");
  const hora = raw ? (raw.length===5?raw+":00":raw) : "23:59:59.999";
  return Date.parse(`${p.fecha}T${hora}-05:00`);
}
function solicitudVencida(p, ahora=Date.now()) { return vencimientoSolicitud(p)<=ahora; }
function ordenarSolicitudes(rows) {
  return [...rows].sort((a,b)=>{
    const applied=Number(Boolean(a.postulado))-Number(Boolean(b.postulado));
    if(applied)return applied;
    const km=p=>distanciaAlDestino(p.distrito_id)??(profile?.distrito_id && Number(profile.distrito_id)===Number(p.distrito_id)?0:Infinity);
    const distancia=km(a)-km(b);
    return distancia || vencimientoSolicitud(a)-vencimientoSolicitud(b) || String(a.id).localeCompare(String(b.id));
  });
}
function markApplicationSent(button){
  const card=button.closest('.job-card');
  if(button.hasAttribute('data-helper-apply'))button.dataset.helperType='ayudante';
  const tag=card?.querySelector('.job-card-top .tag');
  if(tag)tag.innerHTML='<span class="application-status">Postulado</span>';
  button.disabled=true;button.removeAttribute('data-apply');button.removeAttribute('data-helper-apply');button.textContent='Propuesta enviada';button.classList.add('application-sent');
  if(card&&!card.querySelector('[data-view-application]')){const b=document.createElement('button');b.type='button';b.dataset.viewApplication=card.dataset.jobId;b.dataset.contractType=button.dataset.helperType||'publicacion';b.textContent='Ver postulación';button.after(b);}
}
function fechaSolicitud(p) { return `${p.fecha}${p.hora_requerida?' · '+String(p.hora_requerida).slice(0,5):''}`; }
function jobCard(p, extra = "") {
  const km = distanciaAlDestino(p.distrito_id);
  const distanciaTxt =
    km !== null
      ? `<p class="muted">📍 A ${km.toFixed(1)} km de ti (aprox.)</p>`
      : "";
  const images=Array.isArray(p.imagen_paths)?p.imagen_paths:[];
  const photos=images.slice(0,3).map(path=>{
    const url=db.storage.from('referencias').getPublicUrl(path).data.publicUrl;
    return `<img src="${esc(url)}" alt="Imagen de referencia del trabajo" loading="lazy" class="job-reference">`;
  }).join('');
  const cat=categoryLabel(p.oficio_id), trade=tradeLabel(p.oficio_id);
  const district=nameOf("distritos",p.distrito_id)||"Distrito no indicado";
  return `<article class="job-card" data-job-id="${esc(p.id)}" data-job-deadline="${vencimientoSolicitud(p)}"><div class="job-card-top"><span class="job-category">${esc(cat)}</span><span class="tag">${p.postulado?'<span class="application-status">Postulado</span>':esc(etiquetaEstado(p.estado))}</span></div>
  <h2 class="job-title">${esc(p.titulo)}</h2>${Number(p.cliente_resenas)>0?`<p class="muted">Contratante: ★ ${Number(p.cliente_promedio).toFixed(1)} / 5 · ${Number(p.cliente_resenas)} reseñas</p>`:''}<p class="job-location"><i class="fa-solid fa-location-dot" aria-hidden="true"></i> ${esc(district)}</p>
  <div class="job-meta"><span><i class="fa-regular fa-calendar" aria-hidden="true"></i> ${esc(fechaSolicitud(p))}</span><span><strong>${money(p.pago)}</strong> · ${esc(p.modalidad_pago)}${p.precio_negociable?' · Negociable':''}</span></div>
  <button type="button" class="job-detail-btn" data-job-preview><i class="fa-regular fa-file-lines" aria-hidden="true"></i> Ver detalles <i class="fa-solid fa-arrow-right" aria-hidden="true"></i></button>
  <template class="job-preview-content"><p class="job-category">${esc(cat)} · ${esc(trade)}</p><h3 class="h4">${esc(p.titulo)}</h3><p class="job-location"><i class="fa-solid fa-location-dot" aria-hidden="true"></i> ${esc(district)}</p>
  <div class="job-detail-meta"><div><small>Fecha</small><strong>${esc(fechaSolicitud(p))}</strong></div><div><small>Presupuesto</small><strong>${money(p.pago)}</strong><span>${esc(p.modalidad_pago)}${p.precio_negociable?' · Negociable':''}</span></div><div><small>Estado</small><strong>${p.postulado?'Postulado':esc(etiquetaEstado(p.estado))}</strong></div></div>${distanciaTxt}<h4 class="h6 mt-3">Descripción de la solicitud</h4><p class="job-full-description">${esc(p.descripcion||'Sin descripción.')}</p>${photos?`<h4 class="h6">Imágenes de referencia</h4><div class="job-references">${photos}</div>`:''}</template>
  <div class="job-actions">${extra}</div></article>`;
}
async function search(applyFilters = false) {
  const generation = ++searchGeneration;

  const f = new FormData($("#filtros"));

  const district = f.get("distrito");
  const skill = f.get("oficio");
  const category = f.get("categoria");
  const relevant = relevantTradeIds(userSkills);
  $("#resultsCount").textContent="Buscando…";
  const since=applyFilters?String(f.get('desde_fecha')||''):'';
  const minPay=applyFilters?Number(f.get('pago_minimo')||0):0;
  const maxKm=applyFilters?Number(f.get('distancia_maxima')||0):0;

  $("#resultados").textContent = "Buscando…";

  let rows = [];

  if (mode === "trabajadores") {
    rows = await cachedRead(["workers", applyFilters ? district : "", applyFilters ? category : "", applyFilters ? skill : ""], 30000, async () => {
    let rows=await apiRequest('/api/explorar/trabajadores'+(applyFilters&&district?'?distrito='+encodeURIComponent(district):''));
    if(user)rows=rows.filter(p=>p.id!==user.id);
    if(applyFilters&&(category||skill))rows=rows.filter(p=>(p.perfil_oficios||[]).some(s=>matchTrade(s.oficio_id,category,skill)));
    return rows;
    });
    rows = ordenarPorDistancia(rows);

    if (generation !== searchGeneration) {
      return;
    }

    $("#resultados").innerHTML = rows.map(workerCard).join("");
    bindDirectButtons();
    bindWorkerProfiles($("#resultados"));
  }

  else {
    if (!userSkills.length) {
      $("#resultados").innerHTML = `
        <article>
          <h2>Completa tus oficios</h2>

          <p>
            Para mostrarte oportunidades necesitamos
            saber qué trabajos realizas.
          </p>

          <button
            class="primary"
            id="completarOficios"
          >
            Completar mi perfil
          </button>
        </article>
      `;

      $("#resultsCount").textContent="Completa tu perfil";
      $("#completarOficios").onclick = () => run(() => view("perfil"));

      return;
    }

    rows = await cachedRead(["jobs", today(), applyFilters ? district : "", applyFilters ? category : "", applyFilters ? skill : "", relevant, userSkills], 15000, async () => {
    let rows=[];
    for(let offset=0;offset<=100000;offset+=500){
      const batch=await apiRequest('/api/explorar/trabajos?offset='+offset+(applyFilters&&district?'&distrito='+encodeURIComponent(district):''));
      rows.push(...batch);if(batch.length<500)break;
    }
    if(applyFilters&&(category||skill))rows=rows.filter(p=>matchTrade(p.oficio_id,category,skill)||(category&&Number(tradeById(p.oficio_id)?.categoria_id)===Number(category)&&tradeById(p.oficio_id)?.es_general));
    return rows;
    });
    rows = ordenarSolicitudes(rows.filter(p=>!solicitudVencida(p)));
    if(since)rows=rows.filter(p=>p.fecha>=since);
    if(minPay)rows=rows.filter(p=>Number(p.pago)>=minPay);
    if(maxKm)rows=rows.filter(p=>{const km=distanciaAlDestino(p.distrito_id);return km!==null&&km<=maxKm;});

    if (generation !== searchGeneration) {
      return;
    }

    $("#resultados").innerHTML = rows
      .map((p) =>
        jobCard(
          p,
          p.cliente_id === user?.id
            ? "<p>Esta es tu publicación.</p>"
            : p.postulado ? `<button type="button" disabled class="application-sent">Propuesta enviada</button> <button type="button" data-view-application="${esc(p.id)}" data-contract-type="publicacion">Ver postulación</button>` : `
              <button
                data-apply="${p.id}"
                class="primary"
              >
                Enviar propuesta
              </button>
            `,
        ),
      )
      .join("");

    $("#resultados")
      .querySelectorAll("[data-apply]")
      .forEach((b) => {
        b.onclick = () =>
          run(async () => {
            requireUser();
            if(!profile?.ofrece_servicios){await view("perfil");throw new Error("Activa tu perfil de trabajador y guárdalo antes de postular.");}
            const selected=rows.find(p=>String(p.id)===b.dataset.apply);
            if(!selected||solicitudVencida(selected)){await search(true);throw new Error("La solicitud ya venció.");}

            openForm(
              "Enviar propuesta al cliente",

              `
                <label>
                  Presenta tu propuesta

                  <textarea
                    name="mensaje"
                    required
                    minlength="5"
                    maxlength="1000"
                  ></textarea>
                </label>
                <label>Precio que propones (S/)<input name="precio" type="number" step="0.01" min="0.01" required></label>
              `,

              async (f) => {
                if(solicitudVencida(selected))throw new Error("La solicitud ya venció.");
                await apiRequest(`/api/trabajador/propuestas/${encodeURIComponent(b.dataset.apply)}`,{
                  method:'POST',body:{mensaje:String(f.get('mensaje')).trim(),precio:Number(f.get('precio'))}
                });
                selected.postulado=true;
                markApplicationSent(b);
                invalidateReadCache();
                notice("Propuesta enviada. Puedes consultarla en Mi actividad.");
                try{await search(true);}catch(error){markApplicationSent(b);}
              },
            );
          }, b);
      });
  }

  if(mode==='trabajos' && user && appRole!=='ADMIN'){
    try {
      const opportunities=await cachedRead('helpers:open', 15000, () => apiRequest('/api/trabajador/ayudantes'));
      if(generation!==searchGeneration)return;
      const helpers=ordenarPorDistancia(opportunities.filter(a=>a.estado==='abierta' && !solicitudVencida(a) && a.trabajador_id!==user.id
        && (!since || a.fecha>=since) && (!minPay || Number(a.pago)>=minPay)
        && (a.postulado || relevant.includes(Number(a.oficio_id)))
        && (!applyFilters || matchTrade(a.oficio_id,category,skill) || (category&&Number(tradeById(a.oficio_id)?.categoria_id)===Number(category)&&tradeById(a.oficio_id)?.es_general))
        && (!district || !applyFilters || Number(a.distrito_id)===Number(district)))).filter(a=>{
          const km=distanciaAlDestino(a.distrito_id);return !maxKm||(km!==null&&km<=maxKm);
        });
      if(helpers.length){
        $('#resultados').insertAdjacentHTML('beforeend',helpers.map(p=>jobCard(p,
          `<span class="tag">Ayudante requerido · Por ${esc(p.solicitante)}</span>${p.postulado?`<button type="button" disabled class="application-sent">Propuesta enviada</button> <button type="button" data-view-application="${esc(p.id)}" data-contract-type="ayudante">Ver postulación</button>`:`<button class="primary" data-helper-apply="${esc(p.id)}">Ofrecerme como ayudante</button>`}`)).join(''));
        rows=ordenarSolicitudes(rows.concat(helpers));

        const container=$('#resultados');
        const cards=new Map([...container.querySelectorAll('[data-job-id]')].map(el=>[el.dataset.jobId,el]));
        rows.forEach(row=>{const card=cards.get(String(row.id));if(card)container.appendChild(card);});
        document.querySelectorAll('[data-helper-apply]').forEach(b=>b.onclick=()=>run(async()=>{
          requireUser();if(!profile?.ofrece_servicios){await view('perfil');throw new Error('Activa tu perfil de trabajador y guárdalo antes de postular.');}
          openForm('Propuesta para ser ayudante',
          '<label>Presenta tu apoyo<textarea name="mensaje" minlength="5" maxlength="1000" required placeholder="Indica tu experiencia y disponibilidad"></textarea></label>',async f=>{
            const selected=helpers.find(p=>String(p.id)===b.dataset.helperApply);
            if(!selected||solicitudVencida(selected))throw new Error("La solicitud ya venció.");
            await apiRequest(`/api/trabajador/ayudantes/${b.dataset.helperApply}/postulaciones`,{method:'POST',body:{mensaje:String(f.get('mensaje')).trim()}});
            selected.postulado=true;markApplicationSent(b);invalidateReadCache();notice('Propuesta enviada al trabajador.');
            try{await search(true);}catch(error){markApplicationSent(b);}
          });},b));
      }
    }catch(error){console.warn('No se pudieron cargar las búsquedas de ayudantes:',error);}
  }
  if(generation!==searchGeneration)return;
  $("#resultsCount").textContent=`${rows.length} resultado${rows.length===1?'':'s'}`;
  if (!rows.length) {
    $("#resultados").innerHTML = `
      <article>

        <h2>No hay resultados</h2>

        <p>
          No encontramos resultados con estos
          criterios.
        </p>

      </article>
    `;
  }
}

setInterval(()=>{
  if(activeView!=="explorar"||mode!=="trabajos")return;
  const container=$("#resultados");
  const expired=[...container.querySelectorAll("[data-job-deadline]")].filter(el=>Number(el.dataset.jobDeadline)<=Date.now());
  if(!expired.length)return;
  expired.forEach(el=>el.remove());
  const count=container.querySelectorAll("[data-job-id]").length;
  $("#resultsCount").textContent=`${count} resultado${count===1?'':'s'}`;
  if(!count)container.innerHTML='<article><h2>No hay solicitudes vigentes</h2><p>Busca nuevamente para encontrar nuevas oportunidades.</p></article>';
},15000);
let showArchivedJobs=false, archivedJobsOwner=null;
document.addEventListener('click',e=>{const b=e.target.closest('[data-view-application]');if(b)run(()=>focusContract(b.dataset.contractType||'publicacion',b.dataset.viewApplication),b);});
async function loadPanel() {
  requireUser();
  const helper=mode==='trabajos';
  $('#actividadPublicar').innerHTML=helper?'<i class="fa-solid fa-people-group"></i> Buscar ayudante':'<i class="fa-solid fa-circle-plus"></i> Nueva publicación';
  $('#seccionAyudantes').hidden=!helper;
  $('#tituloPublicaciones').hidden=helper;
  $('#misPublicaciones').hidden=helper;
  $('#archivoPublicaciones').hidden=helper;
  $('#tituloPostulaciones').hidden=!helper;
  $('#misPostulaciones').hidden=!helper;
  if(helper){
    const [helps,applications,helpApplications]=await Promise.all([
      apiRequest('/api/trabajador/ayudantes/mias'),
      apiRequest('/api/actividad/postulaciones'),
      apiRequest('/api/trabajador/ayudantes/postulaciones/mias')
    ]);
    const completed=applications.filter(a=>a.publicaciones?.estado==='finalizada'&&a.publicaciones?.trabajador_id===user.id).length;
    const scores=await apiRequest('/api/actividad/calificaciones');
    const average=scores.length?(scores.reduce((sum,x)=>sum+Number(x.puntuacion),0)/scores.length).toFixed(1):'Sin calificaciones';
    $('#resumenTrabajos').textContent=`${completed} trabajos finalizados · ★ ${average} · ${helps.length} búsquedas de ayudante · ${applications.length} propuestas enviadas`;
    $('#misAyudantes').innerHTML=helps.map(p=>jobCard(p,
      `<p class="tag">Ayudante requerido</p><button data-ayudante-detail="${esc(p.id)}">Ver postulantes</button>${p.estado==='abierta'?` <button data-ayudante-cancel="${esc(p.id)}">Cancelar búsqueda</button>`:''}`)).join('')||'<p>Todavía no buscas ayudantes. Usa el botón «Buscar ayudante».</p>';
    $('#misPostulaciones').innerHTML=(applications.map(a=>jobCard(a.publicaciones,
      `<p>${esc(a.mensaje)}</p>${a.precio_propuesto?`<p><strong>Tu propuesta: ${money(a.precio_propuesto)}</strong></p>`:''}<p>${a.publicaciones.trabajador_id===user.id?'Fuiste seleccionado':a.publicaciones.estado==='abierta'?'Pendiente de selección':'Proceso cerrado'}</p><button data-view-application="${esc(a.publicaciones.id)}" data-contract-type="publicacion">Ver postulación</button>`)).join('')+
      helpApplications.map(a=>jobCard(a,`<span class="tag">Ayudante requerido</span><p>${esc(a.mensaje)}</p><p>${a.ayudante_seleccionado===user.id?'¡Fuiste seleccionado!':a.estado==='abierta'?'Pendiente de selección':'Proceso cerrado'}</p><button data-view-application="${esc(a.ayudante_id)}" data-contract-type="ayudante">Ver postulación</button>`)).join(''))||'<p>Aún no enviaste propuestas a trabajos ni a ayudantes.</p>';
    document.querySelectorAll('[data-ayudante-detail]').forEach(b=>b.onclick=()=>run(async()=>{
      const proposals=await apiRequest(`/api/trabajador/ayudantes/${b.dataset.ayudanteDetail}/postulaciones`);
      openForm('Propuestas para tu ayudante',proposals.map(x=>`<article><strong>${esc(x.nombre)}</strong><p>${esc(x.mensaje)}</p><button type="button" data-contact-applicant="${esc(x.trabajador_id)}">Enviar mensaje privado</button> ${x.cc_rechazado_en?'<span class="tag">Rechazado</span>':`<button type="button" data-ayudante-select="${esc(x.id)}">Seleccionar</button> <button type="button" data-ayudante-reject="${esc(x.id)}">Rechazar</button>`}</article>`).join('')||'<p>Aún no recibiste propuestas.</p>',async()=>{});
      bindApplicantContact($('#accionCampos'));
      document.querySelectorAll('[data-ayudante-reject]').forEach(btn=>btn.onclick=()=>run(async()=>{
        if(!confirm('¿Rechazar esta propuesta?'))return;
        await apiRequest(`/api/contrataciones/ayudante/${b.dataset.ayudanteDetail}/postulantes/${btn.dataset.ayudanteReject}/rechazar`,{method:'PATCH',body:{}});
        $('#formDialog').close();notice('Propuesta rechazada.');await loadPanel();
      },btn));
      document.querySelectorAll('[data-ayudante-select]').forEach(btn=>btn.onclick=()=>run(async()=>{
        await apiRequest(`/api/trabajador/ayudantes/${b.dataset.ayudanteDetail}/seleccionar/${btn.dataset.ayudanteSelect}`,{method:'POST',body:{}});
        $('#formDialog').close();notice('Ayudante seleccionado.');await loadPanel();
      },btn));
    },b));
    document.querySelectorAll('[data-ayudante-cancel]').forEach(b=>b.onclick=()=>openForm('Cancelar búsqueda de ayudante',
      '<p>La publicación dejará de aceptar propuestas.</p>',async()=>{
        await apiRequest(`/api/trabajador/ayudantes/${b.dataset.ayudanteCancel}/estado`,{method:'PATCH',body:{estado:'cancelada'}});
        await loadPanel();notice('Búsqueda cancelada.');
      }));
  }else{
    const jobs=await apiRequest('/api/actividad/publicaciones');
    if(archivedJobsOwner!==user.id){archivedJobsOwner=user.id;showArchivedJobs=false;}
    const archived=jobs.filter(p=>p.cc_archivada_en).length;
    $('#resumenTrabajos').textContent=`${jobs.length-archived} solicitud(es) visibles · ${archived} archivada(s)`;
    $('#archivoPublicaciones').innerHTML=`<label class="check"><input type="checkbox" id="mostrarArchivoPublicaciones" ${showArchivedJobs?'checked':''}> Mostrar archivadas (${archived})</label>`;
    $('#mostrarArchivoPublicaciones').onchange=e=>{showArchivedJobs=e.target.checked;run(loadPanel);};
    $('#misPublicaciones').innerHTML=jobs.filter(p=>showArchivedJobs||!p.cc_archivada_en).map(p=>jobCard(p,`<button data-detail="${esc(p.id)}">Ver postulantes y gestionar</button>${p.estado!=='asignada'?` <button data-archive-job="${esc(p.id)}" data-restore="${Boolean(p.cc_archivada_en)}">${p.cc_archivada_en?'Restaurar':p.estado==='abierta'?'Cancelar y archivar':'Archivar'}</button>`:''}`)).join('')||'<p>No tienes publicaciones visibles.</p>';
    $('#misPublicaciones').querySelectorAll('[data-archive-job]').forEach(b=>b.onclick=()=>run(()=>archivePublication(b.dataset.archiveJob,b.dataset.restore!=='true'),b));
  }
  bindDetails($('#panel'));
  await loadContracts();
}
function bindApplicantContact(root){
  root.querySelectorAll('[data-contact-applicant]').forEach(b=>b.onclick=()=>run(async()=>{
    requireUser();
    const id=await checked(businessRpc('iniciar_conversacion_directa',{p_destinatario:b.dataset.contactApplicant}));
    if($('#formDialog').open)$('#formDialog').close();
    await refreshDirectInbox();
    await openConversation('direct:'+id);
  },b));
}
function bindDetails(root) {
  root
    .querySelectorAll("[data-detail]")
    .forEach(
      (b) => (b.onclick = () => run(() => loadDetail(b.dataset.detail), b)),
    );
  root.querySelectorAll("[data-chat]").forEach(
    (b) =>
      (b.onclick = () =>
        run(async () => {
          await openConversation(b.dataset.chat);
        }, b)),
  );
}
async function loadDetail(id) {
  requireUser();
  const {publicacion:p,postulaciones:apps,calificaciones:reviews}=await apiRequest(`/api/actividad/publicaciones/${encodeURIComponent(id)}`);
  let controls = "";
  if (p.estado === "abierta")
    controls = '<button id="editarTrabajo">Editar publicación</button> <button id="cancelarTrabajo">Cancelar y archivar</button>';
  if(p.estado==='cancelada')controls='<button id="cancelarTrabajo">Archivar publicación</button>';
  if (p.estado === "asignada")
    controls =
      (p.horario_acordado?'':'<button id="programarTrabajo">Definir horario</button> ')+'<button id="verProgresoTrabajo" class="primary">Gestionar progreso</button>';
  if (p.estado === "finalizada") controls='<button id="verProgresoTrabajo" class="primary">Ver progreso y calificación</button>';
  $("#detalleContenido").innerHTML =
    jobCard(p, controls) +
    (reviews.length
      ? `<p>Calificación registrada: ${"★".repeat(reviews[0].puntuacion)}${"☆".repeat(5-reviews[0].puntuacion)} · ${esc(reviews[0].comentario)}</p>`
      : "") +
    "<h2>Postulantes</h2>" +
    apps
      .map(
        (a) =>
          `<article><h2>${esc(a.perfiles.nombre)}</h2><p>${esc(a.mensaje)}</p>${a.precio_propuesto?`<p><strong>Precio propuesto: ${money(a.precio_propuesto)}</strong></p>`:''}${p.trabajador_id === a.trabajador_id ? '<span class="tag">Seleccionado</span>' : ""}<div class="tabs"><button data-worker-profile="${esc(a.trabajador_id)}"><i class="fa-solid fa-star" aria-hidden="true"></i> Perfil y reseñas</button>${(p.estado==='abierta'&&!a.cc_rechazado_en)||(p.estado==='asignada'&&p.trabajador_id===a.trabajador_id)||a.tiene_chat?`<button data-job-chat="${esc(a.id)}" data-existing="${Boolean(a.tiene_chat)}">Abrir chat del trabajo</button>`:''}${p.estado === "abierta" && !a.cc_rechazado_en ? `<button data-job-schedule="${esc(a.id)}" class="primary">Proponer fecha y horario</button> <button data-reject-applicant="${a.id}">Rechazar propuesta</button>` : a.cc_rechazado_en ? '<span class="tag">Rechazado</span>' : ""}</div></article>`,
      )
      .join("");
  if (!apps.length)
    $("#detalleContenido").insertAdjacentHTML(
      "beforeend",
      "<p>Aún no hay postulaciones.</p>",
    );
  bindDetails($("#detalleContenido"));
  bindWorkerProfiles($("#detalleContenido"));
  bindApplicantContact($("#detalleContenido"));
  $('#detalleContenido').querySelectorAll('[data-job-chat]').forEach(b=>b.onclick=()=>run(async()=>{if(b.dataset.existing!=='true')await apiRequest(`/api/contrataciones/postulaciones/${b.dataset.jobChat}/chat`,{method:'POST',body:{}});await refreshInbox();await openConversation(b.dataset.jobChat);},b));
  $('#detalleContenido').querySelectorAll('[data-job-schedule]').forEach(b=>b.onclick=()=>{const a=apps.find(a=>a.id===b.dataset.jobSchedule);proposeSchedule(`/api/contrataciones/postulaciones/${a.id}/horario`,p.titulo,p.fecha,()=>focusContract('publicacion',id),a.precio_propuesto??p.pago);});
  $('#detalleContenido').querySelectorAll('[data-reject-applicant]').forEach(b=>b.onclick=()=>openForm('Rechazar propuesta','<p>Esta persona no podrá ser seleccionada para esta publicación.</p>',async()=>{await apiRequest(`/api/contrataciones/publicacion/${id}/postulantes/${b.dataset.rejectApplicant}/rechazar`,{method:'PATCH',body:{}});await loadDetail(id);notice('Propuesta rechazada.');}));
  const state = (button, status, title) => {
    if ($(button))
      $(button).onclick = () =>
        openForm(
          title,
          "<p>Confirma que deseas realizar este cambio.</p>",
          async () => {
            await checked(
              businessRpc("cambiar_estado", { p_publicacion: id, p_estado: status }),
            );
            await loadDetail(id);
            notice("Estado actualizado.");
          },
        );
  };
  if($('#editarTrabajo'))$('#editarTrabajo').onclick=()=>openForm('Editar publicación abierta',
    `<label>Título<input name="titulo" required minlength="5" maxlength="120" value="${esc(p.titulo)}"></label>
    <label>Descripción<textarea name="descripcion" required minlength="20" maxlength="4000">${esc(p.descripcion)}</textarea></label>
    <label>Categoría general<select name="categoria" required></select></label><label>Especialidad (opcional)<select name="oficio_id" required data-selected-trade="${Number(p.oficio_id)}"></select></label>
    <label>Distrito<select name="distrito_id" required>${catalogs.distritos.map(d=>`<option value="${d.id}" ${d.id===p.distrito_id?'selected':''}>${esc(d.nombre)}</option>`).join('')}</select></label>
    <label>Fecha<input name="fecha" type="date" value="${esc(p.fecha)}" min="${today()}" required></label>
    <label>Hora requerida (opcional)<input name="hora_requerida" type="time" value="${esc(String(p.hora_requerida||'').slice(0,5))}"></label>
    <label>Pago (S/)<input name="pago" type="number" min="0.01" step="0.01" value="${Number(p.pago)}" required></label>
    <label>Modalidad<select name="modalidad_pago">${['Por trabajo','Por día','Por hora'].map(m=>`<option ${m===p.modalidad_pago?'selected':''}>${m}</option>`).join('')}</select></label>
    <label class="check"><input name="precio_negociable" type="checkbox" ${p.precio_negociable?'checked':''}> Precio negociable</label>`,async f=>{
    await apiRequest(`/api/cliente/publicaciones/${id}`,{method:'PUT',permit:permitHeader('editar'),body:{
      titulo:String(f.get('titulo')).trim(),descripcion:String(f.get('descripcion')).trim(),oficio_id:Number(f.get('oficio_id')),
      distrito_id:Number(f.get('distrito_id')),fecha:f.get('fecha'),hora_requerida:f.get('hora_requerida')||null,pago:Number(f.get('pago')),
      modalidad_pago:f.get('modalidad_pago'),precio_negociable:f.has('precio_negociable'),imagen_paths:[]
    }});
    clearPermit('editar');notice('Publicación actualizada.');await loadDetail(id);
  });
  if ($('#programarTrabajo')) $('#programarTrabajo').onclick=()=>openForm('Programar horario',
    '<label>Desde<input type="time" name="inicio" required></label><label>Hasta<input type="time" name="fin" required></label><p class="muted">Se usará la fecha de la publicación. Debes dejar al menos 15 minutos entre compromisos de ambas partes.</p>',
    async f=>{await checked(businessRpc('programar_publicacion',{p_publicacion:id,p_inicio:f.get('inicio'),p_fin:f.get('fin')}));notice('Horario guardado.');await loadDetail(id);});
  if($("#cancelarTrabajo"))$("#cancelarTrabajo").onclick=()=>run(()=>archivePublication(id,true),$("#cancelarTrabajo"));
  if($('#verProgresoTrabajo'))$('#verProgresoTrabajo').onclick=()=>run(async()=>{await focusContract('publicacion',id);},$('#verProgresoTrabajo'));
  detailRouteId=id;
  await view("detalle");
}

let agendaOffset = 0;
let agendaDiaElegido = null;
let agendaReservas = [];
let agendaExternos = [];
function fechaLocal(d) { return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,"0")}-${String(d.getDate()).padStart(2,"0")}`; }
function semanaBase(offset=0) {
  const d = new Date(); d.setHours(12,0,0,0); d.setDate(d.getDate()-((d.getDay()+6)%7)+offset*7); return d;
}
function sumarDias(fecha, dias) {const d=new Date(fecha.getTime());d.setDate(d.getDate()+dias);return d;}
async function loadAgenda() {
  const panel=document.querySelector('#agendaDias'); if(!panel||!user||!db)return;
  const lunes=semanaBase(agendaOffset), domingo=sumarDias(lunes,6);
  const inicio=fechaLocal(lunes), fin=fechaLocal(domingo);
  if(!agendaDiaElegido||agendaDiaElegido<inicio||agendaDiaElegido>fin) agendaDiaElegido=fechaLocal(agendaOffset===0?new Date():lunes);
  const titulo=document.querySelector('#tituloSemana');
  titulo.textContent=`${lunes.toLocaleDateString('es-PE',{day:'numeric',month:'short'})} – ${domingo.toLocaleDateString('es-PE',{day:'numeric',month:'short',year:'numeric'})}`;
  const salida=document.querySelector('#agendaTrabajos');
  const resultado=await apiRequest(`/api/agenda?desde=${inicio}&hasta=${fin}`);
  agendaReservas=(resultado.reservas||[]).filter(r=>r.estado!=='cancelada');
  agendaExternos=(resultado.externos||[]).filter(e=>e.estado!=='cancelado');
  panel.replaceChildren();
  for(let i=0;i<7;i++){
    const fecha=sumarDias(lunes,i), key=fechaLocal(fecha), n=agendaReservas.filter(r=>r.fecha===key).length+agendaExternos.filter(r=>r.fecha===key&&r.estado!=='cancelado').length;
    const boton=document.createElement('button');boton.type='button';boton.className='agenda-dia'+(agendaDiaElegido===key?' active':'');boton.setAttribute('aria-pressed',String(agendaDiaElegido===key));
    const nombre=document.createElement('small');nombre.textContent=fecha.toLocaleDateString('es-PE',{weekday:'short'});
    const numero=document.createElement('strong');numero.textContent=String(fecha.getDate());
    const marcador=document.createElement('span');marcador.className='punto';marcador.textContent=n?`${n} trabajo${n===1?'':'s'}`:'Libre';
    boton.append(nombre,numero,marcador);boton.onclick=()=>{agendaDiaElegido=key;renderAgenda();};panel.append(boton);
  }
  renderAgenda();
}
function renderAgenda(){
 const fecha=agendaDiaElegido, titulo=document.querySelector('#agendaDiaTitulo'), panel=document.querySelector('#agendaTrabajos');if(!panel)return;
 titulo.textContent=new Date(fecha+'T12:00:00').toLocaleDateString('es-PE',{weekday:'long',day:'numeric',month:'long'});
 document.querySelectorAll('.agenda-dia').forEach((b,i)=>{const k=fechaLocal(sumarDias(semanaBase(agendaOffset),i));b.classList.toggle('active',k===fecha);b.setAttribute('aria-pressed',String(k===fecha));});
 panel.replaceChildren();const registros=agendaReservas.filter(r=>r.fecha===fecha);
 const externos=agendaExternos.filter(r=>r.fecha===fecha);
 if(!registros.length&&!externos.length){const p=document.createElement('p');p.className='muted';p.textContent='Sin reservas para este día.';panel.append(p);return;}
 for(const r of registros){
   const box=document.createElement('article');box.className='agenda-tarjeta';
   const h=document.createElement('h4');h.textContent=r.titulo;
   const horario=document.createElement('p');horario.textContent=`${r.hora_inicio.slice(0,5)} – ${r.hora_fin.slice(0,5)} · ${r.trabajador_id===user.id?'Como trabajador':'Como cliente'}`;
   const estado=document.createElement('span');estado.className='agenda-estado';estado.textContent=r.estado==='pendiente'?'Pendiente de aprobación':r.estado==='confirmada'?'✓ Confirmada':r.estado==='finalizada'?'Finalizada':'Cancelada';
   const acciones=document.createElement('div');acciones.className='tabs';
   const boton=(texto,fn)=>{const b=document.createElement('button');b.type='button';b.textContent=texto;b.onclick=()=>run(fn,b);acciones.append(b);};
   if(r.estado==='pendiente'&&r.trabajador_id===user.id) {boton('Aceptar',async()=>{await answerReservation(r.id,true);});boton('Rechazar',async()=>{await answerReservation(r.id,false);});}
   if((r.estado==='pendiente'&&r.cliente_id===user.id)||(r.estado==='confirmada'&&(!r.publicacion_id||r.puede_cancelar_publicacion)))boton('Cancelar reserva',async()=>{
     if(!confirm(r.estado==='confirmada'&&r.publicacion_id?'¿Cancelar esta contratación y liberar el horario de ambas agendas?':'¿Cancelar esta reserva?'))return;
     if(r.estado==='pendiente'&&r.cliente_id===user.id)await apiRequest(`/api/contrataciones/reservas/${r.id}/cancelar`,{method:'PATCH',body:{}});
     else if(r.publicacion_id)await apiRequest(`/api/contrataciones/reservas/${r.id}/cancelar-confirmada`,{method:'PATCH',body:{}});
     else await checked(businessRpc('cancelar_reserva_agenda',{p_reserva:r.id}));
     await loadAgenda();
     if(r.estado==='confirmada'&&r.publicacion_id){await loadPanel();await refreshNotifications();notice('Reserva cancelada.');}
     else await loadContracts();
   });
   box.append(h,horario,estado,acciones);panel.append(box);
 }
 for(const e of externos){
   const box=document.createElement('article');box.className='agenda-tarjeta agenda-externa';
   const encabezado=document.createElement('div');encabezado.className='agenda-etiqueta';encabezado.textContent='Trabajo externo · Privado';
   const h=document.createElement('h4');h.textContent=e.titulo;
   const horario=document.createElement('p');horario.textContent=`${e.hora_inicio.slice(0,5)} – ${e.hora_fin.slice(0,5)} · ${e.estado==='programado'?'Programado':e.estado==='finalizado'?'Finalizado':'Cancelado'}`;
   const ubicacion=document.createElement('p');ubicacion.textContent=e.lugar?`Lugar: ${e.lugar}`:'Lugar no especificado';
   const cliente=document.createElement('p');cliente.textContent=e.cliente?`Contacto: ${e.cliente}`:'Sin contacto registrado';
   const detalle=document.createElement('p');detalle.textContent=e.detalles?`Detalles: ${e.detalles}`:'Sin notas';
   const acciones=document.createElement('div');acciones.className='tabs';
   const boton=(titulo,fn)=>{const b=document.createElement('button');b.type='button';b.textContent=titulo;b.onclick=()=>run(fn,b);acciones.append(b);};
   if(e.estado==='programado'){
     boton('Editar',()=>abrirTrabajoExterno(e));
     boton('Marcar finalizado',async()=>{await apiRequest(`/api/agenda/externos/${e.id}/estado`,{method:'PATCH',body:{estado:'finalizado'}});await loadAgenda();notice('Trabajo externo finalizado.');});
     boton('Cancelar',async()=>{if(!confirm('¿Cancelar este trabajo externo?'))return;await apiRequest(`/api/agenda/externos/${e.id}/estado`,{method:'PATCH',body:{estado:'cancelado'}});await loadAgenda();});
   }
   if(e.estado==='cancelado')boton('Eliminar',async()=>{if(!confirm('¿Eliminar este registro de tu agenda?'))return;await apiRequest(`/api/agenda/externos/${e.id}`,{method:'DELETE'});await loadAgenda();});
   box.append(encabezado,h,horario,ubicacion,cliente,detalle,acciones);panel.append(box);
 }
}
function abrirTrabajoExterno(externo=null){
 if(!user){notice('Inicia sesión para administrar tu agenda.');return;}
 const fecha=externo?.fecha||agendaDiaElegido||fechaLocal(new Date());
 const campos=`<label>Trabajo o compromiso<input name="titulo" maxlength="120" required placeholder="Ej. Instalación de tomacorrientes"></label>
 <label>Fecha<input type="date" name="fecha" required></label>
 <div class="agenda-form-horas"><label>Hora de inicio<input type="time" name="inicio" required></label><label>Hora de fin<input type="time" name="fin" required></label></div>
 <label>Lugar<input name="lugar" maxlength="250" placeholder="Dirección o distrito"></label>
 <label>Cliente o contacto (opcional)<input name="cliente" maxlength="120" placeholder="Nombre o referencia"></label>
 <label>Detalles (privados)<textarea name="detalles" maxlength="1500" rows="3" placeholder="Materiales, indicaciones, observaciones..."></textarea></label>
 <p class="muted">Este compromiso solo aparece en tu agenda. Bloquea su horario y exige 15 minutos de separación con otros compromisos. No cuenta como trabajo verificado en ChambaCerca.</p>`;
 openForm(externo?'Editar trabajo externo':'Agregar trabajo externo',campos,async form=>{
   const datos={titulo:String(form.get('titulo')||'').trim(),fecha:String(form.get('fecha')||''),hora_inicio:String(form.get('inicio')||''),hora_fin:String(form.get('fin')||''),lugar:String(form.get('lugar')||'').trim(),cliente:String(form.get('cliente')||'').trim(),detalles:String(form.get('detalles')||'').trim()};
   if(!datos.titulo||!datos.fecha||!datos.hora_inicio||!datos.hora_fin||datos.hora_fin<=datos.hora_inicio)throw new Error('Revisa el título, la fecha y el horario. La hora final debe ser posterior a la inicial.');
   await apiRequest(externo?`/api/agenda/externos/${externo.id}`:'/api/agenda/externos',{method:externo?'PUT':'POST',body:datos});
   const destino=new Date(datos.fecha+'T12:00:00');const base=semanaBase(0);
   agendaOffset=Math.round((semanaBasePara(destino)-base)/604800000);
   agendaDiaElegido=datos.fecha;
   await loadAgenda();notice(externo?'Trabajo externo actualizado.':'Trabajo externo agregado a tu agenda.');
 });
 const form=document.querySelector('#accionForm');
 if(form){const valores={titulo:externo?.titulo||'',fecha,inicio:externo?.hora_inicio?.slice(0,5)||'09:00',fin:externo?.hora_fin?.slice(0,5)||'10:00',lugar:externo?.lugar||'',cliente:externo?.cliente||'',detalles:externo?.detalles||''};for(const [name,value] of Object.entries(valores)){const input=form.elements.namedItem(name);if(input)input.value=value;}}
}
function semanaBasePara(fecha){const d=new Date(fecha.getTime());d.setHours(12,0,0,0);d.setDate(d.getDate()-((d.getDay()+6)%7));return d.getTime();}
const botonExterno=document.querySelector('#agregarTrabajoExterno');if(botonExterno)botonExterno.onclick=()=>abrirTrabajoExterno();
document.querySelector('#semanaAnterior').onclick=()=>{agendaOffset--;run(loadAgenda);};
document.querySelector('#semanaSiguiente').onclick=()=>{agendaOffset++;run(loadAgenda);};
document.querySelector('#semanaActual').onclick=()=>{agendaOffset=0;agendaDiaElegido=null;run(loadAgenda);};

"use strict";
function reputationLevel(done,reviews,avg,rate){
 if(done>=30&&reviews>=15&&avg>=4.5&&rate>=90)return 'Destacado';
 if(done>=15&&reviews>=8&&avg>=4.2&&rate>=85)return 'Profesional';
 if(done>=5&&reviews>=3&&avg>=4&&rate>=80)return 'Experimentado';
 return 'Principiante';
}
function reputationCard(r){
 return `<article class="cc-reputation"><span class="cc-level"><i class="fa-solid fa-medal" aria-hidden="true"></i> ${esc(r.nivel)}</span><h3>Reputación del trabajador</h3><div class="cc-rep-stats"><div><strong>${Number(r.completados)}</strong><small>Finalizados</small></div><div><strong>${Number(r.total_resenas)?Number(r.promedio).toFixed(1)+' / 5':'—'}</strong><small>Calificación</small></div><div><strong>${r.cumplimiento==null?'—':Number(r.cumplimiento)+'%'}</strong><small>Cumplimiento</small></div></div><p class="muted">${Number(r.total_resenas)} reseñas de contrataciones finalizadas. El nivel considera volumen, valoración y cumplimiento.</p><details><summary>Ver criterios de los niveles</summary><p>Experimentado: 5 trabajos, 3 reseñas, 4/5 y 80% de cumplimiento. Profesional: 15, 8, 4.2/5 y 85%. Destacado: 30, 15, 4.5/5 y 90%.</p></details></article>`;
}
function reviewPhotos(ids){
 return '<div class="cc-review-photos">'+String(ids||'').split(',').filter(id=>/^[0-9a-f-]{36}$/i.test(id)).map(id=>{const url=window.CHAMBACERCA_CONFIG.apiBaseUrl.replace(/\/$/,'')+'/api/resenas/foto/'+id;return `<a href="${esc(url)}" target="_blank" rel="noopener noreferrer"><img loading="lazy" src="${esc(url)}" alt="Evidencia fotográfica del trabajo"></a>`;}).join('')+'</div>';
}
function contractProgress(c){
 const stages=['negociacion','contratado','en_curso','finalizado'], labels=['En negociación','Contratado','En curso','Finalizado'];
 if(c.progreso==='rechazado')return '<p class="cc-rejected">Rechazado / cancelado</p>';
 const idx=Math.max(0,stages.indexOf(c.progreso));
 return `<div class="cc-progress" aria-label="${labels[idx]}">${labels.map((label,i)=>`<div class="${i<=idx?'reached':''}" ${i===idx?'aria-current="step"':''}><span>${i<=idx?'<i class="fa-solid fa-check"></i>':i+1}</span><small>${label}</small></div>`).join('')}</div>`;
}
function reviewContract(c,button){
 const photos=c.es_cliente?'<label>Fotos del trabajo (opcionales, máximo 5)<input type="file" name="fotos" accept="image/jpeg,image/png" multiple></label><p class="muted">JPG o PNG, hasta 2 MB por foto y 5 MB en total. Se mostrarán en el perfil público del trabajador. Evita rostros, documentos, domicilios u otros datos personales.</p><label class="check"><input type="checkbox" name="autorizaFotos" value="true"> Autorizo la publicación de las fotos y tengo permiso de las personas afectadas.</label>':'';
 openForm(c.es_cliente?'Calificar trabajo':'Calificar al contratante','<label>Puntuación<select name="puntuacion" required><option value="5">5 · Excelente</option><option value="4">4 · Bueno</option><option value="3">3 · Regular</option><option value="2">2 · Malo</option><option value="1">1 · Muy malo</option></select></label><label>Comentario<textarea name="comentario" required minlength="5" maxlength="1000"></textarea></label>'+photos,async f=>{
  const files=f.getAll('fotos').filter(x=>x instanceof File&&x.size>0);if(files.length>5||files.some(x=>x.size>2097152)||files.reduce((n,x)=>n+x.size,0)>5242880)throw new Error('Hasta cinco fotografías, 2 MB por foto y 5 MB en total.');if(files.length&&!f.has('autorizaFotos'))throw new Error('Autoriza la publicación de las fotos para continuar.');
  f.delete('fotos');files.forEach(x=>f.append('fotos',x));await apiRequest(`/api/contrataciones/${c.tipo}/${c.id}/resena`,{method:'POST',body:f});notice('Calificación registrada.');await loadContracts();
 });
}
let contractFilter='activas', contractArchive=false, contractRows=[], contractFocus=null, contractOwner=null;
const contractStages={activas:'Activas',todas:'Todas',negociacion:'En negociación',contratado:'Contratado',en_curso:'En curso',finalizado:'Finalizado',rechazado:'Rechazado / cancelado'};
function contractKey(c){return c.tipo+':'+c.id;}
function filteredContracts(rows,filter,archived){return rows.filter(c=>(archived||!c.archivada)&&(filter==='todas'||(filter==='activas'?['negociacion','contratado','en_curso'].includes(c.progreso):c.progreso===filter)));}
async function focusContract(tipo,id){
 requireUser();contractFocus={tipo,id};contractFilter='todas';contractArchive=false;await view('panel');
 const c=contractRows.find(c=>contractKey(c)===tipo+':'+id||c.horario?.id===id);
 if(c){contractFocus={tipo:c.tipo,id:c.id};if(c.archivada)contractArchive=true;renderContracts();const el=document.getElementById('contract-'+c.tipo+'-'+c.id);el?.scrollIntoView({block:'center',behavior:'smooth'});el?.focus({preventScroll:true});}
 else {$('#contratosPanel')?.scrollIntoView({block:'start'});notice('No se encontró esa contratación en el historial disponible.');}
}
async function focusAgenda(date){
 const dest=new Date(date+'T12:00:00');if(Number.isNaN(dest.getTime()))throw new Error('Fecha inválida');
 agendaOffset=Math.round((semanaBasePara(dest)-semanaBase(0).getTime())/604800000);agendaDiaElegido=date;await view('panel');$('.agenda-semanal')?.scrollIntoView({block:'start',behavior:'smooth'});
}
async function answerReservation(id,accept){
 if(!confirm(accept?'¿Confirmar el horario y aceptar este trabajo?':'¿Rechazar esta propuesta de horario?'))return;
 await apiRequest(`/api/contrataciones/reservas/${id}/respuesta`,{method:'PATCH',body:{aceptar:accept}});notice(accept?'Horario confirmado.':'Propuesta rechazada.');
 await Promise.all([loadAgenda(),refreshNotifications()]);
 if(activeView==='panel')await loadPanel();else await loadContracts();
}
function proposeSchedule(path,title,date,after,price=null){
 openForm('Proponer fecha y horario',`${title?`<p><strong>${esc(title)}</strong></p>`:'<label>Servicio<input name="titulo" required minlength="5" maxlength="120"></label>'}${price!=null?`<p>Precio de la propuesta: <strong>${money(price)}</strong></p>`:''}<label>Fecha<input type="date" name="fecha" required min="${today()}" value="${esc(date&&date>=today()?date:today())}"></label><div class="agenda-form-horas"><label>Desde<input type="time" name="inicio" required></label><label>Hasta<input type="time" name="fin" required></label></div><p class="muted">El trabajo queda en negociación hasta que el trabajador acepte. Se comprueban ambas agendas y los 15 minutos de separación.</p>`,async f=>{
  const data={fecha:f.get('fecha'),inicio:f.get('inicio'),fin:f.get('fin'),titulo:f.get('titulo')||null};
  if(data.fin<=data.inicio)throw new Error('La hora final debe ser posterior a la inicial.');
  await apiRequest(path,{method:'POST',body:data});notice('Horario enviado. El trabajador podrá aceptarlo desde su seguimiento.');if(after)await after();
 });
}
async function archivePublication(id,archivar=true){
 if(!confirm(archivar?'¿Quitar esta publicación de tu actividad? Si está abierta se cancelará. Se conservarán los registros y mensajes.':'¿Volver a mostrar esta publicación en tu actividad? No se reabrirá automáticamente.'))return;
 await apiRequest(`/api/contrataciones/publicacion/${id}/archivo`,{method:'PATCH',body:{archivar}});notice(archivar?'Publicación archivada.':'Publicación visible nuevamente.');await view('panel');
}
function renderContracts(){
 const root=$('#listaContratos');if(!root)return;
 const rows=filteredContracts(contractRows,contractFilter,contractArchive);
 const filters=$('#filtrosContratos');if(filters){filters.innerHTML=`<label>Estado<select id="estadoContratos">${Object.entries(contractStages).map(([key,label])=>`<option value="${key}" ${key===contractFilter?'selected':''}>${label} (${filteredContracts(contractRows,key,contractArchive).length})</option>`).join('')}</select></label><label class="check"><input type="checkbox" id="mostrarArchivoContratos" ${contractArchive?'checked':''}> Mostrar publicaciones archivadas</label>`;$('#estadoContratos').onchange=e=>{contractFilter=e.target.value;contractFocus=null;renderContracts();};$('#mostrarArchivoContratos').onchange=e=>{contractArchive=e.target.checked;renderContracts();};}
 root.innerHTML=rows.map((c,i)=>{
  const h=c.horario, waiting=h?.estado==='pendiente'&&c.progreso==='negociacion', canAnswer=h?.estado==='pendiente'&&h.trabajador_id===user.id&&c.progreso!=='rechazado';
  const direct=h?.conversacion_id;
  return `<article tabindex="-1" id="contract-${esc(c.tipo)}-${esc(c.id)}" class="cc-contract${contractFocus?.id===c.id&&contractFocus.tipo===c.tipo?' cc-focused':''}"><div class="cc-contract-heading"><strong>${esc(c.titulo)}</strong><span class="tag">${c.es_cliente?'Contratante':'Trabajador'}</span></div><p class="muted">${esc(h?.fecha||c.fecha)} · ${esc(({publicacion:'Trabajo publicado',ayudante:'Ayudante',reserva:'Reserva privada'})[c.tipo])}${c.archivada?' · Archivado':''}</p>${contractProgress(c)}${h?`<p class="cc-schedule"><strong>${esc(h.fecha)} · ${esc(h.inicio)} – ${esc(h.fin)}</strong><br>${esc(waiting?'Horario pendiente de aceptación':etiquetaEstado(h.estado))}${h.contacto?` · ${esc(h.contacto)}`:''}</p>`:c.progreso==='negociacion'?'<p class="muted">Aún no hay un horario propuesto.</p>':''}<div class="cc-contract-actions">
  ${canAnswer?`<button class="primary" data-res-answer="true" data-row="${i}">Aceptar horario</button><button data-res-answer="false" data-row="${i}">Rechazar horario</button>`:''}
  ${h?.estado==='pendiente'&&h.cliente_id===user.id?`<button data-withdraw="${i}">Retirar horario</button>`:''}
  ${h?`<button data-contract-calendar="${i}">Ver disponibilidad</button>`:''}
  ${direct||c.chat_id?`<button data-contract-chat="${i}">Abrir chat</button>`:''}
  ${c.es_cliente&&c.tipo==='publicacion'?`<button data-contract-detail="${i}">Ver postulantes</button>`:''}
  ${c.es_cliente&&c.progreso==='contratado'?`<button class="primary" data-contract-action="iniciar" data-contract-index="${i}">Iniciar trabajo</button>`:c.es_cliente&&c.progreso==='en_curso'?`<button class="primary" data-contract-action="finalizar" data-contract-index="${i}">Finalizar trabajo</button>`:''}${c.puede_calificar?`<button class="primary" data-contract-review="${i}">${c.es_cliente?'Calificar trabajo':'Calificar contratante'}</button>`:c.progreso==='finalizado'&&c.trabajador_id?'<span class="tag">Calificación registrada</span>':''}
  ${c.es_cliente&&c.tipo==='publicacion'&&['negociacion','finalizado','rechazado'].includes(c.progreso)?`<button data-contract-archive="${i}">${c.archivada?'Restaurar visibilidad':'Archivar'}</button>`:''}</div></article>`;
 }).join('')||'<p class="muted">No tienes contrataciones con este filtro.</p>';
 root.querySelectorAll('[data-res-answer]').forEach(b=>b.onclick=()=>run(()=>answerReservation(rows[Number(b.dataset.row)].horario.id,b.dataset.resAnswer==='true'),b));
 root.querySelectorAll('[data-withdraw]').forEach(b=>b.onclick=()=>run(async()=>{if(!confirm('¿Retirar el horario propuesto?'))return;await apiRequest(`/api/contrataciones/reservas/${rows[Number(b.dataset.withdraw)].horario.id}/cancelar`,{method:'PATCH',body:{}});await loadContracts();await loadAgenda();},b));
 root.querySelectorAll('[data-contract-calendar]').forEach(b=>b.onclick=()=>run(()=>focusAgenda(rows[Number(b.dataset.contractCalendar)].horario.fecha),b));
 root.querySelectorAll('[data-contract-chat]').forEach(b=>b.onclick=()=>run(async()=>{const c=rows[Number(b.dataset.contractChat)];await refreshInbox();await openConversation(c.horario?.conversacion_id?'direct:'+c.horario.conversacion_id:c.chat_id);},b));
 root.querySelectorAll('[data-contract-detail]').forEach(b=>b.onclick=()=>run(()=>loadDetail(rows[Number(b.dataset.contractDetail)].id),b));
 root.querySelectorAll('[data-contract-archive]').forEach(b=>b.onclick=()=>run(()=>{const c=rows[Number(b.dataset.contractArchive)];return archivePublication(c.id,!c.archivada);},b));
 root.querySelectorAll('[data-contract-action]').forEach(b=>b.onclick=()=>{const c=rows[Number(b.dataset.contractIndex)],action=b.dataset.contractAction;openForm(action==='iniciar'?'Iniciar trabajo':'Finalizar trabajo',action==='iniciar'?'<p>Confirma que el servicio ha comenzado.</p>':'<p>Confirma que el servicio terminó. Se habilitarán las calificaciones para ambas partes.</p>',async()=>{await apiRequest(`/api/contrataciones/${c.tipo}/${c.id}/progreso`,{method:'PATCH',body:{accion:action}});notice('Progreso actualizado.');contractFilter='todas';await loadPanel();await loadAgenda();});});
 root.querySelectorAll('[data-contract-review]').forEach(b=>b.onclick=()=>reviewContract(rows[Number(b.dataset.contractReview)],b));
}
async function loadContracts(){
 const root=$('#listaContratos'),rep=$('#miReputacion');if(!root||!user)return;
 const uid=user.id;if(contractOwner!==uid){contractOwner=uid;contractRows=[];if(!contractFocus){contractFilter='activas';contractArchive=false;}}
 const [rows,r]=await Promise.all([apiRequest('/api/contrataciones'),apiRequest('/api/contrataciones/reputacion')]);if(user?.id!==uid)return;
 contractRows=rows;
 rep.innerHTML=reputationCard(r)+`<details><summary>Calificaciones que recibiste como contratante (${r.cliente.length})</summary>${r.cliente.map(x=>`<article><strong>${Number(x.puntuacion)} / 5</strong><p>${esc(x.comentario)}</p></article>`).join('')||'<p>Sin calificaciones recibidas.</p>'}</details>`;
 renderContracts();
}

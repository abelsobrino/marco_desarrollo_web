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
async function loadContracts(){
 const root=$('#listaContratos'),rep=$('#miReputacion');if(!root||!user)return;
 const uid=user.id;
 const [rows,r]=await Promise.all([apiRequest('/api/contrataciones'),apiRequest('/api/contrataciones/reputacion')]);if(user?.id!==uid)return;
 rep.innerHTML=reputationCard(r)+`<details><summary>Calificaciones que recibiste como contratante (${r.cliente.length})</summary>${r.cliente.map(x=>`<article><strong>${Number(x.puntuacion)} / 5</strong><p>${esc(x.comentario)}</p></article>`).join('')||'<p>Sin calificaciones recibidas.</p>'}</details>`;
 root.innerHTML=rows.map((c,i)=>`<article class="cc-contract"><div class="cc-contract-heading"><strong>${esc(c.titulo)}</strong><span class="tag">${c.es_cliente?'Contratante':'Trabajador'}</span></div><p class="muted">${esc(c.fecha)} · ${esc(({publicacion:'Trabajo publicado',ayudante:'Ayudante',reserva:'Reserva privada'})[c.tipo])}</p>${contractProgress(c)}<div class="cc-contract-actions">${c.es_cliente&&c.progreso==='contratado'?`<button class="primary" data-contract-action="iniciar" data-contract-index="${i}">Iniciar trabajo</button>`:c.es_cliente&&c.progreso==='en_curso'?`<button class="primary" data-contract-action="finalizar" data-contract-index="${i}">Finalizar trabajo</button>`:''}${c.puede_calificar?`<button class="primary" data-contract-review="${i}">${c.es_cliente?'Calificar trabajo':'Calificar contratante'}</button>`:c.progreso==='finalizado'&&c.trabajador_id?'<span class="tag">Calificación registrada</span>':''}</div></article>`).join('')||'<p class="muted">Todavía no tienes contrataciones.</p>';
 root.querySelectorAll('[data-contract-action]').forEach(b=>b.onclick=()=>{const c=rows[Number(b.dataset.contractIndex)],action=b.dataset.contractAction;openForm(action==='iniciar'?'Iniciar trabajo':'Finalizar trabajo',action==='iniciar'?'<p>Confirma que el servicio ha comenzado.</p>':'<p>Confirma que el servicio terminó. Se habilitarán las calificaciones para ambas partes.</p>',async()=>{await apiRequest(`/api/contrataciones/${c.tipo}/${c.id}/progreso`,{method:'PATCH',body:{accion:action}});notice('Progreso actualizado.');await loadPanel();await loadAgenda();});});
 root.querySelectorAll('[data-contract-review]').forEach(b=>b.onclick=()=>reviewContract(rows[Number(b.dataset.contractReview)],b));
}

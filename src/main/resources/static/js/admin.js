"use strict";
let adminTemplates = [];
let adminUsers = [];
const adminGet = path => apiRequest("/api/admin" + path);
const adminSend = (path,method,body) => apiRequest("/api/admin"+path,{method,body});
function adminBadge(text,off=false){return `<span class="admin-tag ${off?'off':''}">${esc(text)}</span>`;}
function adminItem(title, subtitle, actions="", tag=""){
 return `<div class="admin-item"><div><h3>${esc(title)} ${tag}</h3><p>${subtitle}</p></div><div class="admin-actions">${actions}</div></div>`;
}
async function loadAdmin(){
 if(appRole !== "ADMIN")throw new Error("Solo el administrador puede consultar este panel.");
 const [stats,users,trades,requests,templates] = await Promise.all([
  adminGet('/resumen'),adminGet('/usuarios'),adminGet('/oficios'),adminGet('/solicitudes'),adminGet('/plantillas')
 ]);
 adminTemplates=templates;adminUsers=users;
 const labels={usuarios:'Usuarios totales',activos:'Cuentas activas',trabajadores:'Inicio: trabajar',clientes:'Inicio: contratar',oficios:'Oficios activos',solicitudes:'Solicitudes',contrataciones:'Contrataciones',ayudantes:'Ayudantes publicados'};
 $('#adminEstadisticas').innerHTML=Object.entries(labels).map(([k,label])=>`<article class="admin-stat"><span>${esc(label)}</span><strong>${Number(stats[k]||0).toLocaleString('es-PE')}</strong></article>`).join('');
 renderAdminUsers();renderAdminTrades(trades);renderAdminRequests(requests);renderAdminTemplates();
}
function renderAdminUsers(){
 const q=$('#adminBuscarUsuario').value.trim().toLowerCase();
 const rows=adminUsers.filter(u=>String(u.nombre).toLowerCase().includes(q)||String(u.email).toLowerCase().includes(q));
 $('#adminListaUsuarios').innerHTML=rows.map(u=>{
  const disabled=!u.activo;
  return adminItem(u.nombre,`${esc(u.email)} · ${u.rol==='ADMIN'?'ADMIN':'Modo inicial: '+esc(u.rol)} · ${u.tiene_foto?'Con foto':'Sin foto'} · ${u.perfil_completo?'Perfil completo':'Perfil incompleto'}`,
    `<button data-admin-notify="${esc(u.id)}"><i class="fa-solid fa-paper-plane"></i> Notificar</button>
    ${u.bloqueado_login?`<button data-admin-unlock="${esc(u.id)}">Desbloquear login</button>`:''}
    ${u.rol!=='ADMIN'?`<button class="${disabled?'':'warn'}" data-admin-toggle="${esc(u.id)}" data-next="${disabled?'true':'false'}">${disabled?'Reactivar':'Desactivar'}</button> <button class="warn" data-admin-delete="${esc(u.id)}">Eliminar</button>`:''}`,
    adminBadge(disabled?'Desactivada':'Activa',disabled));
 }).join('')||'<p>No se encontraron usuarios.</p>';
 document.querySelectorAll('[data-admin-notify]').forEach(b=>b.onclick=()=>{
   const options=adminTemplates.filter(x=>x.activa).map(t=>`<option value="${Number(t.id)}">${esc(t.titulo)}</option>`).join('');
   openForm('Enviar notificación',`<label>Plantilla<select name="plantilla_id" required>${options}</select></label><p class="muted">El mensaje se enviará a la bandeja de notificaciones del usuario.</p>`,async f=>{
    await adminSend(`/usuarios/${b.dataset.adminNotify}/notificar`,'POST',{plantilla_id:Number(f.get('plantilla_id'))});notice('Notificación enviada.');
   });
 });
 document.querySelectorAll('[data-admin-toggle]').forEach(b=>b.onclick=()=>openForm('Cambiar estado de cuenta',
   `<p>La cuenta ${b.dataset.next==='true'?'volverá a tener acceso':'quedará suspendida hasta su reactivación'}.</p>`,async()=>{
    await adminSend(`/usuarios/${b.dataset.adminToggle}/estado`,'PATCH',{activo:b.dataset.next==='true'});
    await loadAdmin();notice('Cuenta actualizada.');
   }));
 document.querySelectorAll('[data-admin-delete]').forEach(b=>b.onclick=()=>openForm('Eliminar cuenta definitivamente',
  '<p><strong>Acción irreversible.</strong> Podrían perderse perfiles, mensajes e historial asociado. Escribe ELIMINAR para confirmar.</p><label>Confirmación<input name="confirmacion" required placeholder="ELIMINAR" autocomplete="off"></label>',async f=>{
   if(String(f.get('confirmacion'))!=='ELIMINAR')throw new Error('Escribe ELIMINAR exactamente.');
   await adminSend(`/usuarios/${b.dataset.adminDelete}?confirmar=ELIMINAR`,'DELETE');
   await loadAdmin();notice('Cuenta eliminada del sistema.');
  }));
 document.querySelectorAll('[data-admin-unlock]').forEach(b=>b.onclick=()=>openForm('Desbloquear intentos',
  '<p>Se restablecerá el contador de intentos fallidos del usuario.</p>',async()=>{
   await adminSend(`/usuarios/${b.dataset.adminUnlock}/desbloquear`,'POST',{});await loadAdmin();notice('Acceso desbloqueado.');
  }));
}
function openTradeEditor(trade){
 openForm(trade?'Modificar oficio':'Añadir oficio',
 `<label>Nombre del oficio<input name="nombre" value="${esc(trade?.nombre||'')}" minlength="3" maxlength="90" required></label>
 <label class="check"><input type="checkbox" name="activo" ${trade&&!trade.activo?'':'checked'}> Oficio activo en el catálogo</label>`,async f=>{
  const body={nombre:String(f.get('nombre')).trim(),activo:f.has('activo')};
  if(trade)await adminSend(`/oficios/${trade.id}`,'PATCH',body);
  else await adminSend('/oficios','POST',body);
  await loadAdmin();notice('Catálogo actualizado.');
  catalogs.oficios=await apiRequest('/api/catalogos/oficios');
  document.querySelectorAll('select[name=oficio_id]').forEach(s=>fillSelect(s,catalogs.oficios,'Selecciona un oficio'));
 });
}
function renderAdminTrades(trades){
 $('#adminListaOficios').innerHTML=trades.map(t=>adminItem(t.nombre,
  `Oficio #${t.id} · ${t.activo?'Disponible para publicar':'Oculto para nuevas solicitudes'}`,
  `<button data-admin-edit-trade="${t.id}"><i class="fa-solid fa-pen"></i> Editar</button>`,adminBadge(t.activo?'Activo':'Inactivo',!t.activo))).join('');
 document.querySelectorAll('[data-admin-edit-trade]').forEach(b=>b.onclick=()=>openTradeEditor(trades.find(x=>x.id===Number(b.dataset.adminEditTrade))));
}
function renderAdminRequests(rows){
 $('#adminListaSolicitudes').innerHTML=rows.map(p=>adminItem(p.titulo,
  `Por ${esc(p.cliente)} · ${esc(p.estado)} · ${esc(p.fecha)}`,
  p.estado==='abierta'?`<button class="warn" data-admin-moderate="${esc(p.id)}">Retirar y avisar</button>`:'',adminBadge(p.estado,p.estado==='cancelada'))).join('')||'<p>Sin solicitudes todavía.</p>';
 document.querySelectorAll('[data-admin-moderate]').forEach(b=>b.onclick=()=>openForm('Retirar publicación',
  '<label>Motivo de moderación<textarea name="motivo" minlength="10" maxlength="500" required placeholder="Explica la norma incumplida"></textarea></label>',async f=>{
   await adminSend(`/solicitudes/${b.dataset.adminModerate}/moderar`,'POST',{motivo:String(f.get('motivo')).trim()});
   await loadAdmin();notice('Publicación retirada y cliente notificado.');
  }));
}
function openTemplateEditor(template){
 openForm(template?'Editar plantilla':'Nueva plantilla de notificación',
  `<label>Título<input name="titulo" value="${esc(template?.titulo||'')}" required minlength="4" maxlength="120"></label>
   <label>Mensaje<textarea name="detalle" required minlength="10" maxlength="1000">${esc(template?.detalle||'')}</textarea></label>
   <label class="check"><input type="checkbox" name="activa" ${template&&!template.activa?'':'checked'}> Disponible para enviar</label>`,async f=>{
   const data={titulo:String(f.get('titulo')).trim(),detalle:String(f.get('detalle')).trim(),activa:f.has('activa')};
   if(template)await adminSend(`/plantillas/${template.id}`,'PATCH',data);
   else await adminSend('/plantillas','POST',data);
   await loadAdmin();notice('Plantilla guardada.');
  });
}
function renderAdminTemplates(){
 $('#adminListaPlantillas').innerHTML=adminTemplates.map(p=>adminItem(p.titulo,esc(p.detalle),
  `<button data-admin-template="${p.id}">Editar mensaje</button>`,adminBadge(p.activa?'Activa':'Inactiva',!p.activa))).join('');
 document.querySelectorAll('[data-admin-template]').forEach(b=>b.onclick=()=>openTemplateEditor(adminTemplates.find(x=>x.id===Number(b.dataset.adminTemplate))));
}
document.querySelectorAll('[data-admin-tab]').forEach(b=>b.addEventListener('click',()=>{
 document.querySelectorAll('[data-admin-tab]').forEach(x=>x.classList.toggle('active',x===b));
 const tab=b.dataset.adminTab;
 if(tab==='reportes' && typeof adminReportEnsure === 'function') adminReportEnsure().catch(e=>notice(e.message));
 ['usuarios','oficios','solicitudes','plantillas','reportes'].forEach(x=>document.getElementById('admin'+x.charAt(0).toUpperCase()+x.slice(1)).hidden=x!==tab);
}));
$('#adminActualizar').onclick=()=>run(loadAdmin,$('#adminActualizar'));
$('#adminBuscarUsuario').oninput=renderAdminUsers;
$('#adminCrearOficio').onclick=()=>openTradeEditor(null);
$('#adminCrearPlantilla').onclick=()=>openTemplateEditor(null);

$('#adminDescargarReporte').onclick=()=>document.querySelector('[data-admin-tab="reportes"]').click();

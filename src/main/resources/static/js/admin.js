"use strict";
let adminTemplates = [];
let adminUsers = [];
let adminCategories = [], adminTrades = [];
const adminGet = path => apiRequest("/api/admin" + path);
const adminSend = (path,method,body) => apiRequest("/api/admin"+path,{method,body});
function adminBadge(text,off=false){return `<span class="admin-tag ${off?'off':''}">${esc(text)}</span>`;}
function adminItem(title, subtitle, actions="", tag=""){
 return `<div class="admin-item"><div><h3>${esc(title)} ${tag}</h3><p>${subtitle}</p></div><div class="admin-actions">${actions}</div></div>`;
}
async function loadAdmin(){
 if(appRole !== "ADMIN")throw new Error("Solo el administrador puede consultar este panel.");
 const [stats,users,trades,requests,templates,categories] = await Promise.all([
  adminGet('/resumen'),adminGet('/usuarios'),adminGet('/oficios'),adminGet('/solicitudes'),adminGet('/plantillas'),adminGet('/categorias')
 ]);
 adminTemplates=templates;adminUsers=users.filter(u=>u.rol!=='ADMIN');adminCategories=categories;adminTrades=trades;
 const labels={usuarios:'Usuarios totales',activos:'Cuentas activas',trabajadores:'Inicio: trabajar',clientes:'Inicio: contratar',oficios:'Oficios activos',solicitudes:'Solicitudes',contrataciones:'Contrataciones',ayudantes:'Ayudantes publicados'};
 $('#adminEstadisticas').innerHTML=Object.entries(labels).map(([k,label])=>`<article class="admin-stat"><span>${esc(label)}</span><strong>${Number(stats[k]||0).toLocaleString('es-PE')}</strong></article>`).join('');
 renderAdminUsers();renderAdminTrades();renderAdminRequests(requests);renderAdminTemplates();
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
async function refreshAdminCatalog(){
 catalogs.oficios=await apiRequest('/api/catalogos/oficios');setupCategories();
 await loadAdmin();
 const reportSelect=$('#adminReportOficio');
 if(reportSelect&&adminReportCatalogue){const previous=reportSelect.value;reportSelect.innerHTML='<option value="">Todos los oficios</option>'+adminTrades.map(o=>`<option value="${Number(o.id)}">${esc(o.nombre)}${o.activo?'':' (inactivo)'}</option>`).join('');reportSelect.value=previous;adminReportMarkStale();}
 notice('Catálogo actualizado.');
}
function openCategoryEditor(category){
 openForm(category?'Editar categoría':'Nueva categoría',`<label>Nombre<input name="nombre" value="${esc(category?.nombre||'')}" minlength="3" maxlength="80" required></label>
 <label class="check"><input type="checkbox" name="activo" ${category&&!category.activo?'':'checked'}> Categoría activa</label><p class="muted">Se crea automáticamente su opción general. Desactivarla oculta todas sus especialidades para nuevas selecciones; al reactivarla se conservan sus estados individuales.</p>`,async f=>{
 const body={nombre:String(f.get('nombre')).trim(),activo:f.has('activo')};
 await adminSend(category?`/categorias/${category.id}`:'/categorias',category?'PATCH':'POST',body);await refreshAdminCatalog();
 });
}
function openTradeEditor(trade,categoryId=null){
 const selected=trade?.categoria_id??categoryId;
 openForm(trade?'Modificar especialidad':'Añadir especialidad',
 `<label>Nombre del oficio<input name="nombre" value="${esc(trade?.nombre||'')}" minlength="3" maxlength="90" required></label>
 <label>Categoría<select name="categoria_id" required>${adminCategories.map(c=>`<option value="${Number(c.id)}" ${Number(selected)===Number(c.id)?'selected':''}>${esc(c.nombre)}${c.activo?'':' (inactiva)'}</option>`).join('')}</select></label>
 <label class="check"><input type="checkbox" name="activo" ${trade&&!(trade.oficio_activo??trade.activo)?'':'checked'}> Especialidad activa</label>`,async f=>{
 const body={nombre:String(f.get('nombre')).trim(),activo:f.has('activo'),categoria_id:Number(f.get('categoria_id'))};
 await adminSend(trade?`/oficios/${trade.id}`:'/oficios',trade?'PATCH':'POST',body);await refreshAdminCatalog();
 });
}
function renderAdminTrades(){
 const root=$('#adminListaOficios');const opened=new Set([...root.querySelectorAll('details[open]')].map(e=>e.dataset.cat));
 const q=$('#adminBuscarOficio').value.trim().toLocaleLowerCase('es');
 $('#adminCatalogCounts').textContent=`${adminCategories.length} categorías · ${adminTrades.filter(o=>!o.es_general).length} especialidades · ${adminCategories.filter(c=>c.activo).length} categorías activas`;
 root.innerHTML=adminCategories.map(c=>{
 const all=adminTrades.filter(o=>Number(o.categoria_id)===Number(c.id));
 const children=all.filter(o=>!o.es_general);const match=c.nombre.toLocaleLowerCase('es').includes(q);
 const visible=match?children:children.filter(o=>(o.nombre+' '+(o.especialidad||'')).toLocaleLowerCase('es').includes(q));
 if(q&&!match&&!visible.length)return '';
 return `<details class="catalog-admin-group" data-cat="${Number(c.id)}" ${opened.has(String(c.id))||q?'open':''}><summary><div class="catalog-admin-summary"><strong>${esc(c.nombre)}</strong><span class="muted">${children.length} especialidades · ${children.filter(o=>o.activo).length} disponibles</span></div>${adminBadge(c.activo?'Activa':'Inactiva',!c.activo)}</summary><div class="catalog-admin-body"><div class="admin-actions"><button type="button" data-edit-category="${Number(c.id)}"><i class="fa-solid fa-pen"></i> Editar / estado</button><button type="button" data-add-child="${Number(c.id)}"><i class="fa-solid fa-plus"></i> Especialidad</button></div><p class="muted">Opción general automática · ${c.activo?'Disponible':'No disponible'}</p>${visible.map(t=>adminItem(t.especialidad||t.nombre,`Oficio #${t.id}${t.especialidad&&t.nombre!==t.especialidad?' · '+esc(t.nombre):''}`,`<button data-admin-edit-trade="${Number(t.id)}">Editar / estado</button>`,adminBadge(t.activo?'Activo':t.oficio_activo?'Categoría inactiva':'Inactivo',!t.activo))).join('')||'<p class="muted">No hay especialidades.</p>'}</div></details>`;
 }).join('')||'<p>No se encontraron resultados.</p>';
 root.querySelectorAll('[data-edit-category]').forEach(b=>b.onclick=()=>openCategoryEditor(adminCategories.find(c=>Number(c.id)===Number(b.dataset.editCategory))));
 root.querySelectorAll('[data-add-child]').forEach(b=>b.onclick=()=>openTradeEditor(null,Number(b.dataset.addChild)));
 root.querySelectorAll('[data-admin-edit-trade]').forEach(b=>b.onclick=()=>openTradeEditor(adminTrades.find(x=>Number(x.id)===Number(b.dataset.adminEditTrade))));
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
function selectAdminTab(tab,record=true){
 if(!['usuarios','oficios','solicitudes','plantillas','reportes'].includes(tab))return;
 adminRouteTab=tab;
 document.querySelectorAll('[data-admin-tab]').forEach(x=>x.classList.toggle('active',x.dataset.adminTab===tab));
 if(record&&activeView==='admin')recordNavigation('admin');
 if(tab==='reportes' && typeof adminReportEnsure === 'function') adminReportEnsure().catch(e=>notice(e.message));
 ['usuarios','oficios','solicitudes','plantillas','reportes'].forEach(x=>document.getElementById('admin'+x.charAt(0).toUpperCase()+x.slice(1)).hidden=x!==tab);
}
document.querySelectorAll('[data-admin-tab]').forEach(b=>b.addEventListener('click',()=>selectAdminTab(b.dataset.adminTab)));
$('#adminActualizar').onclick=()=>run(loadAdmin,$('#adminActualizar'));
$('#adminBuscarUsuario').oninput=renderAdminUsers;
$('#adminCrearCategoria').onclick=()=>openCategoryEditor(null);
$('#adminBuscarOficio').oninput=renderAdminTrades;
$('#adminCrearOficio').onclick=()=>openTradeEditor(null);
$('#adminCrearPlantilla').onclick=()=>openTemplateEditor(null);

$('#adminDescargarReporte').onclick=()=>document.querySelector('[data-admin-tab="reportes"]').click();

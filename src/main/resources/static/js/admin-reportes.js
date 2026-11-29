"use strict";
// Informes administrativos: configuración personalizable, tablas reales y exportación autenticada.
let adminReportCatalogue = null;
let adminReportLoading = null;
const adminReportPresets = {
  general: { title: "Reporte - General de ChambaCerca", sections: ["usuarios", "oficios", "trabajos", "ayudantes"] },
  personas: { title: "Reporte - Usuarios y correos", sections: ["usuarios", "correos"] },
  operacion: { title: "Reporte - Trabajos y contrataciones", sections: ["trabajos", "postulaciones", "ayudantes", "directos", "externos"] },
  oficios: { title: "Reporte - Oficios y demanda", sections: ["oficios", "trabajos", "ayudantes"] },
  comunicacion: { title: "Reporte - Notificaciones y comunicación", sections: ["correos", "notificaciones"] },
  todo: { title: "Reporte - Integral de ChambaCerca", sections: null }
};

async function adminReportEnsure() {
  if (adminReportCatalogue) return;
  if (adminReportLoading) return adminReportLoading;
  adminReportLoading = (async () => {
    const [catalogue, trades] = await Promise.all([adminGet('/informes/catalogo'), adminGet('/oficios')]);
    adminReportCatalogue = catalogue.sections;
    $('#adminReportOficio').innerHTML = '<option value="">Todos los oficios</option>' +
      trades.map(t => `<option value="${Number(t.id)}">${esc(t.nombre)}${t.activo ? '' : ' (inactivo)'}</option>`).join('');
    $('#adminReportSecciones').innerHTML = adminReportCatalogue.map(s => `
      <label class="admin-report-section-choice">
        <input type="checkbox" data-admin-report-section="${esc(s.key)}" ${adminReportPresets.general.sections.includes(s.key) ? 'checked' : ''}>
        <span><strong>${esc(s.title)}</strong><small>${esc(s.description)}</small></span>
      </label>`).join('');
    $('#adminReportColumnas').innerHTML = adminReportCatalogue.map(s => `
      <div class="admin-report-column-group" data-report-group="${esc(s.key)}">
        <strong>${esc(s.title)}</strong>
        <div class="admin-report-column-options">
          ${s.columns.map(c => `<label><input type="checkbox" data-report-col="${esc(s.key)}" value="${esc(c.key)}" ${c.key === 'id' || c.key === 'detalle' ? '' : 'checked'}>${esc(c.label)}</label>`).join('')}
        </div>
      </div>`).join('');
    document.querySelectorAll('[data-admin-report-section]').forEach(b=>b.addEventListener('change', () => {
      $('#adminReportPreset').value = 'personalizado';
      adminReportColumnsVisibility();adminReportMarkStale();
    }));
    document.querySelectorAll('[data-report-col]').forEach(b=>b.addEventListener('change', adminReportMarkStale));
    $('#adminReportPreset').addEventListener('change', () => {
      const config=adminReportPresets[$('#adminReportPreset').value];
      if(!config) return;
      $('#adminReportTitulo').value=config.title;
      for(const b of document.querySelectorAll('[data-admin-report-section]')) {
        b.checked= !config.sections || config.sections.includes(b.dataset.adminReportSection);
      }
      adminReportColumnsVisibility();adminReportMarkStale();
    });
    $('#adminReportForm').addEventListener('submit',e=>{
      e.preventDefault();run(adminReportPreview,$('#adminReportVista'));
    });
    $('#adminReportPdf').onclick=()=>run(()=>adminReportDownload('pdf'),$('#adminReportPdf'));
    $('#adminReportExcel').onclick=()=>run(()=>adminReportDownload('xlsx'),$('#adminReportExcel'));
    $('#adminReportImprimir').onclick=()=>run(adminReportOpenPrint,$('#adminReportImprimir'));
    $('#adminReportActualizar').onclick=()=>run(adminReportPreview,$('#adminReportActualizar'));
    for(const input of $('#adminReportForm').querySelectorAll('input,select,textarea')){
      if(input.id==='adminReportPreset')continue;
      input.addEventListener('input',adminReportMarkStale);
      input.addEventListener('change',adminReportMarkStale);
    }
    adminReportColumnsVisibility();
  })();
  try{await adminReportLoading;}finally{adminReportLoading=null;}
}
function adminReportColumnsVisibility(){
  const chosen=new Set(Array.from(document.querySelectorAll('[data-admin-report-section]:checked'),b=>b.dataset.adminReportSection));
  document.querySelectorAll('[data-report-group]').forEach(g=>g.hidden=!chosen.has(g.dataset.reportGroup));
}
function adminReportMarkStale(){
  if(!$('#adminReportResultados').hidden){
    $('#adminReportAvisos').innerHTML='<p><i class="fa-solid fa-circle-info"></i> Has cambiado los filtros. Pulsa «Analizar y previsualizar» para actualizar las tablas.</p>';
  }
}
function adminReportParams(){
  const categories=Array.from(document.querySelectorAll('[data-admin-report-section]:checked'),x=>x.dataset.adminReportSection);
  if(categories.length===0) throw new Error('Selecciona al menos una tabla para el informe.');
  const from=$('#adminReportDesde').value,to=$('#adminReportHasta').value;
  if(from&&to&&from>to)throw new Error('La fecha inicial debe ser anterior o igual a la fecha final.');
  const q=new URLSearchParams();
  q.set('categorias',categories.join(','));
  const values={titulo:$('#adminReportTitulo').value.trim(),descripcion:$('#adminReportDescripcion').value.trim(),
    desde:from,hasta:to,estado:$('#adminReportEstado').value,rol:$('#adminReportRol').value,
    oficio:$('#adminReportOficio').value,buscar:$('#adminReportBuscar').value.trim(),resumen:String($('#adminReportResumen').checked)};
  for(const [k,v] of Object.entries(values))if(v)q.set(k,v);
  for(const section of categories){
    const checked=Array.from(document.querySelectorAll(`[data-report-col="${section}"]:checked`),b=>b.value);
    if(!checked.length)throw new Error(`Selecciona una columna en «${adminReportCatalogue.find(s=>s.key===section)?.title||section}».`);
    q.set('columnas_'+section,checked.join(','));
  }
  return q;
}
function adminReportFormat(value){
  if(value===null||value===undefined)return '—';
  return typeof value==='number'?value.toLocaleString('es-PE',{maximumFractionDigits:2}):String(value);
}
function adminReportKpi(title,value,details=''){
  return `<div class="admin-report-kpi"><span>${esc(title)}</span><strong>${esc(adminReportFormat(value))}</strong>${details?`<small class="muted">${esc(details)}</small>`:''}</div>`;
}
function adminReportBars(rows,nameKey){
  if(!rows?.length)return '<p class="muted">Aún no hay datos disponibles.</p>';
  const maximum=Math.max(1,...rows.map(x=>Number(x.total)||0));
  return rows.map(item=>{
    const name=String(item[nameKey]??'Sin nombre'),total=Number(item.total)||0;
    return `<div class="admin-report-bar-line" title="${esc(name)}: ${total}">
      <span>${esc(name)}</span><div class="admin-report-bar-track"><span class="admin-report-bar-fill" style="width:${Math.max(.4,Math.min(100,100*total/maximum))}%"></span></div><b>${total.toLocaleString('es-PE')}</b></div>`;
  }).join('');
}
function adminReportRender(data){
  $('#adminReportResultados').hidden=false;
  $('#adminReportVacio').hidden=true;
  $('#adminReportNombre').textContent=data.title;
  $('#adminReportFecha').textContent='Generado el '+data.generatedAt+' · Datos extraídos del servidor';
  if(data.includeSummary){
    const m=data.metrics;
    $('#adminReportKpis').innerHTML=[
      adminReportKpi('Clientes y trabajadores',m.usuarios),
      adminReportKpi('Cuentas activas',m.cuentasActivas),
      adminReportKpi('Perfiles por completar',m.perfilesIncompletos),
      adminReportKpi('Trabajos publicados',m.trabajos),
      adminReportKpi('Trabajos realizados',m.realizados),
      adminReportKpi('Trabajos abiertos',m.abiertos),
      adminReportKpi('Trabajos en curso',m.enCurso),
      adminReportKpi('Trabajos cancelados',m.cancelados),
      adminReportKpi('Solicitudes de ayudante',m.solicitudesAyudantes),
      adminReportKpi('Presupuesto finalizado (S/)',m.presupuestosFinalizados,'No equivale a pagos cobrados')
    ].join('');
    $('.admin-report-chart-grid').hidden=false;
    $('#adminReportGraficoEstados').innerHTML=adminReportBars(data.statuses,'estado');
    $('#adminReportGraficoOficios').innerHTML=adminReportBars(data.topOficios,'nombre');
  }else{
    $('#adminReportKpis').innerHTML='';$('.admin-report-chart-grid').hidden=true;
  }
  $('#adminReportTablas').innerHTML=data.sections.map(s=>{
    const columns=s.columns;
    return `<section class="admin-report-table-section"><div class="admin-report-table-head"><h4>${esc(s.title)}</h4><span class="admin-report-count">${Number(s.total).toLocaleString('es-PE')} registros</span></div>
      <p class="muted">${esc(s.description)}</p>
      <p class="admin-report-scroll-hint"><i class="fa-solid fa-arrows-left-right"></i> Desliza horizontalmente para ver todas las columnas. En el PDF se distribuyen en páginas sin cortar los datos.</p>
      <div class="admin-report-table-wrap" tabindex="0" aria-label="Tabla de ${esc(s.title)}. Usa desplazamiento horizontal para ver más columnas"><table class="admin-report-table"><thead><tr>${columns.map(c=>`<th>${esc(c.label)}</th>`).join('')}</tr></thead>
      <tbody>${s.rows.length?s.rows.map(row=>`<tr>${columns.map(c=>`<td>${esc(adminReportFormat(row[c.key]))}</td>`).join('')}</tr>`).join(''):`<tr><td colspan="${columns.length}">Sin registros con estos filtros.</td></tr>`}</tbody></table></div>
      <p class="admin-report-table-note">${s.total>12?'Se muestran los primeros 12 registros. Descarga el PDF/Excel para obtener el detalle filtrado.':'Se muestran todos los registros encontrados.'}</p></section>`;
  }).join('');
  $('#adminReportAvisos').innerHTML=(data.warnings||[]).map(x=>`<p><i class="fa-solid fa-circle-info"></i> ${esc(x)}</p>`).join('');
}
async function adminReportPreview(){
  if(appRole!=='ADMIN')throw new Error('Acceso exclusivo del administrador.');
  await adminReportEnsure();
  const params=adminReportParams();
  const data=await adminGet('/informes/preview?'+params);
  adminReportRender(data);
  $('#adminReportResultados').scrollIntoView({behavior:'smooth',block:'start'});
}
async function adminReportFetchFile(extension){
  if(appRole!=='ADMIN')throw new Error('Acceso exclusivo del administrador.');
  await adminReportEnsure();
  const params=adminReportParams();
  const session=(await db.auth.getSession()).data.session;
  if(!session?.access_token)throw new Error('Inicia sesión para descargar el informe.');
  const base=window.CHAMBACERCA_CONFIG.apiBaseUrl.replace(/\/$/,'');
  let response;
  try {
    response=await fetch(`${base}/api/admin/informes/${extension}?${params.toString()}`,{
      headers:{Authorization:`Bearer ${session.access_token}`,Accept:extension==='pdf'?'application/pdf':'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'}
    });
  }catch(_){throw new Error('No hay conexión con Spring Boot para generar el informe.');}
  if(!response.ok){
    if(response.status===401||response.status===403){const status=await apiRequest('/api/auth/admin/status').catch(()=>null);if(status?.remaining_seconds===0)void lockAdmin();}
    const detail=await response.json().catch(()=>({}));
    throw new Error(detail.error||detail.detail||`No se pudo generar el informe (HTTP ${response.status}).`);
  }
  const blob=await response.blob();
  if(blob.size<20)throw new Error('El servidor devolvió un archivo vacío.');
  const suggested=response.headers.get('content-disposition')?.match(/filename="?([^";]+)"?/i)?.[1];
  const title=($('#adminReportTitulo').value.trim()||'Reporte - ChambaCerca').normalize('NFD')
    .replace(/[\u0300-\u036f]/g,'').toLowerCase().replace(/[^a-z0-9]+/g,'-').replace(/^-|-$/g,'').slice(0,65);
  const fallback=(title||'reporte-chambacerca')+'-'+new Date().toISOString().slice(0,10)+'.'+extension;
  return {blob,name:suggested||fallback};
}
async function adminReportDownload(extension){
  const {blob,name}=await adminReportFetchFile(extension);
  const link=document.createElement('a'),url=URL.createObjectURL(blob);
  link.href=url;link.download=name;
  document.body.appendChild(link);link.click();link.remove();
  setTimeout(()=>URL.revokeObjectURL(url),60000);
  notice(extension==='pdf'?'PDF generado. Ábrelo para revisarlo o imprimirlo.':'Excel (.xlsx) descargado con hojas organizadas.');
}
async function adminReportOpenPrint(){
  // La ventana debe abrirse dentro del clic del usuario para que el navegador no bloquee el PDF.
  const tab=window.open('about:blank','_blank');
  if(!tab)throw new Error('Permite ventanas emergentes de esta página para abrir el PDF e imprimirlo.');
  try{
    tab.document.title='Generando reporte de ChambaCerca';
    tab.document.body.textContent='Generando el documento PDF...';
    const {blob}=await adminReportFetchFile('pdf');
    const url=URL.createObjectURL(blob);
    tab.location.replace(url);
    setTimeout(()=>URL.revokeObjectURL(url),5*60*1000);
    notice('Se abrió el PDF. En su visor usa Imprimir (Ctrl+P).');
  }catch(error){tab.close();throw error;}
}

"use strict";
function categoriesOf(rows) {
 const result=new Map();
 for(const o of rows) if(o.categoria_id!=null&&!result.has(Number(o.categoria_id))) result.set(Number(o.categoria_id),{id:Number(o.categoria_id),nombre:o.categoria,icono:o.icono});
 return [...result.values()].sort((a,b)=>a.id-b.id);
}
function tradeById(id, rows=catalogs.oficios){return rows.find(o=>Number(o.id)===Number(id));}
function activeTrades(){return catalogs.oficios.filter(o=>o.activo!==false);}
function equivalentTrade(a,b){
 return Boolean(a&&b&&(Number(a.id)===Number(b.id)||(!a.es_general&&!b.es_general&&a.especialidad&&a.especialidad===b.especialidad&&Number(a.categoria_id)===Number(b.categoria_id))));
}
function matchTrade(id, category, skill, rows=catalogs.oficios){
 const trade=tradeById(id,rows);
 if(category && Number(trade?.categoria_id)!==Number(category))return false;
 return !skill||equivalentTrade(trade,tradeById(skill,rows));
}
function relevantTradeIds(skills, rows=catalogs.oficios){
 const mine=skills.map(id=>tradeById(id,rows)).filter(Boolean);
 return rows.filter(o=>mine.some(m=>equivalentTrade(m,o)||(Number(m.categoria_id)===Number(o.categoria_id)&&(m.es_general||o.es_general)))).map(o=>Number(o.id));
}
function configureCategory(form, selectedId=null){
 if(!form)return;
 const category=form.elements.namedItem('categoria');
 const trade=form.elements.namedItem('oficio_id')||form.elements.namedItem('oficio');
 if(!category||!trade)return;
 const filter=trade.name==='oficio';
 const rows=activeTrades();
 const categories=categoriesOf(rows);
 const previous=selectedId!=null?tradeById(selectedId):null;
 const catValue=previous?.categoria_id??category.value;
 const old=selectedId??trade.value;
 fillSelect(category,categories,filter?'Todas las categorías':'Selecciona una categoría');
 category.value=String(catValue??'');
 const update=(keep=null)=>{
  const id=Number(category.value);
  const children=rows.filter(o=>Number(o.categoria_id)===id&&!o.es_general);
  const uniqueChildren=[...new Map(children.map(o=>[o.especialidad||`id-${o.id}`,o])).values()].sort((a,b)=>(a.especialidad||a.nombre).localeCompare(b.especialidad||b.nombre,'es'));
  const general=rows.find(o=>Number(o.categoria_id)===id&&o.es_general);
  trade.replaceChildren();
  const opt=document.createElement('option');
  opt.value=filter?'':String(general?.id??'');
  opt.textContent=filter?'Todas las especialidades':id?'Solo categoría general':'Primero elige una categoría';
  trade.append(opt);
  for(const o of uniqueChildren){const item=document.createElement('option');item.value=String(o.id);item.textContent=o.especialidad||o.nombre;trade.append(item);}
  // Preserve the historic oficio ID when editing an existing publication.
  const historic=keep!=null?tradeById(keep):null;
  if(historic&&Number(historic.categoria_id)===id&&!historic.es_general&&historic.activo!==false&&![...trade.options].some(o=>o.value===String(keep))){
   const item=document.createElement('option');item.value=String(historic.id);item.textContent=(historic.especialidad||historic.nombre)+' (actual)';trade.append(item);
  }
  trade.disabled=!id;
  if(keep!=null&&[...trade.options].some(o=>o.value===String(keep)))trade.value=String(keep);
  if(filter)syncCategoryTiles();
 };
 category.onchange=()=>update();
 form.onreset=()=>setTimeout(()=>{category.value='';update();},0);
 update(old);
}
function setupCategories(){
 for(const id of ['filtros','publicacionForm','oficioForm'])configureCategory(document.getElementById(id));
 renderCategoryTiles();
}
function renderCategoryTiles(){
 const root=document.getElementById('categoryTiles');if(!root)return;
 const known=new Set(['fa-screwdriver-wrench','fa-broom','fa-scissors','fa-utensils','fa-book-open','fa-paw','fa-truck','fa-laptop','fa-ellipsis']);
 const cats=categoriesOf(activeTrades()).filter(c=>c.id!==9||activeTrades().some(o=>Number(o.categoria_id)===9&&!o.es_general));
 root.innerHTML=cats.map(c=>`<button type="button" class="category-tile" data-category="${c.id}" aria-pressed="false"><i class="fa-solid ${known.has(c.icono)?c.icono:'fa-ellipsis'}" aria-hidden="true"></i><span>${esc(c.nombre)}</span></button>`).join('');
 root.querySelectorAll('[data-category]').forEach(b=>b.onclick=()=>{
  const field=document.querySelector('#filtros [name=categoria]');field.value=field.value===b.dataset.category?'':b.dataset.category;field.onchange();run(()=>search(true));
 });syncCategoryTiles();
}
function syncCategoryTiles(){
 const value=document.querySelector('#filtros [name=categoria]')?.value;
 document.querySelectorAll('[data-category]').forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.category===value)));
}
function categoryLabel(id){return tradeById(id)?.categoria||'Otros oficios';}
function tradeLabel(id){const o=tradeById(id);return o?.es_general?'Servicio general':o?.especialidad||o?.nombre||'Oficio no disponible';}

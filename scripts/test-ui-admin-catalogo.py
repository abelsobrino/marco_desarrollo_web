from pathlib import Path
from playwright.sync_api import sync_playwright
import os
root=Path(__file__).resolve().parents[1]/'src/main/resources/static'
read=lambda p:(root/p).read_text()
with sync_playwright() as p:
 browser=p.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH') or None,headless=True,args=['--no-sandbox'])
 page=browser.new_page(viewport={'width':1200,'height':800});errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
 page.set_content(read('vistas/admin.html')+'<dialog id="formDialog"><h2 id="accionTitulo"></h2><form id="accionForm"><div id="accionCampos"></div><p id="dialogError"></p><button type="submit">Guardar</button><button id="cerrarDialog" type="button">Cerrar</button></form></dialog>')
 page.add_style_tag(content=read('css/admin.css'))
 page.add_script_tag(content='''
 const $=s=>document.querySelector(s); const esc=v=>String(v??'').replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;');
 let appRole='ADMIN',modalAction,adminRouteTab='usuarios',activeView='admin';function recordNavigation(){}let adminReportCatalogue=null;const catalogs={oficios:[]};function setupCategories(){}function notice(){}function run(f){return f()}function errorText(e){return e.message}
 const cats=[{id:1,nombre:'Reparaciones',activo:true},{id:2,nombre:'Limpieza',activo:true}];const trades=[{id:10,categoria_id:1,nombre:'Reparaciones (general)',es_general:true,oficio_activo:true},{id:11,categoria_id:1,nombre:'Electricidad',oficio_activo:true},{id:12,categoria_id:1,nombre:'Pintura',oficio_activo:false},{id:20,categoria_id:2,nombre:'Limpieza (general)',es_general:true,oficio_activo:true}];
 function publicTrades(){return trades.map(t=>({...t,categoria:cats.find(c=>c.id===t.categoria_id).nombre,activo:cats.find(c=>c.id===t.categoria_id).activo&&t.oficio_activo}));}
 async function apiRequest(path,opt={}){const key=path.replace('/api/admin','');if(opt.method){if(key==='/categorias'){let id=cats.length+1;cats.push({id,...opt.body});trades.push({id:30,categoria_id:id,nombre:opt.body.nombre+' (general)',es_general:true,oficio_activo:opt.body.activo});}else if(key.startsWith('/categorias/')){let c=cats.find(c=>c.id===Number(key.split('/').pop()));Object.assign(c,opt.body);trades.find(t=>t.categoria_id===c.id&&t.es_general).oficio_activo=c.activo;}else if(key==='/oficios'){trades.push({id:31,...opt.body,oficio_activo:opt.body.activo});}return {ok:true};}if(key==='/categorias')return cats;if(key==='/oficios'||path==='/api/catalogos/oficios')return publicTrades();if(key==='/resumen')return {};return [];}
 ''')
 page.add_script_tag(content=read('js/modal.js'));page.add_script_tag(content=read('js/admin.js'))
 page.evaluate("document.querySelector('#admin').hidden=false;loadAdmin()")
 page.locator('[data-admin-tab=oficios]').click();page.locator('summary').first.click();assert page.locator('[data-admin-edit-trade="11"]').is_visible()
 page.locator('#adminBuscarOficio').fill('electricidad');assert page.locator('#adminListaOficios details').count()==1;page.locator('#adminBuscarOficio').fill('')
 page.locator('#adminCrearCategoria').click();page.locator('#accionForm [name=nombre]').fill('Prueba nueva');page.locator('#accionForm button[type=submit]').click();page.wait_for_selector('#formDialog',state='hidden');assert page.get_by_text('Prueba nueva',exact=True).is_visible()
 page.locator('[data-cat="3"] summary').click();page.locator('[data-add-child="3"]').click();assert page.locator('#accionForm [name=categoria_id]').input_value()=='3';page.locator('#accionForm [name=nombre]').fill('Oficio nuevo');page.locator('#accionForm button[type=submit]').click();page.wait_for_selector('#formDialog',state='hidden');assert page.locator('[data-admin-edit-trade="31"]').is_visible()
 page.locator('[data-edit-category="3"]').click();page.locator('#accionForm [name=activo]').uncheck();page.locator('#accionForm button[type=submit]').click();page.wait_for_selector('#formDialog',state='hidden');assert page.locator('[data-cat="3"] summary').inner_text().find('Inactiva')>=0
 assert page.locator('#adminReportExcel').count()==1 and page.locator('#adminReportCsv').count()==0
 assert not errors,errors
 print('PASS: panel agrupado, búsqueda, alta de categoría y especialidad, desactivación y control Excel (API simulada).')
 browser.close()

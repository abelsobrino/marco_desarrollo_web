from pathlib import Path
from playwright.sync_api import sync_playwright
import json, os
root=Path(__file__).resolve().parents[1]/'src/main/resources/static'
# Offline component test: assemble actual HTML fragments, real CSS/JS, fixture catalogue.
read=lambda p:(root/p).read_text()
from bs4 import BeautifulSoup
soup=BeautifulSoup(read('index.html'),'html.parser')
for t in soup.find_all(['script','link']):t.decompose()
soup.select_one('#vistasRoot').clear()
for v in ['explorar','publicar','perfil','actividad','detalle']:
 soup.select_one('#vistasRoot').append(BeautifulSoup(read('vistas/'+v+'.html'),'html.parser'))
for img in soup.find_all('img'):img.attrs.pop('src',None)
rows=[]
labels=['Reparaciones y mantenimiento','Limpieza y hogar','Belleza y cuidado personal','Eventos y gastronomía','Educación y clases particulares','Mascotas','Transporte y mudanzas','Tecnología y soporte']
icons=['fa-screwdriver-wrench','fa-broom','fa-scissors','fa-utensils','fa-book-open','fa-paw','fa-truck','fa-laptop']
subs=[['Electricidad','Gasfitería'],['Limpieza de casas'],['Barbería'],['Catering'],['Clases de inglés'],['Paseo de perros'],['Mudanzas'],['Soporte informático']]
for i,(c,icon,ss) in enumerate(zip(labels,icons,subs),1):
 rows.append(dict(id=i*10,categoria_id=i,es_general=True,activo=True,nombre=c+' (general)',categoria=c,icono=icon))
 for k,x in enumerate(ss,1):rows.append(dict(id=i*10+k,categoria_id=i,es_general=False,activo=True,nombre=x,categoria=c,icono=icon,especialidad=x))
job=dict(id='test-job',titulo='Instalación de luminarias y revisión de tomacorrientes',descripcion='Necesitamos instalar luminarias en la sala. '+('Se coordinará el horario y los materiales por chat. '*22)+'<script>alert(1)</script>',oficio_id=11,distrito_id=1,fecha='2026-12-01',pago=120,modalidad_pago='Por trabajo',estado='abierta',precio_negociable=True)
with sync_playwright() as p:
 browser=p.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH') or None,headless=True,args=['--no-sandbox']); page=browser.new_page(viewport={'width':1366,'height':900});errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
 page.set_content(str(soup))
 for name in ['vendor/bootstrap/bootstrap.min.css','css/base.css','css/layout.css','css/componentes.css','css/trabajos.css','css/responsive.css']:
  page.add_style_tag(content=read(name))
 page.add_script_tag(content=read('vendor/bootstrap/bootstrap.bundle.min.js'))
 # Stub only shared data and helpers not under test. Extract real esc/fillSelect.
 core=read('js/core.js');helpers=core[core.index('const $'):core.index('function distanciaKm')]+core[core.index('function nameOf('):]
 page.add_script_tag(content='let catalogs='+json.dumps({'oficios':rows,'distritos':[{'id':1,'nombre':'Ate'}]})+';let modalAction;'+helpers+'''\nfunction distanciaAlDestino(){return null} function run(fn){return fn()} function notice(msg){throw Error(msg)} function onSubmit(){}''')
 page.add_script_tag(content=read('js/categorias.js'))
 jobs=read('js/trabajos.js');page.add_script_tag(content=jobs[jobs.index('function etiquetaEstado'):jobs.index('async function search(')])
 page.add_script_tag(content='function search(){return Promise.resolve()};function errorText(e){return e.message};'+read('js/modal.js'))
 page.evaluate('setupCategories()')
 assert page.locator('#categoryTiles button').count()==8
 page.locator('#categoryTiles button').first.click();assert page.locator('#filtros [name=categoria]').input_value()=='1'
 assert page.locator('#filtros [name=oficio] option').count()==3
 for c,expected in [(1,'10'),(8,'80')]:
  page.evaluate('''c=>{let el=document.querySelector('#publicacionForm [name=categoria]');el.value=String(c);el.onchange()}''',c)
  assert page.locator('#publicacionForm [name=oficio_id]').input_value()==expected
 page.evaluate('''p=>{document.querySelector('#resultados').innerHTML=jobCard(p,'<button class="primary">Enviar propuesta</button>');}''',job)
 assert 'Necesitamos instalar' not in page.locator('.job-card').inner_text()
 page.locator('[data-job-preview]').click();page.wait_for_selector('#jobPreviewDialog.show',timeout=3000)
 assert 'Necesitamos instalar' in page.locator('#jobPreviewBody').inner_text()
 assert '<script>alert(1)</script>' in page.locator('#jobPreviewBody').inner_text()
 assert page.locator('#jobPreviewBody script').count()==0
 page.locator('#jobPreviewDialog .btn-close').click();page.wait_for_selector('#jobPreviewDialog',state='hidden',timeout=3000);page.wait_for_timeout(350)
 assert page.evaluate('document.activeElement.hasAttribute("data-job-preview")')
 page.set_viewport_size({'width':390,'height':844});page.wait_for_timeout(100)
 assert page.evaluate('document.documentElement.scrollWidth <= innerWidth')
 page.locator('[data-job-preview]').click();page.wait_for_selector('#jobPreviewDialog.show',timeout=3000)
 assert page.locator('#jobPreviewDialog .btn-close').is_visible()
 page.wait_for_timeout(450);page.keyboard.press('Escape');page.wait_for_selector('#jobPreviewDialog',state='hidden',timeout=3000)
 assert not errors,errors
 print('PASS: prueba aislada de componentes en Chromium, catálogo simulado, ocho categorías, selección dependiente, categoría general, tarjeta resumida, modal Bootstrap, texto HTML escapado, recuperación de foco, Escape y ancho móvil 390px.')
 browser.close()

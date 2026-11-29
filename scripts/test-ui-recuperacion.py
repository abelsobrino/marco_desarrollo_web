from pathlib import Path
from playwright.sync_api import sync_playwright
import os
root=Path(__file__).resolve().parents[1]/'src/main/resources/static'
read=lambda p:(root/p).read_text()
with sync_playwright() as pw:
 browser=pw.chromium.launch(executable_path=os.getenv('CHROMIUM_PATH') or None,headless=True,args=['--no-sandbox'])
 page=browser.new_page(viewport={'width':1536,'height':900})
 page.set_content('<body class="recovery-session"><header><nav>Mi perfil</nav></header><main class="container">'+read('vistas/acceso.html')+read('vistas/recuperacion.html')+'</main></body>')
 for file in ['vendor/bootstrap/bootstrap.min.css','css/base.css','css/layout.css','css/componentes.css','css/acceso.css','css/responsive.css']:
  page.add_style_tag(content=read(file))
 page.evaluate("document.querySelector('#acceso').hidden=false")
 login=page.locator('#acceso .auth-card').bounding_box()['width']
 page.evaluate("document.querySelector('#acceso').hidden=true;document.querySelector('#recuperacion').hidden=false")
 recovery=page.locator('#recuperacion .auth-card').bounding_box()['width']
 assert abs(login-recovery)<1 and recovery<=480,(login,recovery)
 assert not page.locator('header nav').is_visible()
 page.set_viewport_size({'width':390,'height':844})
 assert page.locator('#recuperacion .auth-card').bounding_box()['width']<=390
 assert page.evaluate('document.documentElement.scrollWidth<=innerWidth')
 assert page.locator('#nuevaPassword button.primary').is_visible()
 print(f'PASS: login y recuperación de {recovery:.0f}px, navegación privada oculta y sin desbordamiento móvil.')
 browser.close()

from pathlib import Path
from playwright.sync_api import sync_playwright
import os
root=Path(__file__).resolve().parents[1]/'src/main/resources/static'
read=lambda p:(root/p).read_text()
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH') or None,headless=True,args=['--no-sandbox'])
    page=browser.new_page();errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
    page.set_content('<!doctype html><html><body>'+''.join(read('vistas/'+v+'.html') for v in ['publicar','admin','admin-otp','verificacion','codigo-recuperacion'])+'</body></html>')
    page.evaluate("Object.defineProperty(window,'sessionStorage',{value:{_data:{},setItem(k,v){this._data[k]=v},getItem(k){return this._data[k]??null},removeItem(k){delete this._data[k]}}})")
    page.add_style_tag(content=read('css/base.css'));page.add_style_tag(content=read('css/acceso.css'))
    page.add_script_tag(content='''const $=s=>document.querySelector(s);let activeView='publicar',mode='trabajadores',appRole='CLIENTE',user={id:'u',email:'admin@example.test'},recoverySession=false,pendingAdminChallenge=null,pendingVerificationEmail='demo@example.test',pendingRecoveryEmail='demo@example.test';let now=Date.now();Date.now=()=>now;let calls=[];let notice=()=>{};let stopNotifications=()=>{};const db={auth:{signOut:async()=>{user=null}}};async function view(v){activeView=v;document.querySelectorAll('.view').forEach(e=>e.hidden=e.id!==v)};async function run(f){await f()};async function apiRequest(path,options){calls.push(path);if(path.includes('/permisos/'))return {permit:'permit-'+calls.length,expires_in:300};if(path.endsWith('/status'))return {remaining_seconds:900};if(path.endsWith('/renew')||path.endsWith('/resend'))return {challenge_id:'challenge-'+calls.length,expires_in:300,resend_in:120};return {ok:true};}''')
    page.add_script_tag(content=read('js/security-time.js'))
    page.evaluate("async()=>{await view('publicar');await obtainPermit('publicar')}")
    assert page.locator('#publishPermitClock').inner_text()=='05:00'
    page.locator('#publicacionForm [name=titulo]').fill('Trabajo de prueba')
    page.evaluate('now+=300001;updateSecurityClocks()')
    assert page.locator('#botonPublicar').is_disabled() and page.locator('#renewPublishPermit').is_visible()
    page.locator('#renewPublishPermit').click()
    assert page.locator('#publishPermitClock').inner_text()=='05:00' and page.locator('#botonPublicar').is_enabled()
    assert page.locator('#publicacionForm [name=titulo]').input_value()=='Trabajo de prueba'
    page.evaluate("async()=>{await view('verificacion');rememberOtp('registro',pendingVerificationEmail);updateSecurityClocks()}")
    assert page.locator('#registroOtpClock').inner_text()=='05:00' and page.locator('#reenviarCodigoRegistro').is_disabled()
    page.evaluate('now+=120001;updateSecurityClocks()')
    assert page.locator('#reenviarCodigoRegistro').is_enabled() and page.locator('#verificarRegistro button').is_enabled()
    page.evaluate('now+=180000;updateSecurityClocks()')
    assert page.locator('#verificarRegistro button').is_disabled()
    page.evaluate("async()=>{appRole='ADMIN';await view('admin');await startAdminClock();now+=900001;updateSecurityClocks()}")
    assert page.locator('#admin').is_hidden() and page.locator('#adminOtp').is_visible()
    assert page.locator('#adminOtpRenew').is_visible()
    page.locator('#adminOtpRenew').click();assert page.locator('#adminOtpClock').inner_text()=='05:00'
    assert page.locator('#adminOtpResend').is_disabled()
    page.evaluate('now+=120001;updateSecurityClocks()');page.locator('#adminOtpResend').click()
    assert page.locator('#adminOtpClock').inner_text()=='05:00' and page.locator('#adminOtpResend').is_disabled()
    assert not errors, errors
    print('PASS: publicación 5 min, renovación sin perder título, OTP 5/2 min, bloqueo administrativo 15 min y solicitud/reenvío (API simulada, reloj acelerado).')
    browser.close()

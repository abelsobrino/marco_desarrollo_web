from pathlib import Path
from playwright.sync_api import sync_playwright
import os,json
root=Path(__file__).resolve().parents[1]/'src/main/resources/static'
read=lambda f:(root/f).read_text()
# Isolated actual navigation/start/session scripts; simulated authentication and API.
fixture='''
const $=s=>document.querySelector(s);let db,user,profile,appRole=null,mode='trabajadores',activeView='explorar',conversation,chatTimer,inboxPeer,searchGeneration=0;
let pendingAdminChallenge=null,pendingRecoveryEmail='',pendingVerificationEmail='',recoverySession=false,adminLocked=false,lastHumanActivity=Date.now(),userSkills=[],perfilPublicoConsultado=null,perfilPublicoOrigen='explorar';
let catalogs={oficios:[],distritos:[]};const permitState=new Map();
const notice=()=>{},errorText=e=>e.message,run=async f=>{try{await f()}catch(e){window.testError=e.message;console.error(e)}};
const checked=async p=>(await p).data;const installSpringRpc=()=>{},apiEnabled=()=>true,setupCategories=()=>{},fillSelect=()=>{},clearSecurityTime=()=>{};
const search=async()=>{},loadProfile=async()=>{},loadPanel=async()=>{},loadAgenda=async()=>{},refreshInbox=async()=>{},loadMessages=async()=>{},refreshNotifications=async()=>{},loadAdmin=async()=>{},updatePublishLabels=()=>{},updateSecurityClocks=()=>{};
const permitScope=()=> 'publicar',obtainPermit=async()=>{};const loadSessionProfile=async()=>{},initialMode=()=> 'contratar';
async function chooseMode(m,n=true){mode=m==='trabajar'?'trabajos':'trabajadores';if(n)await view('explorar')}
async function openWorkerProfile(id){perfilPublicoConsultado=id;await view('perfilPublico')}
async function loadDetail(id){detailRouteId=id;await view('detalle')}
async function openConversation(id){conversation=id;await view('chat')}
function selectAdminTab(t){adminRouteTab=t}
async function verifySpringSession(){appRole=JSON.parse(sessionStorage.getItem('fixture-role')||'"CLIENTE"');tabRememberRole(appRole)}
async function apiRequest(path){if(path==='/api/sesion/restaurar'){sessionStorage.setItem('restore-checked','yes');if(sessionStorage.getItem('server-deny'))throw Error('expired');return {ok:true};}return [{id:1,nombre:'Prueba',categoria_id:1}]}
window.CHAMBACERCA_CONFIG={supabaseUrl:'https://example.supabase.co',supabaseKey:'fixture'};
window.supabase={createClient(u,k,opts){const s=opts.auth.storage;const key=opts.auth.storageKey;let cb;return {auth:{onAuthStateChange(f){cb=f;f('INITIAL_SESSION',JSON.parse(s.getItem(key)||'null'))},async getSession(){return {data:{session:JSON.parse(s.getItem(key)||'null')}}},async signOut(){s.removeItem(key);cb?.('SIGNED_OUT',null);return {data:{}}}}}}};
'''
ids=['explorar','acceso','perfil','panel','perfilPublico','detalle','bandeja','chat','publicar','admin','adminOtp','recuperacion']
fixture="Object.defineProperty(window,'sessionStorage',{value:{data:new Map(),getItem(k){return this.data.get(k)??null},setItem(k,v){this.data.set(k,v)},removeItem(k){this.data.delete(k)}}});"+fixture
html='<!doctype html><html><body>'+''.join(f'<section class="view" id="{id}" hidden>{id}</section>' for id in ids)+'<div id="mensajes"></div><script>'+fixture+'</script><script>'+read('js/sesion-pestana.js')+'</script><script>'+read('js/navegacion.js')+'</script><script>syncUser=()=>{};</script><script>'+read('js/app.js')+'</script></body></html>'
with sync_playwright() as p:
 browser=p.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH') or None,headless=True,args=['--no-sandbox']); page=browser.new_page();errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
 page.set_content(html);page.wait_for_selector('#explorar',state='visible')
 page.evaluate('''async()=>{const n=Date.now();sessionStorage.setItem('sb-example-auth-token',JSON.stringify({user:{id:'u'}}));tabSessionWrite({userId:'u',started:n,lastActivity:n,role:'CLIENTE'});await start()}''')
 page.wait_for_function("appRole==='CLIENTE' && activeView==='explorar'")
 assert page.evaluate("sessionStorage.getItem('restore-checked')")=='yes'
 page.evaluate("async()=>{await view('perfil');await view('panel');await openWorkerProfile('worker-a');await openConversation('thread-a')}")
 page.evaluate('history.back()');page.wait_for_function("activeView==='perfilPublico' && perfilPublicoConsultado==='worker-a'")
 page.evaluate('history.back()');page.wait_for_function("activeView==='panel'")
 page.evaluate('history.forward()');page.wait_for_function("activeView==='perfilPublico'")
 page.evaluate('async()=>{user=null;appRole=null;await start()}');page.wait_for_function("appRole==='CLIENTE' && activeView==='perfilPublico' && perfilPublicoConsultado==='worker-a'")
 assert page.evaluate("user.id")=='u'
 page.evaluate("async()=>{const m=tabSessionRead();tabSessionWrite({...m,started:Date.now()-1800001,lastActivity:Date.now()});user=null;appRole=null;await start()}")
 page.wait_for_function("!user && activeView==='acceso'")
 assert page.evaluate("sessionStorage.getItem('sb-example-auth-token')") is None
 page.evaluate('''async()=>{const n=Date.now();sessionStorage.setItem('sb-example-auth-token',JSON.stringify({user:{id:'u'}}));tabSessionWrite({userId:'u',started:n,lastActivity:n,role:'CLIENTE'});sessionStorage.setItem('server-deny','1');await start()}''')
 page.wait_for_function("!user && activeView==='acceso'")
 assert not errors,errors
 assert not page.evaluate('window.testError')
 print('PASS: atrás/adelante real en Chromium; simulación de reinicio, expiración a 30 min y rechazo por API simulada.')
 browser.close()

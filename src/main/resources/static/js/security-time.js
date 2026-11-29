"use strict";

const permitState = new Map();
let adminDeadline=0, adminLocked=false, adminLockBusy=false, lastHumanActivity=Date.now();
const timeText=ms=>{const s=Math.max(0,Math.ceil(ms/1000));return `${String(Math.floor(s/60)).padStart(2,'0')}:${String(s%60).padStart(2,'0')}`;};
function showClock(el,ms){if(!el)return;el.textContent=timeText(ms);el.dataset.level=ms<=0?'expired':ms<=60000?'warning':'active';}
function rememberOtp(kind, email){sessionStorage.setItem('chamba_otp_'+kind,JSON.stringify({email,sent:Date.now()}));}
function otpSent(kind,email){try{const x=JSON.parse(sessionStorage.getItem('chamba_otp_'+kind)||'null');return x?.email===email?Number(x.sent)||0:0;}catch{return 0;}}
function clearOtp(kind){sessionStorage.removeItem('chamba_otp_'+kind);}
function checkOtp(kind,email){const sent=otpSent(kind,email);if(!sent||Date.now()>=sent+300000)throw new Error('Código vencido. Solicita un nuevo código.');}
function checkResend(kind,email){const sent=otpSent(kind,email);if(sent&&Date.now()<sent+120000)throw new Error('Espera '+timeText(sent+120000-Date.now())+' para reenviar.');}
function otpRender(kind,email,formId,resendId,clockId,sentOverride){
 const sent=sentOverride??otpSent(kind,email), now=Date.now();
 const valid=sent+300000-now, wait=sent+120000-now;
 showClock(document.getElementById(clockId),valid);
 const b=document.getElementById(resendId), submit=document.querySelector(`#${formId} button[type=submit],#${formId} button.primary`);
 if(b&&!b.dataset.busy){b.disabled=!email||wait>0;b.textContent=wait>0?'Reenviar código en '+timeText(wait):'Reenviar código';}
 if(submit&&!submit.dataset.busy)submit.disabled=valid<=0;
}
function permitScope(){return mode==='trabajos'?'ayudante':'publicar';}
async function obtainPermit(scope){
 const result=await apiRequest('/api/permisos/'+scope,{method:'POST',body:{}});
 permitState.set(scope,{id:result.permit,deadline:Date.now()+Number(result.expires_in)*1000});
 updateSecurityClocks();
}
function permitHeader(scope){const p=permitState.get(scope);if(!p||p.deadline<=Date.now())throw new Error('Permiso vencido. Renueva los 5 minutos sin perder tus datos.');return p.id;}
function clearPermit(scope){permitState.delete(scope);updateSecurityClocks();}
function renderPermit(scope,clock,renew,submit){
 const left=(permitState.get(scope)?.deadline||0)-Date.now();showClock(clock,left);
 if(renew&&!renew.dataset.busy){renew.hidden=left>0;renew.disabled=false;}
 if(submit&&!submit.dataset.busy)submit.disabled=left<=0;
}
async function startAdminClock(){const data=await apiRequest('/api/auth/admin/status');adminDeadline=Date.now()+Number(data.remaining_seconds)*1000;adminLocked=false;if(Number(data.remaining_seconds)<=0){await lockAdmin();return;}updateSecurityClocks();}
async function lockAdmin(){
 if(adminLockBusy||adminLocked||appRole!=='ADMIN'||!user)return;
 adminLockBusy=true;adminLocked=true;adminDeadline=0;
 try {
  for(const d of document.querySelectorAll('dialog[open]'))d.close();
  document.querySelectorAll('.modal.show').forEach(d=>window.bootstrap?.Modal.getInstance(d)?.hide());
  stopNotifications();pendingAdminChallenge=null;$('#adminOtpEmail').textContent=user.email||'';
  $('#adminOtpRenew').hidden=false;$('#validarAdminOtp').hidden=true;$('#adminOtpResend').hidden=true;$('#adminOtpTime').hidden=true;
  $('#adminOtpHeading').textContent='Renueva tu acceso administrativo';
  await view('adminOtp');
  notice('Terminó el acceso de 15 minutos. Verifica otro código para continuar.',true);
 }finally{adminLockBusy=false;}
}
function setAdminChallenge(data,email){
 const sent=Date.now();pendingAdminChallenge={id:data.challenge_id,email,expiresAt:sent+Number(data.expires_in||300)*1000,sent};
 $('#adminOtpEmail').textContent=email;$('#adminOtpRenew').hidden=true;$('#validarAdminOtp').hidden=false;$('#adminOtpResend').hidden=false;$('#adminOtpTime').hidden=false;
 $('#adminOtpHeading').textContent='Confirma tu acceso';$('#validarAdminOtp').reset();updateSecurityClocks();
}
function clearSecurityTime(){permitState.clear();adminDeadline=0;adminLocked=false;lastHumanActivity=Date.now();lastHeartbeat=0;}
let idleClosing=false, heartbeatBusy=false, lastHeartbeat=0;
async function sendActivity(){
 if(!user||recoverySession||!appRole||heartbeatBusy||lastHumanActivity<=lastHeartbeat||Date.now()-lastHumanActivity>=1800000)return;
 heartbeatBusy=true;const sentActivity=lastHumanActivity;
 try{await apiRequest('/api/sesion/actividad',{method:'POST',body:{}});lastHeartbeat=sentActivity;}
 catch(e){if(e.status===401)await db.auth.signOut({scope:'local'});}
 finally{heartbeatBusy=false;}
}
setInterval(()=>void sendActivity(),30000);
async function enforceIdle(){if(!user||idleClosing||Date.now()-lastHumanActivity<1800000)return;idleClosing=true;try{await db.auth.signOut({scope:'local'});}finally{clearSecurityTime();idleClosing=false;notice('Sesión cerrada por 30 minutos de inactividad.',true);}}
for(const event of ['pointerdown','keydown','touchstart','scroll'])document.addEventListener(event,()=>{if(!user)return;if(Date.now()-lastHumanActivity>=1800000){void enforceIdle();return;}lastHumanActivity=Date.now();if(typeof tabRememberActivity==='function')tabRememberActivity(lastHumanActivity);},{passive:true});
function updateSecurityClocks(){
 if(activeView==='publicar')renderPermit(permitScope(),$('#publishPermitClock'),$('#renewPublishPermit'),$('#botonPublicar'));
 if($('#formDialog')?.open&&$('#editPermitClock'))renderPermit('editar',$('#editPermitClock'),$('#renewEditPermit'),$('#accionForm button.primary'));
 if(activeView==='verificacion')otpRender('registro',pendingVerificationEmail,'verificarRegistro','reenviarCodigoRegistro','registroOtpClock');
 if(activeView==='codigoRecuperacion')otpRender('recuperacion',pendingRecoveryEmail,'verificarRecuperacion','reenviarRecuperacion','recoveryOtpClock');
 if(activeView==='adminOtp'&&pendingAdminChallenge)otpRender('admin',pendingAdminChallenge.email,'validarAdminOtp','adminOtpResend','adminOtpClock',pendingAdminChallenge.sent);
 if(appRole==='ADMIN'&&adminDeadline){showClock($('#adminSessionClock'),adminDeadline-Date.now());if(Date.now()>=adminDeadline)void lockAdmin();}
 if(user&&Date.now()-lastHumanActivity>=1800000)void enforceIdle();
}
setInterval(updateSecurityClocks,300);
document.addEventListener('visibilitychange',updateSecurityClocks);
$('#renewPublishPermit').onclick=()=>run(()=>obtainPermit(permitScope()),$('#renewPublishPermit'));
$('#adminOtpRenew').onclick=()=>run(async()=>{const data=await apiRequest('/api/auth/admin/renew',{method:'POST',body:{}});setAdminChallenge(data,user.email||'');notice('Código enviado. Revisa tu correo.');},$('#adminOtpRenew'));
$('#adminOtpResend').onclick=()=>run(async()=>{if(!pendingAdminChallenge||Date.now()<pendingAdminChallenge.sent+120000)throw new Error('Espera dos minutos.');const data=await apiRequest('/api/auth/admin/resend',{method:'POST',body:{challenge_id:pendingAdminChallenge.id}});setAdminChallenge(data,pendingAdminChallenge.email);notice('Nuevo código enviado.');},$('#adminOtpResend'));

"use strict";
const passwordPolicy = (value) => ({
  length: value.length >= 12 && value.length <= 72,
  upper: /[A-ZÁÉÍÓÚÑ]/.test(value),
  lower: /[a-záéíóúñ]/.test(value),
  number: /[0-9]/.test(value),
  symbol: /[^\p{L}\p{N}\s]/u.test(value),
});
function assertPassword(password, confirm) {
  if (!Object.values(passwordPolicy(password)).every(Boolean))
    throw new Error("La contraseña debe tener entre 12 y 72 caracteres, mayúscula, minúscula, número y símbolo.");
  if (/chambacerca|contraseña|password|123456|qwerty|abcdef/i.test(password))
    throw new Error('Evita palabras y secuencias fáciles de adivinar.');
  if (password !== confirm) throw new Error("Las contraseñas no coinciden.");
}
function updatePasswordFeedback(input) {
  const rules = document.querySelector(`[data-password-rules="${input.id}"]`);
  if (rules) {
    const result = passwordPolicy(input.value);
    rules.querySelectorAll("[data-rule]").forEach((item) => {
      const accepted = result[item.dataset.rule];
      item.classList.toggle("fulfilled", accepted);
      item.textContent = `${accepted ? "✓" : "○"} ${item.textContent.slice(2)}`;
    });
  }
  document.querySelectorAll("[data-password-match]").forEach((output) => {
    const confirmation = document.getElementById(output.dataset.passwordMatch);
    const original = confirmation?.form?.querySelector('input[name="password"]');
    if (!original) return;
    const match = !!confirmation.value && confirmation.value === original.value;
    output.textContent = !confirmation.value ? "" : match ? "✓ Las contraseñas coinciden" : "Las contraseñas no coinciden";
    output.classList.toggle("fulfilled", match);
    output.classList.toggle("invalid", !!confirmation.value && !match);
    confirmation.setCustomValidity(confirmation.value && !match ? "Las contraseñas no coinciden" : "");
  });
}
document.querySelectorAll("[data-password-toggle]").forEach((button) => {
  button.addEventListener("click", () => {
    const input = document.getElementById(button.dataset.passwordToggle);
    if (!input) return;
    input.type = input.type === "password" ? "text" : "password";
    button.innerHTML = input.type === "password" ? '<i class="fa-solid fa-eye" aria-hidden="true"></i>' : '<i class="fa-solid fa-eye-slash" aria-hidden="true"></i>';
    button.setAttribute("aria-label", input.type === "password" ? "Mostrar contraseña" : "Ocultar contraseña");
    button.setAttribute("aria-pressed", String(input.type === "text"));
  });
});
document.querySelectorAll('#registro input[type="password"], #nuevaPassword input[type="password"]').forEach((input) => {
  input.addEventListener("input", () => updatePasswordFeedback(input));
});
$("#togglePassword").addEventListener("click", () => {
  const input = $("#loginPassword");
  const show = input.type === "password";
  input.type = show ? "text" : "password";
  $("#togglePassword").innerHTML = show ? '<i class="fa-solid fa-eye-slash" aria-hidden="true"></i>' : '<i class="fa-solid fa-eye" aria-hidden="true"></i>';
  $("#togglePassword").setAttribute("aria-label", show ? "Ocultar contraseña" : "Mostrar contraseña");
  $("#togglePassword").setAttribute("aria-pressed", String(show));
});
onSubmit("#login", async (f, form) => {
  requireDB();
  const tokens=await apiRequest('/api/auth/login',{method:'POST',body:{
    email:String(f.get('email')).trim(),password:String(f.get('password'))
  }});
  if (tokens.requires_admin_otp) {

    const previous=(await db.auth.getSession()).data.session;
    if (previous) await checked(db.auth.signOut());
    user=null;appRole=null;syncUser();
    setAdminChallenge(tokens,String(f.get('email')).trim().toLowerCase());
    form.reset();
    await view('adminOtp');
    notice('Revisa tu correo e introduce el código de seis dígitos para acceder como administrador.');
    return;
  }
  const session=await checked(db.auth.setSession({access_token:tokens.access_token,refresh_token:tokens.refresh_token}));
  user=session.user;
  clearAdminChallenge();
  await verifySpringSession();
  syncUser();
  form.reset();
  notice('¡Bienvenido!');
  if(appRole==='ADMIN')await view('admin',{historyMode:'replace'});
  else {
    await loadSessionProfile();
    await chooseMode(initialMode());
  }
});
onSubmit("#registro", async (f, form) => {
  requireDB();
  const dni = String(f.get("dni") || "").trim();
  const nombre = String(f.get("nombre") || "").trim();
  const fecha = String(f.get("fecha_nacimiento") || "");
  const password = String(f.get("password") || "");
  assertPassword(password, String(f.get("confirmar_password") || ""));
  const rol=String(f.get('rol')||'');
  if(!['CLIENTE','TRABAJADOR'].includes(rol))throw new Error('Elige si te registrarás como cliente o trabajador.');
  if (!dniValidated || dniValidated.dni !== dni || dniValidated.nombre !== nombre) throw new Error("Primero consulta el DNI.");
  if (!f.has("acepto")) throw new Error("Acepta los términos y condiciones.");
  const registroBody = { accion: "registrar", dni, fecha_nacimiento: fecha,
    email: String(f.get("email") || "").trim(), password, acepto: true, rol };
  const {data,error} = {data:await apiRequest('/api/registro-dni',{method:'POST',body:registroBody}),error:null};
  if (error || data?.error || !data?.ok) throw new Error(data?.error || "No se pudo completar el registro.");
  dniValidated = null;
  pendingVerificationEmail=String(f.get('email')||'').trim().toLowerCase();
  sessionStorage.setItem('chamba_pending_email',pendingVerificationEmail);
  rememberOtp('registro',pendingVerificationEmail);
  form.reset();
  $('#correoVerificacion').textContent=pendingVerificationEmail;
  await view('verificacion');
  notice('Escribe el código de seis dígitos que enviamos a tu correo.');
});
$("#salirDesdePerfil").addEventListener("click", () => $("#salir").click());
$("#salir").addEventListener("click", () =>
  run(async () => {
    requireDB();
    beginSessionLogout();
    clearInterval(chatTimer);chatTimer=null;clearInterval(inboxTimer);inboxTimer=null;stopNotifications();
    try{await checked(db.auth.signOut());}catch(error){endSessionLogout();syncUser();if(user)startNotifications();throw error;}
    user = null;
    appRole=null;
    clearAdminChallenge();clearSecurityTime();
    document.body.classList.remove('admin-session');
    profile = null;
    conversation = null;
    syncUser();
    endSessionLogout();
    $("#mensajes").replaceChildren();
    $("#misPublicaciones").replaceChildren();
    $("#misPostulaciones").replaceChildren();
    await view("acceso",{historyMode:"replace"});
    notice("Sesión cerrada.");
  }),
);
async function sendRecoveryOtp(email){
  checkResend('recuperacion',email);
  await checked(db.auth.resetPasswordForEmail(email));
  rememberOtp('recuperacion',email);
  pendingRecoveryEmail=email;
  sessionStorage.setItem('chamba_recovery_email',email);
  $('#correoRecuperacion').textContent=email;
  await view('codigoRecuperacion');
  notice('Si el correo existe, recibirás un código de seis dígitos.');
}
$('#recuperar').addEventListener('click',()=>run(async()=>{
  const field=$('#login [name=email]');
  if(!field.value||!field.reportValidity())throw new Error('Escribe tu correo para recuperar el acceso.');
  await sendRecoveryOtp(field.value.trim().toLowerCase());
}));
onSubmit('#verificarRegistro',async(f,form)=>{
  if(!pendingVerificationEmail)throw new Error('Vuelve a iniciar tu registro.');
  checkOtp('registro',pendingVerificationEmail);
  const result=await checked(db.auth.verifyOtp({email:pendingVerificationEmail,token:String(f.get('codigo')).trim(),type:'email'}));
  user=result.user;
  pendingVerificationEmail='';sessionStorage.removeItem('chamba_pending_email');clearOtp('registro');
  form.reset();
  await verifySpringSession();syncUser();
  if(appRole==='ADMIN')await view('admin',{historyMode:'replace'});
  else {await loadSessionProfile();await chooseMode(initialMode());}
  notice('Correo confirmado. Cuenta activa.');
});
$('#reenviarCodigoRegistro').onclick=()=>run(async()=>{
  if(!pendingVerificationEmail)throw new Error('Primero regístrate.');
  checkResend('registro',pendingVerificationEmail);
  await checked(db.auth.resend({type:'signup',email:pendingVerificationEmail}));
  rememberOtp('registro',pendingVerificationEmail);
  notice('Código reenviado. Revisa tu bandeja de entrada.');
},$('#reenviarCodigoRegistro'));
onSubmit('#verificarRecuperacion',async(f,form)=>{
  if(!pendingRecoveryEmail)throw new Error('Primero solicita un código de recuperación.');
  checkOtp('recuperacion',pendingRecoveryEmail);
  const response=await apiRequest('/api/auth/desbloquear',{method:'POST',body:{
    email:pendingRecoveryEmail,codigo:String(f.get('codigo')).trim()
  }});
  recoverySession=true; appRole=null;
  let result;
  try { result=await checked(db.auth.setSession({access_token:response.access_token,refresh_token:response.refresh_token})); }
  catch (error) { recoverySession=false; syncUser(); throw error; }
  pendingRecoveryEmail='';sessionStorage.removeItem('chamba_recovery_email');clearOtp('recuperacion');
  user=result.user;form.reset();
  await view('recuperacion');
  notice('Identidad verificada. Establece una contraseña nueva.');
});
$('#reenviarRecuperacion').onclick=()=>run(async()=>{
  if(!pendingRecoveryEmail)throw new Error('Solicita primero el código.');
  await sendRecoveryOtp(pendingRecoveryEmail);
},$('#reenviarRecuperacion'));
onSubmit("#nuevaPassword", async (f, form) => {
  if (!user || !recoverySession) throw new Error("El enlace de recuperación no está activo o ha caducado. Solicita uno nuevo.");
  const password = String(f.get("password") || "");
  assertPassword(password, String(f.get("confirmar_password") || ""));
  await checked(db.auth.updateUser({ password }));
  form.reset();
  await checked(db.auth.signOut());
  recoverySession=false;
  notice("Contraseña actualizada. Inicia sesión con tu nueva contraseña.");
  user=null;appRole=null;syncUser();
  await view("acceso",{historyMode:"replace"});
});

$('#cancelarRecuperacion').onclick=()=>run(async()=>{
  if(user)await checked(db.auth.signOut());
  recoverySession=false;user=null;appRole=null;syncUser();
  $('#nuevaPassword').reset();await view('acceso',{historyMode:'replace'});
});

onSubmit('#validarAdminOtp', async (f, form) => {
  if (!pendingAdminChallenge || Date.now() >= pendingAdminChallenge.expiresAt) {
    throw new Error('El código ha caducado. Pulsa Reenviar código.');
  }
  const codigo=String(f.get('codigo')||'').trim();
  if (!/^\d{6}$/.test(codigo)) throw new Error('Escribe los seis dígitos que recibiste.');
  const tokens=await apiRequest('/api/auth/admin/verify',{method:'POST',body:{
    challenge_id:pendingAdminChallenge.id,codigo
  }});
  const session=await checked(db.auth.setSession({access_token:tokens.access_token,refresh_token:tokens.refresh_token}));
  user=session.user;
  await verifySpringSession();
  if (appRole !== 'ADMIN') {
    await checked(db.auth.signOut());
    user=null;appRole=null;syncUser();
    throw new Error('Esta cuenta no tiene permisos de administrador.');
  }
  clearAdminChallenge();
  form.reset();syncUser();
  await view('admin',{historyMode:'replace'});
  notice('Código confirmado. Acceso de administrador autorizado.');
});
$('#adminOtpCancelar').addEventListener('click',()=>run(async()=>{
  clearAdminChallenge();
  if(user)await checked(db.auth.signOut({scope:'local'}));
  clearSecurityTime();user=null;appRole=null;syncUser();
  await view('acceso',{historyMode:'replace'});
}));

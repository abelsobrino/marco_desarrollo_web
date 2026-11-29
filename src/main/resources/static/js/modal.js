"use strict";
function openForm(title, fields, action) {
  $("#accionTitulo").textContent = title;
  $("#accionCampos").innerHTML = fields;
  const preselected=$("#accionCampos [data-selected-trade]");
  if(preselected)configureCategory($("#accionForm"),preselected.dataset.selectedTrade);
  $("#dialogError").textContent = "";
  modalAction = action;
  $("#formDialog").showModal();
  if(title==='Editar publicación abierta'){
   clearPermit('editar');
   $('#accionCampos').insertAdjacentHTML('afterbegin','<div class="security-clock"><span>Permiso de edición <strong id="editPermitClock">00:00</strong></span><button type="button" id="renewEditPermit">Renovar 5 minutos</button></div>');
   $('#renewEditPermit').onclick=()=>run(()=>obtainPermit('editar'),$('#renewEditPermit'));
   updateSecurityClocks();void run(()=>obtainPermit('editar'));
  }
}
$("#cerrarDialog").onclick = () => $("#formDialog").close();
$("#accionForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  const button = e.submitter;
  button.disabled = true; button.dataset.busy="1";
  try {
    await modalAction(new FormData(e.target));
    $("#formDialog").close();
  } catch (error) {
    $("#dialogError").textContent = errorText(error);
  } finally {
    delete button.dataset.busy;button.disabled = false;if(typeof updateSecurityClocks==='function')updateSecurityClocks();
  }
});

// A single delegated listener works for cards rebuilt by search, activity or detail views.
document.addEventListener('click',event=>{
 const button=event.target.closest('[data-job-preview]');if(!button)return;
 const content=button.closest('.job-card')?.querySelector('template.job-preview-content');
 if(!content)return;
 const dialog=document.getElementById('jobPreviewDialog');
 document.getElementById('jobPreviewBody').replaceChildren(content.content.cloneNode(true));
 if(window.bootstrap?.Modal){
  dialog.addEventListener("hidden.bs.modal",()=>{if(button.isConnected)button.focus();},{once:true});
  bootstrap.Modal.getOrCreateInstance(dialog).show(button);
 }
 else {notice('No se pudo cargar la ventana de detalles. Revisa tu conexión.',true);}
});

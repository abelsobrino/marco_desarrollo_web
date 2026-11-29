"use strict";

const vistas = [
  "explorar",
  "acceso",
  "registro",
  "eleccion",
  "recuperacion",
  "perfil",
  "perfil-publico",
  "publicar",
  "actividad",
  "detalle",
  "bandeja",
  "chat",
  "notificaciones",
  "verificacion",
  "codigo-recuperacion",
  "admin-otp",
  "admin",
];

const scriptsAplicacion = [
  "js/core.js",
  "js/api.js",
  "js/categorias.js",
  "js/sesion-pestana.js",
  "js/security-time.js",
  "js/navegacion.js",
  "js/auth.js",
  "js/perfil.js",
  "js/contrataciones.js",
  "js/trabajos.js",
  "js/modal.js",
  "js/mensajes.js",
  "js/ubicacion-modo.js",
  "js/extra.js",
  "js/perfil-publico.js",
  "js/admin.js",
  "js/admin-reportes.js",
  "js/app.js",
];

async function cargarVista(nombre) {
  const respuesta = await fetch(`vistas/${nombre}.html?v=1.0.11-reputacion`);

  if (!respuesta.ok) {
    throw new Error(`No se pudo cargar vistas/${nombre}.html`);
  }

  return respuesta.text();
}

function cargarScript(src) {
  return new Promise((resolve, reject) => {
    const script = document.createElement("script");
    script.async = false;
    script.src = `${src}?v=1.0.11-reputacion`;
    script.onload = resolve;
    script.onerror = () => reject(new Error(`No se pudo cargar ${src}`));
    document.body.appendChild(script);
  });
}

async function iniciarInterfaz() {
  const root = document.querySelector("#vistasRoot");

  try {
    const contenido = await Promise.all(vistas.map(cargarVista));
    root.innerHTML = contenido.join("");

    await Promise.all(scriptsAplicacion.map(cargarScript));
  } catch (error) {
    root.innerHTML = `
      <article class="panel">
        <h1>No se pudo iniciar ChambaCerca</h1>
        <p id="loadFailure"></p>
        <p>Abre el proyecto con Live Server o desde un servidor web.</p>
      </article>
    `;
    root.querySelector("#loadFailure").textContent=error.message;
  }
}

iniciarInterfaz();

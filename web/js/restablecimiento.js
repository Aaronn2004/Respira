/* Formulario común para enlaces de alta y recuperación. */
(function (global) {
  'use strict';

  const icono = trazo => `<svg aria-hidden="true" focusable="false" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">${trazo}</svg>`;
  // Trazos de escudo, confirmación y aviso de los iconos de Respira (app.js).
  const iconos = {
    escudo: icono('<path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z"/>'),
    correcto: icono('<path d="M5 12l5 5 9-10"/>'),
    aviso: icono('<path d="M12 3l10 18H2zM12 10v5M12 18v.01"/>'),
    ojo: icono('<path d="M2 12s3.5-6 10-6 10 6 10 6-3.5 6-10 6-10-6-10-6Z"/><circle cx="12" cy="12" r="2.5"/>'),
    ojoCerrado: icono('<path d="m3 3 18 18M10.6 6.1 12 6c6.5 0 10 6 10 6a15 15 0 0 1-3 3.4M6.5 7.7A15 15 0 0 0 2 12s3.5 6 10 6c1.8 0 3.4-.5 4.7-1.2"/>'),
  };

  function campoClave(id, etiqueta, ayuda, descripcion) {
    return `<div class="field">
      <label for="${id}">${etiqueta}</label>
      <div class="acceso-clave">
        <input class="input" type="password" id="${id}" autocomplete="new-password" aria-describedby="${ayuda}" required>
        <button class="acceso-ver clave-ver" type="button" aria-controls="${id}" aria-label="Mostrar ${descripcion}">${iconos.ojo}</button>
      </div>
      ${id === 'clave-nueva' ? '<span class="hint" id="clave-ayuda"></span>' : ''}
      <span class="hint clave-error-campo" id="error-${id === 'clave-nueva' ? 'clave' : 'confirmacion'}"></span>
    </div>`;
  }

  const formHtml = `
    <p class="clave-demo hint" hidden>Demostración local · cuenta ficticia</p>
    <header class="contenido-cabecera">
      <span class="clave-insignia" aria-hidden="true">${iconos.escudo}</span>
      <h1 tabindex="-1"></h1><p class="clave-intro"></p>
    </header>
    <div class="card clave-tarjeta">
      <div class="clave-estado" role="status" tabindex="-1">
        <span class="clave-estado-icono" aria-hidden="true"></span><p class="clave-estado-texto"></p>
      </div>
      <div class="alert warn clave-error" role="alert" hidden>${iconos.aviso}<p></p></div>
      <button class="btn sec clave-reintentar" type="button" hidden>Reintentar</button>
      <form class="panel-formulario" novalidate autocomplete="off" hidden>
        ${campoClave('clave-nueva', 'Nueva contraseña', 'clave-ayuda error-clave', 'contraseña')}
        ${campoClave('clave-confirmar', 'Confirmar contraseña', 'error-confirmacion', 'confirmación de contraseña')}
        <button class="btn clave-guardar" type="submit">Guardar nueva contraseña</button>
        <p class="hint">Después de guardar, tendrás que volver a iniciar sesión.</p>
      </form>
      <div class="clave-salida">
        <a href="./" class="clave-volver">Volver a Respira</a>
        <a href="./#acceso" class="btn sec clave-acceso" hidden>Ir al acceso web</a>
      </div>
    </div>`;

  function leerFragmento(hash) {
    let flujo = null;
    let candidato = '';
    if (hash.startsWith('#clave/')) {
      flujo = 'alta';
      candidato = hash.slice(7);
    } else if (hash.startsWith('#token=')) {
      flujo = 'recuperacion';
      candidato = hash.slice(7);
    }
    return { flujo, token: /^[a-f0-9]{64}$/.test(candidato) ? candidato : null };
  }

  function capturarFragmento() {
    const enlace = leerFragmento(location.hash);
    if (location.hash) history.replaceState(null, '', location.pathname);
    return enlace;
  }

  function endpoint(url, flujo, token) {
    const base = typeof url === 'string' ? url.trim().replace(/\/+$/, '') : '';
    const raiz = flujo === 'alta' ? '/enlaces' : '/recuperaciones';
    return async (accion, datos, signal) => {
      if (!base || /TU_DOMINIO|pon_aqui/i.test(base)) throw { codigo: 503 };
      const limite = AbortSignal.timeout(15000);
      let respuesta;
      try {
        respuesta = await fetch(base + raiz + '/' + accion, {
          method: 'POST',
          headers: { Accept: 'application/json', 'Content-Type': 'application/json' },
          body: JSON.stringify({ ...datos, token }),
          cache: 'no-store', credentials: 'omit', referrerPolicy: 'no-referrer', redirect: 'error',
          signal: AbortSignal.any([signal, limite]),
        });
      } catch {
        throw { codigo: 0 };
      }
      const json = await respuesta.json().catch(() => null);
      if (!respuesta.ok) throw { codigo: respuesta.status, campos: json?.errores, campo: json?.campo, mensaje: json?.error };
      const esperado = accion === 'validar' ? 'valido' : 'ok';
      if (json?.[esperado] !== true) throw { codigo: 500 };
    };
  }

  function erroresLocales(clave, confirmacion, alta) {
    const errores = {};
    if (!clave) errores.clave = 'Escribe una contraseña.';
    else if (new TextEncoder().encode(clave).length > 72 || clave.includes('\0')) errores.clave = 'La contraseña supera el tamaño admitido o contiene un carácter no válido.';
    else if ([...clave].length < (alta ? 10 : 8)) errores.clave = `Usa al menos ${alta ? 10 : 8} caracteres.`;
    else if (alta && (!/[a-z]/i.test(clave) || !/[0-9]/.test(clave))) errores.clave = 'Incluye letras y números.';
    if (!confirmacion) errores.confirmacion = 'Confirma la nueva contraseña.';
    else if (clave !== confirmacion) errores.confirmacion = 'Las contraseñas no coinciden.';
    return errores;
  }

  function montar(contenedor, { flujo, token, url, demo } = {}) {
    const alta = flujo === 'alta';
    let peticion = demo || (token ? endpoint(url, flujo, token) : null);
    const control = new AbortController();
    let estado = 'inicio';
    contenedor.innerHTML = formHtml;
    const buscar = selector => contenedor.querySelector(selector);
    const titulo = buscar('h1');
    const tituloFlujo = alta ? 'Cambiar contraseña' : 'Restablecer contraseña';
    const intro = buscar('.clave-intro');
    const insignia = buscar('.clave-insignia');
    const estadoTexto = buscar('.clave-estado');
    const estadoIcono = buscar('.clave-estado-icono');
    const textoEstado = buscar('.clave-estado-texto');
    const aviso = buscar('.clave-error');
    const textoAviso = aviso.querySelector('p');
    const form = buscar('form');
    const guardar = buscar('.clave-guardar');
    const reintentar = buscar('.clave-reintentar');
    const volver = buscar('.clave-volver');
    const acceso = buscar('.clave-acceso');
    const campos = { clave: buscar('#clave-nueva'), confirmacion: buscar('#clave-confirmar') };
    const visibilidad = [
      { campo: campos.clave, boton: buscar('[aria-controls="clave-nueva"]'), nombre: 'contraseña' },
      { campo: campos.confirmacion, boton: buscar('[aria-controls="clave-confirmar"]'), nombre: 'confirmación de contraseña' },
    ];
    intro.textContent = alta
      ? 'Elige una nueva contraseña para tu cuenta de trabajador municipal.'
      : 'Elige una nueva contraseña para recuperar el acceso a tu cuenta de Respira.';
    buscar('.clave-demo').hidden = !demo;
    buscar('#clave-ayuda').textContent = alta
      ? 'Usa al menos 10 caracteres, con letras y números, sin el nombre de usuario de tu correo.'
      : 'Usa al menos 8 caracteres. Según tu cuenta, es posible que también necesites 10 o más caracteres, letras y números y evitar el nombre de usuario de tu correo.';

    function mostrar(nuevo, mensaje = '') {
      estado = nuevo;
      contenedor.dataset.estado = nuevo;
      const exito = nuevo === 'exito';
      titulo.textContent = exito ? 'Contraseña actualizada' : tituloFlujo;
      intro.hidden = exito;
      const dibujo = exito ? iconos.correcto
        : nuevo === 'invalido' || nuevo === 'error' ? iconos.aviso : iconos.escudo;
      insignia.innerHTML = dibujo;
      form.hidden = nuevo !== 'valido' && nuevo !== 'guardando';
      const ocupado = nuevo === 'guardando';
      form.setAttribute('aria-busy', String(ocupado));
      for (const campo of Object.values(campos)) campo.readOnly = ocupado;
      guardar.disabled = ocupado;
      for (const { boton } of visibilidad) boton.disabled = ocupado;
      guardar.textContent = ocupado ? 'Guardando…' : 'Guardar nueva contraseña';
      estadoIcono.innerHTML = nuevo === 'validando' || ocupado ? '<span class="clave-giro"></span>'
        : nuevo === 'valido' ? iconos.correcto : nuevo === 'invalido' ? iconos.aviso : '';
      estadoIcono.hidden = !estadoIcono.firstChild;
      estadoTexto.hidden = !mensaje;
      textoEstado.textContent = mensaje;
      aviso.hidden = true;
      textoAviso.textContent = '';
      reintentar.hidden = nuevo !== 'error';
      volver.classList.toggle('btn', exito);
      acceso.hidden = !exito || !!demo;
    }

    function errores(mensajes = {}) {
      for (const [nombre, campo] of Object.entries(campos)) {
        const mensaje = mensajes[nombre] || '';
        buscar('#error-' + nombre).textContent = mensaje;
        if (mensaje) campo.setAttribute('aria-invalid', 'true');
        else campo.removeAttribute('aria-invalid');
      }
      if (Object.keys(mensajes).length) form.querySelector('[aria-invalid="true"]')?.focus();
    }

    function limpiar() {
      form.reset();
      for (const control of visibilidad) mostrarClave(control, false);
      errores();
    }

    function cerrarEnlace(mensaje, exito = false) {
      peticion = token = null;
      limpiar();
      mostrar(exito ? 'exito' : 'invalido', mensaje);
      (exito ? titulo : estadoTexto).focus();
    }

    function fallo(error, validar) {
      const { codigo, campo, campos: remotos, mensaje } = error || {};
      if (codigo === 404 || codigo === 409 || (codigo === 400 && (validar || campo === 'token'))) {
        cerrarEnlace(codigo === 409
          ? 'El enlace ha caducado. Pide a administración ayuda para cambiar la contraseña.'
          : 'El enlace no es válido, ha caducado o ya se ha utilizado. Vuelve a abrir el correo original o solicita ayuda.');
        return;
      }
      mostrar(validar ? 'error' : 'valido');
      const camposError = {};
      const textosSensibles = [token, campos.clave.value, campos.confirmacion.value].filter(Boolean);
      const respuesta = remotos || (campo ? { [campo]: mensaje } : {});
      for (const nombre of ['clave', 'confirmacion']) {
        const texto = respuesta[nombre];
        if (codigo === 400 && typeof texto === 'string') {
          camposError[nombre] = textosSensibles.some(valor => texto.includes(valor))
            ? 'Revisa los requisitos de este campo.' : texto;
        }
      }
      if (Object.keys(camposError).length) {
        errores(camposError);
        return;
      }
      textoAviso.textContent = codigo === 429
        ? 'Has hecho demasiados intentos. Espera unos minutos antes de volver a intentarlo.'
        : codigo === 503
          ? 'El servicio no está disponible temporalmente. Inténtalo más tarde.'
          : codigo === 0 && !validar
            ? 'Se perdió la conexión y no se pudo confirmar el cambio. Si el enlace ya no funciona, prueba a iniciar sesión con la nueva contraseña.'
            : 'No se ha podido contactar con el servicio de Respira. Inténtalo de nuevo.';
      aviso.hidden = false;
      (validar ? reintentar : guardar).focus();
    }

    async function validar() {
      if (!peticion || estado === 'validando') return;
      mostrar('validando', 'Comprobando el enlace…');
      try {
        await peticion('validar', {}, control.signal);
        if (control.signal.aborted) return;
        mostrar('valido', 'El enlace es válido.');
        if ([document.body, titulo, estadoTexto, reintentar].includes(document.activeElement)) campos.clave.focus();
      } catch (error) {
        if (!control.signal.aborted) fallo(error, true);
      }
    }

    form.addEventListener('submit', async event => {
      event.preventDefault();
      if (estado !== 'valido' || !peticion) return;
      const { value: clave } = campos.clave;
      const { value: confirmacion } = campos.confirmacion;
      const locales = erroresLocales(clave, confirmacion, alta);
      errores(locales);
      if (Object.keys(locales).length) return;
      mostrar('guardando', 'Guardando la nueva contraseña…');
      try {
        await peticion('restablecer', alta ? { clave } : { clave, confirmacion }, control.signal);
        if (!control.signal.aborted) cerrarEnlace(demo
          ? 'Contraseña de demostración cambiada para esta cuenta ficticia.'
          : 'Tu contraseña se ha cambiado correctamente. Por seguridad, tendrás que volver a iniciar sesión desde la app o la web, según tu cuenta.', true);
      } catch (error) {
        if (!control.signal.aborted) fallo(error, false);
      }
    });
    function mostrarClave({ campo, boton, nombre }, visible) {
      campo.type = visible ? 'text' : 'password';
      boton.innerHTML = visible ? iconos.ojoCerrado : iconos.ojo;
      boton.setAttribute('aria-label', (visible ? 'Ocultar ' : 'Mostrar ') + nombre);
    }

    for (const control of visibilidad) {
      const { campo, boton } = control;
      let conservarFoco = false;
      boton.addEventListener('pointerdown', () => { conservarFoco = document.activeElement === campo; });
      boton.addEventListener('click', event => {
        const { selectionStart, selectionEnd, selectionDirection } = campo;
        mostrarClave(control, campo.type === 'password');
        if (event.detail > 0 && conservarFoco) campo.focus({ preventScroll: true });
        if (selectionStart !== null) campo.setSelectionRange(selectionStart, selectionEnd, selectionDirection);
        conservarFoco = false;
      });
    }
    reintentar.addEventListener('click', () => {
      estadoTexto.hidden = false;
      estadoTexto.focus();
      validar();
    });
    if (peticion) validar();
    else cerrarEnlace(flujo
      ? 'El enlace es incorrecto. Vuelve a abrir el enlace original del correo.'
      : 'Abre de nuevo el enlace original del correo para cambiar tu contraseña.');

    return () => {
      control.abort();
      cerrarEnlace('Abre de nuevo el enlace original del correo para cambiar tu contraseña.');
    };
  }

  global.RespiraRestablecimiento = { montar };
  if (document.currentScript?.hasAttribute('data-restablecer')) {
    let entrada = capturarFragmento();
    let cerrar;
    function abrir() {
      cerrar?.();
      cerrar = montar(document.getElementById('restablecimiento'), { ...entrada, url: global.RESPIRA_CONFIG?.API_URL });
      entrada = null;
    }
    try {
      const tema = localStorage.getItem('respira-tema');
      if (tema === 'claro' || tema === 'oscuro') document.documentElement.dataset.tema = tema;
    } catch { /* El formulario también funciona sin almacenamiento. */ }
    document.addEventListener('DOMContentLoaded', abrir, { once: true });
    global.addEventListener('hashchange', () => {
      if (!location.hash) return;
      entrada = capturarFragmento();
      if (document.readyState !== 'loading') abrir();
    });
    global.addEventListener('pagehide', () => {
      entrada = null;
      cerrar?.();
    });
  }
})(window);

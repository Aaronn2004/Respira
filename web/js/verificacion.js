/* Confirmación de correo de vecinos. El enlace se consume solo cuando se pulsa el botón. */
(function () {
  'use strict';

  function capturarFragmento(ubicacion, historial) {
    const fragmento = ubicacion.hash;
    if (!fragmento) return { estado: 'sin_enlace', token: null };
    historial.replaceState(null, '', ubicacion.pathname);
    const token = fragmento.slice(1);
    return /^U-[0-9]{5}\.[a-f0-9]{64}$/.test(token) ? { estado: 'listo', token } : { estado: 'invalido', token: null };
  }

  function direccionApi(configurada, pagina) {
    if (typeof configurada !== 'string' || !configurada.trim() || /TU_DOMINIO|pon_aqui/i.test(configurada)) return null;
    try {
      const url = new URL(configurada, pagina);
      const local = ['127.0.0.1', 'localhost', '[::1]'].includes(url.hostname);
      if (url.username || url.password || url.search || url.hash
          || !(url.protocol === 'https:' || (local && url.protocol === 'http:'))) return null;
      return url.href.replace(/\/+$/, '') + '/verificaciones';
    } catch (error) {
      return null;
    }
  }

  async function confirmar(url, token, control) {
    let temporizador;
    let tiempoAgotado = false;
    try {
      temporizador = setTimeout(() => {
        tiempoAgotado = true;
        control.abort();
      }, 15000);
      const respuesta = await fetch(url, {
        method: 'POST',
        headers: { Accept: 'application/json', 'Content-Type': 'application/json' },
        body: JSON.stringify({ token }),
        cache: 'no-store', credentials: 'omit', referrerPolicy: 'no-referrer', redirect: 'error',
        signal: control.signal,
      });
      if (respuesta.status === 400) return 'invalido';
      if (respuesta.status === 429) return 'limitado';
      if (respuesta.status === 503) return 'no_disponible';
      if (respuesta.status !== 200) return 'servidor';
      const json = await respuesta.json();
      return json && json.ok === true ? 'exito' : 'servidor';
    } catch (error) {
      if (tiempoAgotado) return 'timeout';
      return error instanceof SyntaxError ? 'servidor' : 'conexion';
    } finally {
      clearTimeout(temporizador);
    }
  }

  const normal = 'Confirma tu correo electrónico';
  const mensajes = {
    listo: [normal, 'Pulsa el botón para verificar tu cuenta de Respira.'],
    enviando: [normal, 'Confirmando el correo…'],
    exito: ['¡Correo verificado!', 'Tu cuenta ya está verificada. Puedes volver a la aplicación Respira e iniciar sesión.'],
    invalido: ['Enlace no válido o caducado', 'El enlace ha caducado, ya se ha utilizado o no es válido. Si todavía no has verificado tu cuenta, puedes solicitar otro correo desde la aplicación.'],
    sin_enlace: ['Abre el enlace del correo', 'Vuelve a abrir el enlace original del correo para verificar tu cuenta. Si no lo encuentras, puedes solicitar otro desde la aplicación.'],
    conexion: [normal, 'No se pudo contactar con Respira. Comprueba tu conexión e inténtalo de nuevo.'],
    timeout: [normal, 'Respira ha tardado demasiado en responder. Prueba a iniciar sesión en la app o vuelve a intentarlo.'],
    limitado: [normal, 'Hay demasiadas solicitudes. Espera unos minutos antes de volver a intentarlo.'],
    no_disponible: [normal, 'La verificación no está disponible en este momento. Inténtalo más tarde.'],
    servidor: [normal, 'Respira no pudo confirmar la solicitud. Inténtalo más tarde.'],
  };

  function montar(contenedor, enlace, url, peticion = confirmar) {
    const titulo = contenedor.querySelector('#verificacion-titulo');
    const texto = contenedor.querySelector('#verificacion-estado');
    const boton = contenedor.querySelector('#verificacion-confirmar');
    let token = enlace.token;
    enlace.token = null;
    let estado;
    let control = null;

    function pintar(nuevo) {
      estado = nuevo;
      const ocupado = nuevo === 'enviando';
      contenedor.dataset.estado = nuevo;
      titulo.textContent = mensajes[nuevo][0];
      texto.textContent = mensajes[nuevo][1];
      boton.hidden = token === null;
      boton.disabled = ocupado;
      boton.textContent = ocupado ? 'Confirmando…' : nuevo === 'listo' ? 'Confirmar correo' : 'Reintentar';
    }

    async function pulsar() {
      if (estado === 'enviando' || !token || !url) return;
      pintar('enviando');
      control = new AbortController();
      const siguiente = await peticion(url, token, control);
      if (!token) return; // La página ya se cerró.
      control = null;
      if (siguiente === 'exito' || siguiente === 'invalido') token = null;
      pintar(siguiente);
      if (token === null) titulo.focus();
    }

    boton.addEventListener('click', pulsar);

    if (token && !url) {
      token = null;
      pintar('no_disponible');
    } else {
      pintar(enlace.estado);
    }
    return () => {
      boton.removeEventListener('click', pulsar);
      if (token === null) return;
      token = null;
      if (control) control.abort();
      pintar('sin_enlace');
    };
  }

  if (typeof module !== 'undefined' && module.exports) {
    module.exports = { capturarFragmento, direccionApi, confirmar, montar };
  } else {
    const enlace = capturarFragmento(window.location, window.history);
    document.addEventListener('DOMContentLoaded', () => {
      const api = direccionApi(window.RESPIRA_CONFIG && window.RESPIRA_CONFIG.API_URL, window.location.href);
      const pagina = document.getElementById('verificacion');
      let cerrar = montar(pagina, enlace, api);
      window.addEventListener('hashchange', () => {
        if (!window.location.hash) return;
        const nuevo = capturarFragmento(window.location, window.history);
        cerrar();
        cerrar = montar(pagina, nuevo, api);
      });
      window.addEventListener('pagehide', () => cerrar());
    }, { once: true });
  }
})();

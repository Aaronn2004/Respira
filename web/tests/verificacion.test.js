const assert = require('node:assert/strict');
const { test } = require('node:test');
const { capturarFragmento, direccionApi, confirmar, montar } = require('../js/verificacion.js');

const pagina = 'http://127.0.0.1:19093/equipo/respira/web/verificar.html';
const api = 'http://127.0.0.1:19093/equipo/respira/api/index.php/verificaciones';
const token = 'U-12345.' + 'a'.repeat(64);

function pantalla() {
  const nodos = new Map();
  for (const id of ['titulo', 'estado', 'confirmar']) {
    nodos.set('#verificacion-' + id, {
      focus() { this.enfocado = true; },
      addEventListener(tipo, f) { assert.equal(tipo, 'click'); this.click = f; },
      removeEventListener(tipo, f) {
        assert.equal(tipo, 'click');
        assert.equal(this.click, f);
        this.click = undefined;
      },
    });
  }
  return { dataset: {}, querySelector: id => nodos.get(id) };
}

test('captura el fragmento válido y limpia la URL conservando el subdirectorio', () => {
  const pathname = new URL(pagina).pathname;
  const llamadas = [];
  const historial = { replaceState: (...args) => llamadas.push(args) };
  assert.deepEqual(capturarFragmento({ hash: '#' + token, pathname }, historial), { estado: 'listo', token });
  assert.deepEqual(llamadas, [[null, '', pathname]]);
  assert.deepEqual(capturarFragmento({ hash: '#invalido', pathname }, historial), { estado: 'invalido', token: null });
  assert.deepEqual(capturarFragmento({ hash: '', pathname }, historial), { estado: 'sin_enlace', token: null });
  assert.equal(llamadas.length, 2);
});

test('construye URL de API segura con base relativa o absoluta', () => {
  assert.equal(direccionApi('../api/index.php/', pagina), api);
  assert.equal(direccionApi('https://example.test/respira/api/index.php/', pagina),
    'https://example.test/respira/api/index.php/verificaciones');
  for (const valor of ['', 'https://TU_DOMINIO/respira', 'http://example.test', 'https://user@example.test/',
    '../api/index.php?x=3', '#fragmento', 'file:///tmp']) assert.equal(direccionApi(valor, pagina), null);
});

test('no envía al cargar, bloquea doble pulsación y olvida el enlace confirmado', async () => {
  const ui = pantalla();
  let terminar;
  let llamadas = 0;
  const enlace = { estado: 'listo', token };
  montar(ui, enlace, api, (destino, enviado) => {
    assert.equal(destino, api);
    assert.ok(enviado === token);
    llamadas++;
    return new Promise(resolve => { terminar = resolve; });
  });
  const boton = ui.querySelector('#verificacion-confirmar');
  assert.equal(llamadas, 0);
  assert.equal(enlace.token, null);
  const primera = boton.click();
  await boton.click();
  assert.equal(llamadas, 1);
  assert.equal(boton.disabled, true);
  terminar('exito');
  await primera;
  assert.equal(ui.dataset.estado, 'exito');
  assert.equal(boton.hidden, true);
  assert.equal(ui.querySelector('#verificacion-titulo').enfocado, true);
  await boton.click();
  assert.equal(llamadas, 1);
});

test('reintenta tras un fallo transitorio y descarta el token si ya no es válido', async () => {
  const ui = pantalla();
  const resultados = ['conexion', 'limitado', 'no_disponible', 'invalido'];
  montar(ui, { estado: 'listo', token }, api, async () => resultados.shift());
  const boton = ui.querySelector('#verificacion-confirmar');
  for (const estado of ['conexion', 'limitado', 'no_disponible']) {
    await boton.click();
    assert.equal(ui.dataset.estado, estado);
    assert.equal(boton.hidden, false);
    assert.equal(boton.textContent, 'Reintentar');
  }
  await boton.click();
  assert.equal(ui.dataset.estado, 'invalido');
  assert.equal(boton.hidden, true);
});

test('enlace ausente o inválido y configuración ausente nunca hacen una petición', async () => {
  for (const [enlace, destino, esperado] of [
    [{ estado: 'sin_enlace', token: null }, api, 'sin_enlace'],
    [{ estado: 'invalido', token: null }, api, 'invalido'],
    [{ estado: 'listo', token }, null, 'no_disponible'],
  ]) {
    const ui = pantalla();
    montar(ui, enlace, destino, () => assert.fail('Petición inesperada'));
    await ui.querySelector('#verificacion-confirmar').click();
    assert.equal(ui.dataset.estado, esperado);
  }
});

test('al salir durante la petición cancela y no conserva el token para volver atrás', async () => {
  const ui = pantalla();
  let control, terminar;
  const cerrar = montar(ui, { estado: 'listo', token }, api, (url, secreto, solicitud) => {
    control = solicitud;
    return new Promise(resolve => { terminar = resolve; });
  });
  const peticion = ui.querySelector('#verificacion-confirmar').click();
  cerrar();
  assert.equal(control.signal.aborted, true);
  terminar('exito');
  await peticion;
  assert.equal(ui.dataset.estado, 'sin_enlace');
});

test('POST JSON sin sesión, distingue errores de servidor, límite y contrato inválido', async t => {
  const simular = t.mock.method(globalThis, 'fetch');
  for (const [status, cuerpo, esperado] of [
    [200, '{"ok":true}', 'exito'], [400, '{}', 'invalido'], [429, '{}', 'limitado'],
    [503, '{}', 'no_disponible'], [500, '{}', 'servidor'], [200, '{"ok":"true"}', 'servidor'],
    [201, '{"ok":true}', 'servidor'], [200, '<html>', 'servidor'],
  ]) {
    simular.mock.mockImplementation(async () => new Response(cuerpo, { status }));
    assert.equal(await confirmar(api, token, new AbortController()), esperado);
  }
  const [url, opciones] = simular.mock.calls[0].arguments;
  assert.equal(url, api);
  assert.equal(opciones.method, 'POST');
  assert.equal(opciones.redirect, 'error');
  assert.equal(opciones.credentials, 'omit');
  assert.equal(opciones.cache, 'no-store');
  assert.equal(opciones.referrerPolicy, 'no-referrer');
  assert.ok(JSON.parse(opciones.body).token === token);
  simular.mock.mockImplementation(async () => { throw new TypeError('fallo de conexión'); });
  assert.equal(await confirmar(api, token, new AbortController()), 'conexion');
});

test('el temporizador cancela una petición lenta sin AbortSignal.any ni AbortSignal.timeout', async t => {
  let vencer;
  t.mock.method(globalThis, 'setTimeout', (f, ms) => {
    assert.equal(ms, 15000);
    vencer = f;
    return 17;
  });
  t.mock.method(globalThis, 'clearTimeout', id => assert.equal(id, 17));
  t.mock.method(globalThis, 'fetch', (url, opciones) => new Promise((resolver, rechazar) => {
    opciones.signal.addEventListener('abort', () => rechazar(new Error('abortado')));
  }));
  const control = new AbortController();
  const resultado = confirmar(api, token, control);
  vencer();
  assert.equal(await resultado, 'timeout');
  assert.equal(control.signal.aborted, true);
});

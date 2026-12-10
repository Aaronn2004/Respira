// Node 22 + PHP local. Para navegador, pasar --browser con Edge/Chromium instalado.
const assert = require('node:assert/strict');
const { spawn, execFileSync } = require('node:child_process');
const fs = require('node:fs/promises');
const net = require('node:net');
const os = require('node:os');
const path = require('node:path');
const { once } = require('node:events');
const { setTimeout: pausa } = require('node:timers/promises');
const readline = require('node:readline');

const manual = process.argv.includes('--manual');
const conNavegador = process.argv.includes('--browser');
const androidManual = process.argv.includes('--android');
const androidSmoke = process.argv.includes('--android-smoke');
const php = process.env.RESPIRA_PHP || (process.platform === 'win32' ? 'C:/xampp/php/php.exe' : 'php');
const extensionDir = process.env.RESPIRA_PHP_EXT || (process.platform === 'win32' ? 'C:/xampp/php/ext' : '');
const opciones = ['-n', ...(extensionDir ? ['-d', 'extension_dir=' + extensionDir] : []),
  ...(process.platform !== 'win32' ? ['-d', 'extension=pdo'] : []),
  '-d', 'extension=pdo_sqlite', '-d', 'extension=mbstring', '-d', 'extension=openssl'];
const fixture = path.join(__dirname, 'restablecimiento-fixture.php');
const inicial = 'InicioQA2026!';
const nueva = 'CambioQA2027!';
let total = 0;
const prueba = async (titulo, fn) => { await fn(); console.log('OK ' + titulo); total++; };

async function esperar(fn, ms = 10000) {
  const hasta = Date.now() + ms;
  while (Date.now() < hasta) {
    const r = await fn().catch(() => null);
    if (r) return r;
    await pausa(80);
  }
  throw new Error('Tiempo agotado al esperar una condición de QA');
}

async function puertoLocal() {
  const srv = net.createServer();
  srv.listen(0, '127.0.0.1');
  await once(srv, 'listening');
  const port = srv.address().port;
  await new Promise(resolve => srv.close(resolve));
  return port;
}

async function conectarCDP(url) {
  const socket = new WebSocket(url);
  await once(socket, 'open', { signal: AbortSignal.timeout(8000) });
  let secuencia = 0;
  const pendientes = new Map();
  const eventos = [];
  socket.addEventListener('message', e => {
    const m = JSON.parse(e.data);
    if (m.id) {
      const callback = pendientes.get(m.id);
      pendientes.delete(m.id);
      callback?.(m);
    } else eventos.push(m);
  });
  return {
    eventos,
    cerrar: () => socket.close(),
    async enviar(method, params = {}) {
      const id = ++secuencia;
      const respuesta = new Promise((resolve, reject) => {
        const timer = setTimeout(() => {
          pendientes.delete(id);
          reject(new Error('Tiempo agotado en CDP: ' + method));
        }, 8000);
        pendientes.set(id, m => {
          clearTimeout(timer);
          if (m.error) reject(new Error('CDP: ' + method));
          else resolve(m.result);
        });
      });
      socket.send(JSON.stringify({ id, method, params }));
      return respuesta;
    },
  };
}

async function navegador(base, dir, api, datos) {
  const bin = process.env.RESPIRA_BROWSER || 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe';
  const perfil = path.join(dir, 'perfil');
  const artefactos = await fs.mkdtemp(path.join(os.tmpdir(), 'respira-web-capturas-'));
  const proc = spawn(bin, ['--headless=new', '--no-first-run', '--disable-background-networking',
    '--disable-sync', '--disable-component-update', '--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE 127.0.0.1',
    '--remote-debugging-address=127.0.0.1', '--remote-debugging-port=0', '--user-data-dir=' + perfil, 'about:blank'],
  { stdio: 'ignore', windowsHide: true });
  let cdp;
  try {
    const archivo = await esperar(() => fs.readFile(path.join(perfil, 'DevToolsActivePort'), 'utf8'));
    const puerto = archivo.split('\n')[0].trim();
    const tabs = await (await fetch('http://127.0.0.1:' + puerto + '/json/list', { signal: AbortSignal.timeout(5000) })).json();
    cdp = await conectarCDP(tabs.find(t => t.type === 'page').webSocketDebuggerUrl);
    const cmd = cdp.enviar;
    async function evaluar(expression) {
      const r = await cmd('Runtime.evaluate', { expression, returnByValue: true });
      if (r.exceptionDetails) throw new Error('Error JavaScript en prueba de navegador');
      return r.result.value;
    }
    const abierto = () => evaluar('document.querySelector("#clave-nueva")?.getClientRects().length > 0');
    const texto = texto => esperar(() => evaluar('document.body.innerText.includes(' + JSON.stringify(texto) + ')'));
    const ir = async url => { await cmd('Page.navigate', { url }); };
    const poner = (a, b) => evaluar(`document.querySelector('#clave-nueva').value=${JSON.stringify(a)}; document.querySelector('#clave-confirmar').value=${JSON.stringify(b)}; true`);
    const guardar = () => evaluar('document.querySelector("form").requestSubmit(); true');
    const captura = async nombre => {
      const img = await cmd('Page.captureScreenshot', { format: 'png' });
      await fs.writeFile(path.join(artefactos, nombre), Buffer.from(img.data, 'base64'));
    };
    async function contrasteFormulario() {
      const ratios = await evaluar(`(() => {
        function luminancia(rgb) {
          const canales = rgb.match(/\\d+(?:\\.\\d+)?/g).slice(0, 3).map(n => Number(n) / 255)
            .map(n => n <= 0.04045 ? n / 12.92 : ((n + 0.055) / 1.055) ** 2.4);
          return 0.2126 * canales[0] + 0.7152 * canales[1] + 0.0722 * canales[2];
        }
        return [
          ['.clave-estado-texto', '.clave-estado'],
          ['#clave-ayuda', '.clave-tarjeta'],
          ['.clave-guardar', '.clave-guardar'],
        ].map(([texto, superficie]) => {
          const a = luminancia(getComputedStyle(document.querySelector(texto)).color);
          const b = luminancia(getComputedStyle(document.querySelector(superficie)).backgroundColor);
          return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
        });
      })()`);
      assert.equal(ratios.length, 3);
      assert.ok(ratios.every(ratio => ratio >= 4.5), 'Contraste de estado, ayuda y botón: ' + ratios.join(', '));
    }
    await cmd('Page.enable');
    await cmd('Runtime.enable');
    await cmd('Network.enable');
    await cmd('Network.setBlockedURLs', { urls: ['https://*'] });
    await cmd('Emulation.setDeviceMetricsOverride', { width: 1280, height: 900, deviceScaleFactor: 1, mobile: false });
    const medidasMarca = () => evaluar(`(() => {
      const marca = document.querySelector('.tv-marca');
      const estilo = getComputedStyle(marca);
      const imagen = marca.querySelector('img,svg').getBoundingClientRect();
      const barra = marca.closest('.tv-nav').getBoundingClientRect();
      return [estilo.fontFamily, estilo.fontSize, estilo.fontWeight, estilo.gap, estilo.alignItems, imagen.width,
        imagen.height, barra.height, marca.getBoundingClientRect().left];
    })()`);
    await ir(base + '/web/');
    await esperar(() => evaluar('!!document.querySelector(".tv-marca")'));
    const marcaPortada = await medidasMarca();
    const eventosIniciales = cdp.eventos.length;
    await prueba('navegador: enlace histórico, marca de portada, errores y dos ojos accesibles', async () => {
      const demora = await cmd('Page.addScriptToEvaluateOnNewDocument', { source: `
        if (location.pathname.endsWith('/restablecer.html')) {
          const real = window.fetch;
          window.fetch = (...args) => new Promise(resolve => setTimeout(resolve, 750)).then(() => real(...args));
        }` });
      await ir(base + '/web/#clave/' + datos.historico);
      await esperar(() => evaluar('document.querySelector("#restablecimiento")?.dataset.estado === "validando"'));
      assert.equal(await abierto(), false);
      await esperar(abierto);
      await cmd('Page.removeScriptToEvaluateOnNewDocument', { identifier: demora.identifier });
      assert.equal(await evaluar('location.pathname + location.hash'), '/web/restablecer.html');
      assert.equal(await evaluar('document.activeElement.id'), 'clave-nueva');
      assert.equal(await evaluar('document.querySelectorAll("script[src^=http]").length'), 0);
      assert.deepEqual(await medidasMarca(), marcaPortada);
      await guardar();
      assert.equal(await evaluar('document.activeElement.id'), 'clave-nueva');
      assert.equal(await evaluar('document.querySelector("#clave-nueva").getAttribute("aria-invalid")'), 'true');
      await poner(nueva, 'OtraClave2028!');
      await guardar();
      assert.equal(await evaluar('document.activeElement.id'), 'clave-confirmar');
      assert.equal(await evaluar('document.querySelector("#clave-confirmar").value'), 'OtraClave2028!');
      await cmd('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Tab', code: 'Tab', windowsVirtualKeyCode: 9 });
      await cmd('Input.dispatchKeyEvent', { type: 'keyUp', key: 'Tab', code: 'Tab', windowsVirtualKeyCode: 9 });
      assert.equal(await evaluar('document.activeElement.classList.contains("clave-ver")'), true);
      await cmd('Input.dispatchKeyEvent', { type: 'keyDown', key: ' ', code: 'Space', windowsVirtualKeyCode: 32, text: ' ' });
      await cmd('Input.dispatchKeyEvent', { type: 'keyUp', key: ' ', code: 'Space', windowsVirtualKeyCode: 32 });
      await esperar(() => evaluar('document.querySelector("#clave-confirmar").type === "text"'));
      assert.equal(await evaluar('document.querySelector("#clave-nueva").type'), 'password');
      assert.equal(await evaluar('document.activeElement.getAttribute("aria-label")'), 'Ocultar confirmación de contraseña');
      await evaluar(`const campo = document.querySelector('#clave-nueva'); campo.focus(); campo.setSelectionRange(2, 4);
        const ojo = document.querySelector('[aria-controls="clave-nueva"]');
        ojo.dispatchEvent(new PointerEvent('pointerdown')); ojo.dispatchEvent(new MouseEvent('click', {detail:1})); true`);
      assert.equal(await evaluar('document.activeElement.id'), 'clave-nueva');
      assert.deepEqual(await evaluar('[campo.type, campo.value.length, campo.selectionStart, campo.selectionEnd]'), ['text', nueva.length, 2, 4]);
      await evaluar('ojo.click(); document.querySelector(\'[aria-controls="clave-confirmar"]\').click(); true');
      assert.deepEqual(await evaluar('[campo.type, document.querySelector("#clave-confirmar").type]'), ['password', 'password']);
    });
    await prueba('navegador: sesión previa ajena, alta nueva, servidor rechaza contraseña anterior y posterior login', async () => {
      await evaluar(`sessionStorage.setItem('respira-sesion', ${JSON.stringify(datos.admin)}); true`);
      await ir(base + '/web/#clave/' + datos.alta);
      await esperar(abierto);
      await captura('alta-escritorio.png');
      await poner('FraseLarga', 'FraseLarga');
      await guardar();
      await texto('Incluye al menos una letra (A–Z o a–z) y un dígito (0–9).');
      await poner(inicial, inicial);
      await guardar();
      await texto('Elige una contraseña distinta');
      await poner(nueva, nueva);
      await evaluar('const f=document.querySelector("form"); f.requestSubmit(); f.requestSubmit(); true');
      await texto('Tu contraseña se ha cambiado correctamente');
      assert.equal(await evaluar('document.activeElement.textContent'), 'Contraseña actualizada');
      assert.ok(await evaluar('document.querySelector(".clave-volver.btn").getAttribute("href") === "./" && !document.querySelector(".clave-acceso").hidden'));
      await captura('contrasena-actualizada.png');
      assert.equal(await evaluar('document.querySelector("#clave-nueva").value'), '');
      assert.equal(await evaluar('sessionStorage.getItem("respira-sesion") !== null'), true);
      assert.equal((await api('/yo', null, datos.admin)).status, 200);
      assert.equal((await api('/yo', null, datos.sesionAlta)).status, 401);
      assert.equal((await api('/sesiones', { email: 'trabajador@example.test', clave: nueva })).status, 201);
      await cmd('Page.reload');
      await texto('Abre de nuevo el enlace original');
      await ir(base + '/web/#clave/' + datos.alta);
      await texto('El enlace no es válido');
    });
    await prueba('navegador: recuperación adaptable en ambos temas, POST JSON y nuevo login', async () => {
      await ir(base + '/web/restablecer.html#token=' + datos.recuperacion);
      await esperar(abierto);
      await contrasteFormulario();
      await captura('recuperacion-escritorio.png');
      for (const width of [768, 390, 360, 320]) {
        await cmd('Emulation.setDeviceMetricsOverride', { width, height: 844, deviceScaleFactor: 1, mobile: true });
        await esperar(() => evaluar(`innerWidth === ${width}`));
        assert.ok(await evaluar('document.documentElement.scrollWidth <= innerWidth'));
        assert.ok(await evaluar('[...document.querySelectorAll(".clave-ver")].every(e=>{ const r=e.getBoundingClientRect();return r.width >= 44 && r.height >= 44 })'));
      }
      await evaluar('document.documentElement.style.fontSize = "200%"; true');
      assert.ok(await evaluar('document.documentElement.scrollWidth <= innerWidth'));
      await evaluar('document.documentElement.style.fontSize = ""; true');
      await cmd('Emulation.setDeviceMetricsOverride', { width: 390, height: 844, deviceScaleFactor: 1, mobile: true });
      await captura('recuperacion-movil.png');
      await evaluar('localStorage.setItem("respira-tema", "oscuro"); true');
      await ir(base + '/web/restablecer.html?qa=oscuro#token=' + datos.recuperacion);
      await esperar(() => evaluar('document.documentElement.dataset.tema === "oscuro" && !!document.querySelector("form:not([hidden])")'));
      assert.ok(await evaluar('document.documentElement.scrollWidth <= innerWidth'));
      await contrasteFormulario();
      await captura('recuperacion-oscuro.png');
      await evaluar('localStorage.removeItem("respira-tema"); document.documentElement.dataset.tema = "claro"; true');
      await poner('FraseLarga', 'FraseLarga');
      await guardar();
      await texto('Incluye al menos una letra (A–Z o a–z) y un dígito (0–9).');
      const coincideCorreo = 'VECINA1234';
      await poner(coincideCorreo, coincideCorreo);
      await guardar();
      await esperar(() => evaluar('document.querySelector("#error-clave").textContent.includes("anterior a @")'));
      assert.equal(await evaluar('document.activeElement.id'), 'clave-nueva');
      const nuevaConEspacios = ' FraseLarga42 ';
      await poner(nuevaConEspacios, nuevaConEspacios);
      await guardar();
      await texto('Tu contraseña se ha cambiado correctamente');
      assert.equal((await api('/yo', null, datos.sesionVecina)).status, 401);
      assert.equal((await api('/sesiones', { email: 'vecina@example.test', clave: nuevaConEspacios })).status, 201);
      assert.equal((await api('/sesiones', { email: 'vecina@example.test', clave: nuevaConEspacios.trim() })).status, 401);
      const peticiones = cdp.eventos.slice(eventosIniciales).filter(e => e.method === 'Network.requestWillBeSent'
        && e.params.request.url.includes('/api/index.php/')).map(e => e.params.request);
      const reset = peticiones.filter(r => /\/(enlaces|recuperaciones)\/(validar|restablecer)$/.test(r.url));
      assert.ok(reset.length >= 7);
      assert.ok(!peticiones.some(r => /\/enlaces\/[a-f0-9]{64}/.test(r.url)));
      for (const r of reset) {
        assert.equal(r.method, 'POST');
        assert.ok(!Object.keys(r.headers).some(k => /^(x-respira-token|authorization|cookie)$/i.test(k)));
        assert.match(JSON.parse(r.postData).token, /^[a-f0-9]{64}$/);
        assert.ok(!r.url.includes(JSON.parse(r.postData).token));
      }
      const altaGuardados = reset.filter(r => r.url.endsWith('/enlaces/restablecer') && JSON.parse(r.postData).clave === nueva);
      assert.equal(altaGuardados.length, 1);
      const rec = reset.filter(r => r.url.endsWith('/recuperaciones/restablecer')).map(r => JSON.parse(r.postData));
      assert.deepEqual(rec.map(r => [r.clave, r.confirmacion]), [
        [coincideCorreo, coincideCorreo], [nuevaConEspacios, nuevaConEspacios],
      ]);
      assert.ok(rec.every(r => Object.keys(r).length === 3));
      assert.equal(await evaluar(`![localStorage,sessionStorage].some(s=>JSON.stringify(s).includes(${JSON.stringify(datos.recuperacion)}))`), true);
      assert.ok(!cdp.eventos.some(e => e.method === 'Runtime.consoleAPICalled'
        && Object.values(datos).some(t => typeof t === 'string' && JSON.stringify(e.params.args).includes(t))));
    });
    await prueba('navegador: caducidad, 429/503/red y vuelta atrás sin token', async () => {
      await ir(base + '/web/restablecer.html#clave/' + datos.caducado);
      await texto('El enlace ha caducado');
      await captura('enlace-caducado.png');
      const script = await cmd('Page.addScriptToEvaluateOnNewDocument', { source: `
        if(location.pathname.endsWith('/restablecer.html')){
          let i=0; const real=fetch;
          window.fetch=(url,op)=>{i++;
            if(i===1) return Promise.reject(new TypeError('offline QA'));
            if(i===2||i===3) return Promise.resolve(new Response('{}',{status:i===2?503:429}));
            return real(url,op);
          };
        }` });
      await ir(base + '/web/restablecer.html?qa=errores#clave/' + datos.historico);
      await texto('No se ha podido contactar');
      const reintentar = () => evaluar('document.querySelector(".clave-reintentar").click(); true');
      await reintentar(); await texto('no está disponible temporalmente');
      await reintentar(); await texto('demasiados intentos');
      await reintentar(); await esperar(abierto);
      await cmd('Page.removeScriptToEvaluateOnNewDocument', { identifier: script.identifier });
      await ir(base + '/web/restablecer.html?qa=regreso');
      await texto('Abre de nuevo el enlace original');
      await evaluar('history.back(); true');
      await texto('Abre de nuevo el enlace original');
      assert.equal(await evaluar('location.hash'), '');
      await evaluar('document.querySelector(".clave-volver").click(); true');
      await esperar(() => evaluar('location.pathname === "/web/" && !!document.querySelector(".tv-marca")'));
    });
    await prueba('navegador: sin configuración no simula éxito para un enlace real', async () => {
      await ir(base + '/web/demo/restablecer.html#clave/' + datos.historico);
      await texto('no está disponible temporalmente');
      assert.equal(await abierto(), false);
    });
    const llenar = (id, value) => evaluar(`(() => {
      const el = document.getElementById(${JSON.stringify(id)});
      el.value = ${JSON.stringify(value)};
      el.dispatchEvent(new Event('input',{bubbles:true}));
      el.dispatchEvent(new Event('change',{bubbles:true}));
      return true;
    })()`);
    async function prepararAltaDesdePanel(email, empleado) {
      await esperar(() => evaluar('!!document.querySelector("#f-trab")'));
      for (const [id, valor] of Object.entries({
        't-n': 'Prueba Interfaz', 't-e': email, 't-emp': empleado, 't-s': 'Movilidad',
      })) await llenar(id, valor);
    }
    const enviarAlta = () => evaluar('document.querySelector("#f-trab").requestSubmit(); true');
    await prueba('navegador: el panel valida la clave, conserva el generador y envía los espacios', async () => {
      await ir(base + '/web/#panel-trabajadores');
      const email = 'panel@example.test';
      await prepararAltaDesdePanel(email, '654321');
      assert.match(await evaluar('document.querySelector("#t-p1-ayuda").textContent'), /10 caracteres y máximo 72 bytes/);
      const generada = await evaluar('document.querySelector("[data-act=generarClave]").click(); document.querySelector("#t-p1").value');
      assert.match(generada, /^(?=.*[A-Za-z])(?=.*[0-9])[A-Za-z0-9]{12}$/);
      assert.ok(!generada.toLowerCase().includes('panel'));
      await llenar('t-p1', 'PANEL12345');
      await enviarAlta();
      await esperar(() => evaluar('document.querySelector("#e-tp1")?.textContent.includes("anterior a @")'));
      const clave = ' abcd1234 ';
      await llenar('t-p1', clave);
      await enviarAlta();
      await texto('Se ha enviado un correo a');
      const correo = await fs.readFile(path.join(dir, 'alta.txt'), 'utf8');
      assert.ok(correo.includes(email));
      assert.equal((await api('/sesiones', { email, clave })).status, 201);
      assert.equal((await api('/sesiones', { email, clave: clave.trim() })).status, 401);
      assert.equal(await evaluar('!!document.querySelector("[data-act=demoClave]")'), false);
    });
    await prueba('navegador: vista previa demo reutiliza el formulario y mantiene resultado ficticio', async () => {
      const inicio = cdp.eventos.length;
      await ir(base + '/web/demo/#acceso');
      await esperar(() => evaluar('!!document.querySelector("#l-mail")'));
      await llenar('l-mail', 'admin@ayto.es');
      await llenar('l-pass', 'Admin2026!');
      await evaluar('document.querySelector("#l-mail").form.requestSubmit(); true');
      await esperar(() => evaluar('location.hash === "#panel"'));
      await evaluar('location.hash="#panel-trabajadores"; true');
      await prepararAltaDesdePanel('demo@example.test', '654321');
      await llenar('t-p1', inicial);
      await enviarAlta();
      await texto('Se ha enviado un correo a');
      await evaluar('document.querySelector("[data-act=demoClave]").click(); true');
      await esperar(abierto);
      await texto('Demostración local');
      await poner('DEMOclave42', 'DEMOclave42');
      await guardar();
      await esperar(() => evaluar('document.querySelector("#error-clave").textContent.includes("anterior a @")'));
      await poner(nueva, nueva);
      await guardar();
      await texto('Contraseña de demostración cambiada');
      assert.ok(!cdp.eventos.slice(inicio).some(e => e.method === 'Network.requestWillBeSent' && e.params.request.url.includes('/api/index.php/')));
    });
    console.log('Capturas: ' + artefactos);
  } finally {
    if (cdp) {
      cdp.enviar('Browser.close').catch(() => {});
      await pausa(400);
      cdp.cerrar();
    }
    if (proc.exitCode === null) proc.kill();
  }
}

async function principal() {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), 'respira-web-qa-'));
  const publico = path.join(dir, 'publico');
  await fs.mkdir(publico);
  await fs.writeFile(path.join(dir, 'respira-web-qa'), 'entorno ficticio APP-01b');
  const port = await puertoLocal();
  const base = 'http://127.0.0.1:' + port;
  const env = { ...process.env, RESPIRA_WEB_QA_DIR: dir, RESPIRA_WEB_QA_PORT: String(port),
    RESPIRA_WEB_QA_ANDROID: androidManual || androidSmoke ? '1' : '0' };
  const datos = JSON.parse(execFileSync(php, [...opciones, fixture], { env, encoding: 'utf8' }));
  const server = spawn(php, [...opciones, '-S', '127.0.0.1:' + port, '-t', publico, fixture], { env, stdio: 'ignore', windowsHide: true });
  async function api(ruta, json, sesion) {
    const h = json ? { 'Content-Type': 'application/json' } : {};
    if (sesion) h['X-Respira-Token'] = sesion;
    return fetch(base + '/api/index.php' + ruta, { method: json ? 'POST' : 'GET', headers: h,
      body: json ? JSON.stringify(json) : undefined, redirect: 'error' });
  }
  try {
    await esperar(async () => (await fetch(base + '/web/restablecer.html')).ok);
    if (androidManual || androidSmoke) {
      await modoAndroid(base, dir, env, api);
      return;
    }
    await prueba('QA real: alta admin, correo en archivo, acceso inicial y recuperación con respuesta genérica', async () => {
      datos.admin = (await (await api('/sesiones', { email: 'admin@example.test', clave: inicial, cliente: 'web' })).json()).token;
      const alta = await api('/panel/trabajadores', { nombre: 'Persona Trabajadora', email: 'trabajador@example.test',
        num_empleado: '123456', servicio: 'Movilidad', clave: inicial }, datos.admin);
      assert.equal(alta.status, 201);
      assert.equal((await alta.json()).correo_enviado, true);
      datos.alta = (await fs.readFile(path.join(dir, 'alta.txt'), 'utf8')).match(/#clave\/([a-f0-9]{64})/)[1];
      datos.sesionAlta = (await (await api('/sesiones', { email: 'trabajador@example.test', clave: inicial })).json()).token;
      datos.sesionVecina = (await (await api('/sesiones', { email: 'vecina@example.test', clave: inicial })).json()).token;
      assert.ok(datos.sesionAlta && datos.sesionVecina);
      const rec = await api('/recuperaciones', { email: 'vecina@example.test' });
      const desconocido = await api('/recuperaciones', { email: 'nadie@example.test' });
      assert.equal(rec.status, 202);
      assert.deepEqual(await rec.json(), await desconocido.json());
      const correo = (await fs.readdir(dir)).find(f => f.startsWith('mensaje-'));
      const contenido = JSON.parse(await fs.readFile(path.join(dir, correo), 'utf8')).texto;
      assert.ok(contenido.includes(base + '/web/restablecer.html#token='));
      datos.recuperacion = contenido.match(/#token=([a-f0-9]{64})/)[1];
    });
    if (manual) {
      console.log('Respira Web QA (datos ficticios, detener con Ctrl+C)');
      console.log('Alta nueva: ' + base + '/web/#clave/' + datos.alta);
      console.log('Alta histórica: ' + base + '/web/#clave/' + datos.historico);
      console.log('Recuperación: ' + base + '/web/restablecer.html#token=' + datos.recuperacion);
      console.log('Caducado: ' + base + '/web/#clave/' + datos.caducado);
      await new Promise(resolve => { process.once('SIGINT', resolve); process.once('SIGTERM', resolve); });
    } else if (conNavegador) {
      await navegador(base, dir, api, datos);
    }
    console.log(total + ' pruebas correctas');
  } finally {
    if (server.exitCode === null) {
      const fin = once(server, 'exit');
      server.kill();
      await fin;
    }
    const real = await fs.realpath(dir);
    const temp = await fs.realpath(os.tmpdir());
    if (path.dirname(real) === temp && path.basename(real).startsWith('respira-web-qa-')) {
      await fs.rm(real, { recursive: true, force: true, maxRetries: 5, retryDelay: 150 });
    }
  }
}

async function modoAndroid(base, dir, env, api) {
  const worker = path.join(__dirname, '../../servidor/bin/procesar_recuperaciones.php');
  const emitidos = new Set();
  async function procesar() {
    const salida = execFileSync(php, [...opciones, worker], { encoding: 'utf8',
      env: { ...env, RESPIRA_RECUPERACION_CONFIG: path.join(dir, 'recuperacion.config.php'), RESPIRA_RECUPERACION_ACTIVA: '' } });
    const enlaces = [];
    for (const nombre of (await fs.readdir(dir)).filter(n => n.startsWith('mensaje-'))) {
      if (emitidos.has(nombre)) continue;
      const datos = JSON.parse(await fs.readFile(path.join(dir, nombre), 'utf8'));
      const fragmento = datos.texto.match(/#token=[a-f0-9]{64}/)?.[0];
      if (fragmento) enlaces.push({ para: datos.para, enlace: base + '/web/restablecer.html' + fragmento, fragmento });
      emitidos.add(nombre);
    }
    return { salida, enlaces };
  }
  if (androidSmoke) {
    await prueba('Android QA HTTP: solicitud pública real, respuesta genérica, cola, worker y reset', async () => {
      const email = 'vecina@example.test';
      const inicio = await api('/sesiones', { email, clave: inicial });
      const sesion = (await inicio.json()).token;
      assert.equal(inicio.status, 201);
      const a = await api('/recuperaciones', { email });
      const b = await api('/recuperaciones', { email: 'nadie@example.test' });
      assert.equal(a.status, 202);
      assert.equal(b.status, 202);
      assert.deepEqual(await a.json(), await b.json());
      assert.equal((await api('/yo', null, sesion)).status, 200);
      const antes = await fs.readdir(dir);
      assert.equal(antes.filter(n => n.startsWith('solicitud-')).length, 2);
      assert.equal(antes.filter(n => n.startsWith('mensaje-')).length, 0);
      const { enlaces } = await procesar();
      assert.equal(enlaces.length, 1);
      assert.equal(enlaces[0].para, email);
      const token = enlaces[0].fragmento.slice(7);
      assert.equal((await fetch(enlaces[0].enlace)).status, 200);
      assert.equal((await api('/recuperaciones/validar', { token })).status, 200);
      const peticion = { token, clave: nueva, confirmacion: nueva };
      assert.equal((await api('/recuperaciones/restablecer', peticion)).status, 200);
      assert.equal((await api('/recuperaciones/restablecer', peticion)).status, 400);
      assert.equal((await api('/yo', null, sesion)).status, 401);
      assert.equal((await api('/sesiones', { email, clave: inicial })).status, 401);
      assert.equal((await api('/sesiones', { email, clave: nueva })).status, 201);
    });
    return;
  }
  console.log('API: ' + base + '/api/index.php');
  console.log('Puerto QA: ' + new URL(base).port);
  console.log('Cuentas ficticias: vecina@example.test y trabajador-android@example.test');
  console.log('Contraseña inicial de la fixture: ' + inicial);
  console.log('Correo simulado: ' + dir + path.sep + 'mensaje-*.json');
  console.log('Pulsa Enter para ejecutar el worker local o escribe salir para detener y limpiar.');
  const lector = readline.createInterface({ input: process.stdin, output: process.stdout });
  process.once('SIGINT', () => lector.close());
  process.once('SIGTERM', () => lector.close());
  try {
    for await (const linea of lector) {
      if (linea.trim().toLowerCase() === 'salir') break;
      const { salida, enlaces } = await procesar();
      console.log(salida.trim());
      for (const { para, enlace } of enlaces) console.log(para + ' → ' + enlace);
    }
  } finally { lector.close(); }
}

principal().catch(error => { console.error(error.stack); process.exitCode = 1; });

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { test } = require('node:test');

const archivo = path.join(__dirname, '../js/restablecimiento.js');
const entorno = { window: {}, document: {}, TextEncoder };
vm.runInNewContext(fs.readFileSync(archivo, 'utf8'), entorno, { filename: archivo });
const { errorClave } = entorno.window.RespiraRestablecimiento;
const correo = 'persona@example.test';

test('exige texto y una contraseña no vacía', () => {
  for (const clave of ['', null, 1234567890, true, {}]) {
    assert.equal(errorClave(clave, correo), 'Escribe una contraseña.');
  }
});

test('cuenta puntos de código y exige al menos diez caracteres', () => {
  for (const clave of ['12345678', 'abcdefgh', 'password', 'abcd12345', 'a1' + '😀'.repeat(7)]) {
    assert.match(errorClave(clave, correo), /10 caracteres/);
  }
  assert.equal(errorClave('a1' + '😀'.repeat(8), correo), null);
});

test('acepta 72 bytes UTF-8 y rechaza el byte siguiente', () => {
  const limite = 'a1' + 'é'.repeat(35);
  assert.equal(errorClave(limite, correo), null);
  assert.match(errorClave(limite + 'x', correo), /72 bytes/);
});

test('requiere una letra y un dígito ASCII', () => {
  for (const clave of ['abcdefghij', '1234567890', 'é'.repeat(9) + '1', 'abcdefghij１']) {
    assert.match(errorClave(clave, correo), /letra .* y un dígito/);
  }
});

test('permite una sola caja, sin símbolos obligatorios y con espacios significativos', () => {
  for (const clave of ['abcd123456', 'ABCD123456', ' abcd1234 ']) {
    assert.equal(errorClave(clave, correo), null);
  }
});

test('rechaza NUL', () => {
  assert.match(errorClave('abcd123456\0', correo), /caracteres nulos/);
});

test('compara la parte anterior a @ literalmente y solo ignora la caja ASCII', () => {
  assert.match(errorClave('MIPeRsOnA42', ' PERSONA@example.test '), /anterior a @/);
  assert.equal(errorClave('MIPeRsOnA42', 'otra@persona.test'), null);
  assert.match(errorClave('xA.B+C12345', 'a.b+c@example.test'), /anterior a @/);
  assert.equal(errorClave('xAxBCCCC123', 'a.b+c@example.test'), null);
  assert.equal(errorClave('JOSÉclave42', 'josé@example.test'), null);
  assert.equal(errorClave('KIOSCOxyz42', 'kiosco@example.test'), null);
});

test('un enlace sin correo comprueba las reglas locales y delega la coincidencia', () => {
  assert.match(errorClave('abcdefghij'), /letra .* y un dígito/);
  assert.equal(errorClave('MIPeRsOnA42'), null);
});

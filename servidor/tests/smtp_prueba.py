# Servidor SMTP local para tests/e2e_correo_smtp.php: STARTTLS obligatorio + AUTH, guarda cada correo en BUZON.
# Uso: pip install aiosmtpd && python tests/smtp_prueba.py <dir_trabajo> [segundos]
# Crea en <dir_trabajo> una CA de prueba (ca.pem) y el buzón (buzon/). No envía nada fuera de este equipo.
import os, ssl, subprocess, sys, time
from aiosmtpd.controller import Controller
from aiosmtpd.smtp import AuthResult, LoginPassword
D = os.path.abspath(sys.argv[1]); os.makedirs(D + '/buzon', exist_ok=True)
def ossl(*a): subprocess.run(['openssl', *a], check=True, capture_output=True)
if not os.path.exists(D + '/srv.pem'):
    ossl('req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-keyout', D + '/ca.key', '-out', D + '/ca.pem', '-days', '2', '-subj', '/CN=CA de prueba Respira')
    ossl('req', '-newkey', 'rsa:2048', '-nodes', '-keyout', D + '/srv.key', '-out', D + '/srv.csr', '-subj', '/CN=localhost')
    open(D + '/ext', 'w').write('subjectAltName=DNS:localhost\n')
    ossl('x509', '-req', '-in', D + '/srv.csr', '-CA', D + '/ca.pem', '-CAkey', D + '/ca.key', '-CAcreateserial', '-out', D + '/srv.pem', '-days', '2', '-extfile', D + '/ext')
class Buzon:
    async def handle_DATA(self, server, session, envelope):
        n = len(os.listdir(D + '/buzon'))
        with open(f'{D}/buzon/{n:03d}.eml', 'wb') as f:
            f.write(f"X-Sobre-De: {envelope.mail_from}\nX-Sobre-Para: {','.join(envelope.rcpt_tos)}\nX-TLS: {session.ssl is not None}\nX-Auth: {session.authenticated}\n".encode() + envelope.original_content)
        return '250 OK'
def auth(server, session, envelope, mechanism, data):
    return AuthResult(success=isinstance(data, LoginPassword) and data.login == b'respira.pruebas@example.com' and data.password == b'clave-de-aplicacion-falsa')
ctx = ssl.create_default_context(ssl.Purpose.CLIENT_AUTH); ctx.load_cert_chain(D + '/srv.pem', D + '/srv.key')
c = Controller(Buzon(), hostname='127.0.0.1', port=587, tls_context=ctx, require_starttls=True, authenticator=auth, auth_require_tls=True, server_hostname='localhost')
c.start(); print('SMTP de prueba en 127.0.0.1:587', flush=True)
time.sleep(int(sys.argv[2]) if len(sys.argv) > 2 else 120); c.stop()

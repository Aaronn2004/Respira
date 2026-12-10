# Subir Respira a Plesk

> **Integración local APP-01b (Fase 3.2): no usar esta receta para desplegar esta rama.**
> Se conserva abajo la receta de Aaron para `20edc44`, como referencia histórica.
> Esta integración usa `vendor/` generado desde `composer.lock`, no `lib/PHPMailer/`,
> y necesita almacenamiento privado para limitar `/enlaces`. No se ha desplegado
> ni ejecutado el SQL descrito aquí. Véase [el informe de integración](sprint3/APP-01b_integracion_local.md)
> antes de preparar cualquier paquete; el entorno y la activación requieren revisión del equipo.

Paquete: `_plesk/respira_plesk_correo.zip` (se genera fuera de git). Contiene la carpeta `respira/` con:

| Carpeta | Qué es |
|---|---|
| `respira/api/` | `index.php` y `config.example.php`. **No trae `config.php`**: el de Plesk se queda como está. |
| `respira/logica/` | Las 7 clases PHP (Base, Comunidad, Cuentas, Flota, Logica, Puntos, Simulador). |
| `respira/lib/PHPMailer/` | Librería para enviar correos por SMTP (Gmail). Carpeta nueva. |
| `respira/web/` | La web completa (la misma que la «Versión 1» del prototipo). **No trae `js/config.js`**: el de Plesk (clave de Maps, API_URL y `MOSTRAR_CUENTAS_PRUEBA: true`) se queda como está. |
| `respira/bd/actualizar_nombre_vecino.sql` | Quita `usuario.nombre_vecino`. Solo se importa en phpMyAdmin; no hace falta dejarlo en el servidor. |

## 1. Copia de seguridad

Plesk › Bases de datos › `respira` › **Exportar volcado**. Así se puede volver atrás.

## 2. Subir los archivos

1. Plesk › **Archivos** › entra en `httpdocs`.
2. **Subir** › elige `respira_plesk_correo.zip`.
3. Selecciona el ZIP › **Extraer archivos** › marca **Reemplazar los archivos existentes** › Aceptar.
4. Comprueba que siguen ahí `httpdocs/respira/api/config.php` y `httpdocs/respira/web/js/config.js` (el ZIP no los trae, así que no se tocan).
5. Borra el ZIP y la carpeta `httpdocs/respira/bd` (solo contiene el SQL).

## 3. Base de datos

phpMyAdmin (Plesk › Bases de datos › `respira` › phpMyAdmin) › **Importar** › `actualizar_nombre_vecino.sql`. Hazlo **después** del paso 2.

## 4. Correo y contraseña (envío de correos al dar de alta trabajadores)

1. En la cuenta de Google `nodiarespira@gmail.com`: **Seguridad › Verificación en dos pasos** (actívala) y después **Contraseñas de aplicaciones** › crea una llamada «Respira». Google da 16 letras: esa es la contraseña que va en Plesk, **no** la de la cuenta.
2. Plesk › Archivos › `httpdocs/respira/api/config.php` › **Editar**. Antes del `];` final añade (con tus 16 letras, sin espacios):

```php
    'smtp' => [
        'host'    => 'smtp.gmail.com',
        'puerto'  => 587,
        'usuario' => 'nodiarespira@gmail.com',
        'clave'   => 'LAS_16_LETRAS',
        'nombre'  => 'Respira',
    ],
```

3. Guarda. `config.php` está en `.gitignore`: la contraseña nunca va a GitHub.

## 5. Comprobar

- `https://ablabla.upv.edu.es/respira/api/index.php/estado` → `{"ok":true,…}`.
- Web: entra en el panel como administración › Trabajadores › da de alta a alguien con **un correo tuyo**.
  - «Se ha enviado un correo…» y llega a la bandeja (mira también Spam): funciona.
  - «No se ha podido enviar el correo»: el alta se ha hecho igual. Cambia `'puerto' => 465` en `config.php` y prueba otra vez. Si tampoco, el servidor de la UPV bloquea la salida a Gmail y habría que usar otro servicio (Brevo, Mailgun). El motivo exacto queda en Plesk › Registros (error_log de PHP).
- Abre el enlace del correo, cambia la contraseña y entra en la app con la nueva.

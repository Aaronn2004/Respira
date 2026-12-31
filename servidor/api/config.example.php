<?php
// ==============================================================
// Copia este archivo como config.php EN EL SERVIDOR (Plesk) y rellénalo.
// config.php está en .gitignore: la contraseña NUNCA se sube a git.
// Los datos salen de Plesk › Bases de datos › respira › Usuarios.
// ==============================================================
return [
    'host'    => 'localhost',
    'bd'      => 'respira',
    'usuario' => 'pon_aqui_el_usuario',
    'clave'   => 'pon_aqui_la_contraseña',
    'prefijo' => '',
    // Dirección HTTPS explícita de la web, incluido el subdirectorio.
    // Obligatoria para enviar la confirmación de correo de los vecinos.
    // Solo para el alta de trabajadores es opcional: se usa en los enlaces de los correos
    // (alta de trabajadores). Si se deja
    // vacía, se deduce sola (…/respira/api → …/respira/web/).
    'url_web' => '',
    // APP-01b: /enlaces/{token}, /enlaces/validar y /enlaces/restablecer
    // comparten este mismo almacén. Necesita un directorio ya creado,
    // escribible y FUERA del document root. Sin él responde 503 (fail closed).
    // También se puede definir RESPIRA_ENLACES_LIMITES_DIR; tiene prioridad.
    // La verificación de correo usa otro archivo en el mismo directorio privado.
    // No habilita la recuperación pública. Revisar con el equipo antes de desplegar.
    'enlaces_limites_dir' => '',
    // Mediciones simuladas para que todas las zonas tengan datos (salvo las
    // que enseñan «Sin datos» y «Antiguo»). Se marcan como 'simulado' y los
    // datos reales mandan sobre ellas. false = solo datos reales.
    'simulacion' => true,
    // Opcional. Remitente de los correos (Plesk tiene que poder enviar desde él).
    // 'correo_remitente' => 'no-responder@tu-dominio',
    // SMTP para los correos de alta de trabajadores y confirmación de vecinos.
    // 'clave' es una CONTRASEÑA DE APLICACIÓN de Google (16 letras), no la de la cuenta.
    // Sin este bloque, solo el alta de trabajadores conserva el fallback a mail().
    // 'smtp' => [
    //     'host'    => 'smtp.gmail.com',
    //     'puerto'  => 587,
    //     'usuario' => 'nodiarespira@gmail.com',
    //     'clave'   => 'pon_aqui_la_contraseña_de_aplicación',
    //     'nombre'  => 'Respira',
    // ],
];

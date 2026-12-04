<?php
// Copiar MANUALMENTE fuera del document root. Este ejemplo nunca activa el envío.
// RESPIRA_RECUPERACION_CONFIG apunta a la copia privada; ACTIVA=0 es el interruptor de emergencia.
return [
    'activa' => false,
    'modo' => 'prueba', // prueba: artefactos privados; smtp: envío del worker
    'publico' => '/ruta/ficticia/httpdocs',
    'url' => 'https://respira.example.test/restablecer.html', // página todavía pendiente (Fase 4)
    'limites_dir' => '/ruta/ficticia/privado/limites',
    'cola_dir' => '/ruta/ficticia/privado/cola',
    'prueba_dir' => '/ruta/ficticia/privado/mensajes',
    'bd' => ['host' => 'localhost', 'bd' => 'respira_prueba', 'usuario' => '', 'clave' => '', 'prefijo' => ''],
    'smtp' => [
        'host' => 'smtp.example.test', 'puerto' => 587, 'cifrado' => 'starttls',
        'usuario' => '', 'clave' => '', 'remitente' => '', 'nombre' => 'Respira · Nodia',
        'timeout' => 10,
    ],
];

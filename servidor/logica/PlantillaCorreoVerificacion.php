<?php

/** Correo de alta ciudadana, sin recursos remotos ni datos de sesión. */
final class PlantillaCorreoVerificacion {
    public static function crear(string $enlace): array {
        $asunto = 'Confirma tu correo electrónico en Respira';
        $inicio = 'Te damos la bienvenida a Respira. Confirma tu correo electrónico para poder iniciar sesión.';
        $aviso = 'El enlace caduca en 24 horas y solo se puede usar una vez. Si no te has registrado, ignora este correo.';
        $texto = "$inicio\n\nConfirmar correo:\n$enlace\n\n$aviso\n\nEl equipo de Respira · Nodia";
        $url = htmlspecialchars($enlace, ENT_QUOTES | ENT_SUBSTITUTE, 'UTF-8');
        $html = '<!doctype html><html lang="es"><head><meta charset="utf-8"></head>'
            . '<body style="font-family:Arial,sans-serif;color:#12282B;padding:16px"><h1>' . $asunto . '</h1>'
            . '<p>' . $inicio . '</p><p><a style="display:inline-block;background:#0A6C74;color:#fff;padding:12px 20px;border-radius:8px" href="'
            . $url . '">Confirmar correo</a></p><p>' . $aviso . '</p>'
            . '<p>Si el botón no funciona, copia este enlace en tu navegador:</p>'
            . '<p style="word-break:break-all">' . $url . '</p><p>El equipo de Respira · Nodia</p></body></html>';
        return compact('asunto', 'texto', 'html');
    }
}

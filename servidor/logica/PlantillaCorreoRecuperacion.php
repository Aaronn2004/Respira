<?php
/** Contenido sin imágenes, fuentes remotas ni seguimiento. Paleta de colors.xml. */
final class PlantillaCorreoRecuperacion {
    public static function crear(string $enlace, int $duracionMs): array {
        $minutos = (int) ceil($duracionMs / 60000);
        $escape = function (string $s): string { return htmlspecialchars($s, ENT_QUOTES | ENT_SUBSTITUTE, 'UTF-8'); };
        $caduca = "Este enlace caduca en $minutos minutos y solo puede utilizarse una vez.";
        $aviso = 'Si no has solicitado este cambio, puedes ignorar este correo. Tu contraseña actual seguirá siendo válida.';
        $introduccion = 'Hemos recibido una solicitud para restablecer la contraseña de tu cuenta de Respira.';
        $texto = "Hola,\n\n$introduccion\n\nPulsa el siguiente enlace para establecer una nueva contraseña.\n\n"
            . "Restablecer contraseña:\n$enlace\n\n$caduca\n\n$aviso\n\nUn saludo,\nEl equipo de Respira · Nodia";
        $url = $escape($enlace);
        $html = '<!doctype html><html lang="es"><head><meta charset="utf-8">'
            . '<meta name="viewport" content="width=device-width, initial-scale=1"></head>'
            . '<body style="margin:0;padding:16px;background:#EEF4F4;color:#12282B;font-family:Arial,sans-serif">'
            . '<table role="presentation" style="width:100%;max-width:560px;margin:auto;background:#FFFFFF;border:1px solid #DCE6E6;border-radius:12px"><tr><td style="padding:28px;line-height:1.6">'
            . '<p style="color:#0A6C74;font-size:24px;font-weight:bold;margin-top:0">Respira · Nodia</p>'
            . '<h1 style="font-size:22px">Restablece tu contraseña</h1><p>Hola,</p><p>' . $escape($introduccion) . '</p>'
            . '<p>Pulsa el siguiente enlace para establecer una nueva contraseña.</p>'
            . '<p style="margin:28px 0"><a href="' . $url . '" style="display:inline-block;background:#0A6C74;color:#FFFFFF;padding:12px 20px;border-radius:8px;text-decoration:none;font-weight:bold">Restablecer contraseña</a></p>'
            . '<p>' . $escape($caduca) . '</p><p style="color:#4A5F62">' . $escape($aviso) . '</p>'
            . '<p>Si el botón no funciona, copia este enlace en tu navegador:</p>'
            . '<p style="word-break:break-all;overflow-wrap:anywhere;font-size:13px"><a style="color:#0A6C74" href="' . $url . '">' . $url . '</a></p>'
            . '<p>Un saludo,<br>El equipo de Respira · Nodia</p></td></tr></table></body></html>';
        return ['asunto' => 'Restablece tu contraseña de Respira', 'texto' => $texto, 'html' => $html];
    }
}

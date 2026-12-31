package com.nodia.respira.ui;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** Validación de presentación para claves nuevas. PHP vuelve a validar el registro. */
final class FormularioRegistro {
    enum ErrorClave { VACIA, CORTA, LARGA, NUL, SIN_LETRA_O_DIGITO, CONTIENE_USUARIO }
    enum ErrorConfirmacion { VACIA, DISTINTA }

    private static final Pattern LETRA_ASCII = Pattern.compile("[A-Za-z]");
    private static final Pattern DIGITO_ASCII = Pattern.compile("[0-9]");

    private FormularioRegistro() { }

    static ErrorClave validarClave(String clave, String correo) {
        if (clave.isEmpty()) return ErrorClave.VACIA;
        if (clave.getBytes(StandardCharsets.UTF_8).length > 72) return ErrorClave.LARGA;
        if (clave.indexOf('\0') >= 0) return ErrorClave.NUL;
        if (clave.codePointCount(0, clave.length()) < 10) return ErrorClave.CORTA;
        if (!LETRA_ASCII.matcher(clave).find() || !DIGITO_ASCII.matcher(clave).find()) {
            return ErrorClave.SIN_LETRA_O_DIGITO;
        }

        String direccion = correo.trim();
        int arroba = direccion.indexOf('@');
        String usuario = arroba < 0 ? direccion : direccion.substring(0, arroba);
        if (!usuario.isEmpty() && usuario.length() <= clave.length()
                && minusculasAscii(clave).contains(minusculasAscii(usuario))) {
            return ErrorClave.CONTIENE_USUARIO;
        }
        return null;
    }

    static ErrorConfirmacion validarConfirmacion(String clave, String confirmacion) {
        if (confirmacion.isEmpty()) return ErrorConfirmacion.VACIA;
        return clave.equals(confirmacion) ? null : ErrorConfirmacion.DISTINTA;
    }

    private static String minusculasAscii(String texto) {
        char[] caracteres = texto.toCharArray();
        for (int i = 0; i < caracteres.length; i++) {
            char letra = caracteres[i];
            if (letra >= 'A' && letra <= 'Z') {
                caracteres[i] = (char) (letra + ('a' - 'A'));
            }
        }
        return new String(caracteres);
    }
}

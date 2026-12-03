package com.nodia.respira.ui;

import com.nodia.respira.datos.Reglas;

/** Validación de presentación. No verifica la existencia de cuentas ni solicita recuperaciones. */
public final class FormularioRecuperacion {
    public enum ErrorCorreo { VACIO, FORMATO, LARGO }

    private FormularioRecuperacion() { }

    public static String correoInicial(String texto) { return texto == null ? "" : texto.trim(); }

    public static ErrorCorreo validarCorreo(String texto) {
        String correo = correoInicial(texto);
        if (correo.isEmpty()) return ErrorCorreo.VACIO;
        if (correo.length() > 120) return ErrorCorreo.LARGO;
        return Reglas.esEmail(correo) ? null : ErrorCorreo.FORMATO;
    }
}

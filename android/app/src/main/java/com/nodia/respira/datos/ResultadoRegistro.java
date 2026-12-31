package com.nodia.respira.datos;

import org.json.JSONException;
import org.json.JSONObject;

/** Un alta ciudadana pendiente de verificación, sin datos de sesión. */
public final class ResultadoRegistro {
    public final boolean correoEnviado;

    private ResultadoRegistro(boolean correoEnviado) {
        this.correoEnviado = correoEnviado;
    }

    static ResultadoRegistro deJson(String cuerpo) throws JSONException {
        JSONObject alta = new JSONObject(cuerpo);
        Object correo = alta.opt("correo_enviado");
        if (!"pendiente_verificacion".equals(alta.opt("estado")) || !(correo instanceof Boolean)
                || alta.has("token") || alta.has("usuario")) {
            throw new JSONException("Respuesta de registro incompatible");
        }
        return new ResultadoRegistro((Boolean) correo);
    }
}

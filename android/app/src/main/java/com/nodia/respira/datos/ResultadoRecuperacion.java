package com.nodia.respira.datos;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/** Resultado público. No conserva el cuerpo ni mensajes internos del servidor. */
public final class ResultadoRecuperacion {
    public enum Estado { ACEPTADA, CORREO_INVALIDO, INVALIDA, LIMITADA, NO_DISPONIBLE, CONEXION, TIMEOUT, ERROR }

    public final Estado estado;
    public final long reintentarDesde;

    private ResultadoRecuperacion(Estado estado, long reintentarDesde) {
        this.estado = estado;
        this.reintentarDesde = reintentarDesde;
    }

    static ResultadoRecuperacion deHttp(int codigo, boolean errorCorreo, String retryAfter, long ahora) {
        switch (codigo) {
            case 202: return new ResultadoRecuperacion(Estado.ACEPTADA, 0);
            case 400: return new ResultadoRecuperacion(errorCorreo ? Estado.CORREO_INVALIDO : Estado.INVALIDA, 0);
            case 429: return new ResultadoRecuperacion(Estado.LIMITADA, reintento(retryAfter, ahora));
            case 503: return new ResultadoRecuperacion(Estado.NO_DISPONIBLE, 0);
            case -1: return new ResultadoRecuperacion(Estado.CONEXION, 0);
            case -2: return new ResultadoRecuperacion(Estado.TIMEOUT, 0);
            default: return new ResultadoRecuperacion(Estado.ERROR, 0);
        }
    }

    private static long reintento(String valor, long ahora) {
        if (valor == null) return 0;
        String header = valor.trim();
        try {
            if (header.matches("[0-9]+")) {
                return Math.addExact(ahora, Math.multiplyExact(Long.parseLong(header), 1000));
            }
            return Math.max(0, ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant().toEpochMilli());
        } catch (NumberFormatException | ArithmeticException | DateTimeParseException e) {
            return 0;
        }
    }
}

package com.nodia.respira.datos;

import org.junit.Test;
import static org.junit.Assert.*;
import static com.nodia.respira.datos.ResultadoRecuperacion.Estado.*;

public class ResultadoRecuperacionTest {
    @Test public void separaAceptacionValidacionLimiteYFallos() {
        assertEquals(ACEPTADA, ResultadoRecuperacion.deHttp(202, false, null, 0).estado);
        assertEquals(CORREO_INVALIDO, ResultadoRecuperacion.deHttp(400, true, null, 0).estado);
        assertEquals(INVALIDA, ResultadoRecuperacion.deHttp(400, false, null, 0).estado);
        assertEquals(LIMITADA, ResultadoRecuperacion.deHttp(429, false, null, 0).estado);
        assertEquals(NO_DISPONIBLE, ResultadoRecuperacion.deHttp(503, false, null, 0).estado);
        assertEquals(CONEXION, ResultadoRecuperacion.deHttp(-1, false, null, 0).estado);
        assertEquals(TIMEOUT, ResultadoRecuperacion.deHttp(-2, false, null, 0).estado);
        for (int otro : new int[]{200, 307, 401, 500}) {
            assertEquals(ERROR, ResultadoRecuperacion.deHttp(otro, false, null, 0).estado);
        }
    }

    @Test public void retryAfterUsaSegundosOFechaDelServidor() {
        assertEquals(6000, ResultadoRecuperacion.deHttp(429, false, "5", 1000).reintentarDesde);
        assertEquals(60000, ResultadoRecuperacion.deHttp(429, false, "Thu, 1 Jan 1970 00:01:00 GMT", 0).reintentarDesde);
        for (String invalido : new String[]{null, "", "-1", "abc", "99999999999999999"}) {
            assertEquals(0, ResultadoRecuperacion.deHttp(429, false, invalido, 1000).reintentarDesde);
        }
        assertEquals(0, ResultadoRecuperacion.deHttp(503, false, "5", 1000).reintentarDesde);
    }

    @Test public void destinoSeguroHttpsYExcepcionLoopbackSoloDebug() {
        assertTrue(ApiRespira.destinoRecuperacionValido("https://example.test/api/index.php", false));
        assertTrue(ApiRespira.destinoRecuperacionValido("http://127.0.0.1:19092/api/index.php", true));
        assertFalse(ApiRespira.destinoRecuperacionValido("http://127.0.0.1:19092/api/index.php", false));
        assertFalse(ApiRespira.destinoRecuperacionValido("http://192.0.2.1/api/index.php", true));
        assertFalse(ApiRespira.destinoRecuperacionValido("https://user@example.test/api?x=1", true));
    }
}

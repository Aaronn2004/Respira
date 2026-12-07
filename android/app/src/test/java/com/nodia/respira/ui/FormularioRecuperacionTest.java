package com.nodia.respira.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class FormularioRecuperacionTest {
    @Test public void correoVacioTieneErrorEspecifico() {
        for (String texto : new String[]{null, "", "  ", "\t\n"})
            assertEquals(FormularioRecuperacion.ErrorCorreo.VACIO, FormularioRecuperacion.validarCorreo(texto));
    }

    @Test public void rechazaFormatosInvalidos() {
        for (String texto : new String[]{"sin-arroba", "a@", "@correo.es", "a@@correo.es", "a b@correo.es", "a@correo.e"})
            assertEquals(FormularioRecuperacion.ErrorCorreo.FORMATO, FormularioRecuperacion.validarCorreo(texto));
    }

    @Test public void admiteCorreoSinInferirRolOExistenciaDeCuenta() {
        for (String texto : new String[]{"persona@example.org", "persona+prueba@example.org", "TRABAJADOR@ayto.es",
                "admin@example.org", "  persona@example.org  "})
            assertNull(FormularioRecuperacion.validarCorreo(texto));
    }

    @Test public void conservaCorreoInicialSinCambiarMayusculas() {
        assertEquals("Persona@Example.org", FormularioRecuperacion.correoInicial("  Persona@Example.org  "));
        assertEquals("", FormularioRecuperacion.correoInicial(null));
    }

    @Test public void limiteDeLongitudCoincideConReglasExistentes() {
        String limite = "a".repeat(109) + "@correo.com";
        assertEquals(120, limite.length());
        assertNull(FormularioRecuperacion.validarCorreo(limite));
        assertEquals(FormularioRecuperacion.ErrorCorreo.LARGO, FormularioRecuperacion.validarCorreo("a" + limite));
        assertEquals(FormularioRecuperacion.ErrorCorreo.LARGO,
                FormularioRecuperacion.validarCorreo("ñ".repeat(60) + "@correo.com"));
    }
}

package com.nodia.respira.ui;

import com.nodia.respira.ui.FormularioRegistro.ErrorClave;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class FormularioRegistroTest {
    private static final String CORREO = "persona@example.test";

    @Test public void aceptaAmbasCajasPorSeparadoSinSimbolosObligatorios() {
        assertNull(FormularioRegistro.validarClave("abcd123456", CORREO));
        assertNull(FormularioRegistro.validarClave("ABCD123456", CORREO));
    }

    @Test public void losEspaciosDeLosExtremosCuentanComoParteDeLaClave() {
        assertNull(FormularioRegistro.validarClave(" abcd1234 ", CORREO));
    }

    @Test public void distingueCampoVacioYClavesCortas() {
        assertEquals(ErrorClave.VACIA, FormularioRegistro.validarClave("", CORREO));
        for (String clave : new String[]{"12345678", "abcdefgh", "password", "abcd12345"}) {
            assertEquals(ErrorClave.CORTA, FormularioRegistro.validarClave(clave, CORREO));
        }
    }

    @Test public void cuentaPuntosDeCodigoEnClavesUnicode() {
        assertEquals(ErrorClave.CORTA, FormularioRegistro.validarClave("a1" + "😀".repeat(7), CORREO));
        assertNull(FormularioRegistro.validarClave("a1" + "😀".repeat(8), CORREO));
    }

    @Test public void comprueba72BytesEnUtf8() {
        String limite = "a1" + "é".repeat(35);
        assertNull(FormularioRegistro.validarClave(limite, CORREO));
        assertEquals(ErrorClave.LARGA, FormularioRegistro.validarClave(limite + "x", CORREO));
    }

    @Test public void lasLetrasYDigitosUnicodeNoSustituyenALosAscii() {
        for (String clave : new String[]{"abcdefghij", "1234567890", "é".repeat(9) + "1", "abcdefghij１"}) {
            assertEquals(ErrorClave.SIN_LETRA_O_DIGITO, FormularioRegistro.validarClave(clave, CORREO));
        }
    }

    @Test public void elCaracterNulSeRechaza() {
        assertEquals(ErrorClave.NUL, FormularioRegistro.validarClave("abcd123456\0", CORREO));
    }

    @Test public void comparaLaParteLocalLiteralIgnorandoSoloLaCajaAscii() {
        String clave = "MIPeRsOnA42";
        assertEquals(ErrorClave.CONTIENE_USUARIO, FormularioRegistro.validarClave(clave, " PERSONA@example.test "));
        assertNull(FormularioRegistro.validarClave(clave, "otra@persona.test"));
        assertEquals(ErrorClave.CONTIENE_USUARIO, FormularioRegistro.validarClave("xA.B+C12345", "a.b+c@example.test"));
        assertNull(FormularioRegistro.validarClave("xAxBCCCC123", "a.b+c@example.test"));
        assertNull(FormularioRegistro.validarClave("JOSÉclave42", "josé@example.test"));
        assertNull(FormularioRegistro.validarClave("KIOSCOxyz42", "kiosco@example.test"));
    }
}

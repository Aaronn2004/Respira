package com.nodia.respira.ui;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import com.nodia.respira.datos.ApiRespira;
import com.nodia.respira.datos.ResultadoRecuperacion;

/** Mantiene una petición durante la recreación de la pantalla, sin referencias a vistas. */
public final class SolicitudRecuperacion extends ViewModel {
    static final class Estado {
        final String correo;
        final boolean enviando;
        final ResultadoRecuperacion resultado;

        Estado(String correo, boolean enviando, ResultadoRecuperacion resultado) {
            this.correo = correo;
            this.enviando = enviando;
            this.resultado = resultado;
        }

        boolean permiteEnviar(String actual, long ahora) {
            if (enviando) return false;
            if (resultado == null) return true;
            if (resultado.reintentarDesde > ahora) return false;
            return resultado.estado != ResultadoRecuperacion.Estado.ACEPTADA || !actual.equalsIgnoreCase(correo);
        }
    }

    interface Emisor {
        void solicitar(String correo, ApiRespira.Listo<ResultadoRecuperacion> hecho);
    }

    private final MutableLiveData<Estado> estado = new MutableLiveData<>(new Estado("", false, null));
    private boolean cerrado;

    LiveData<Estado> observar() { return estado; }
    Estado actual() { return estado.getValue(); }

    void enviar(String correo, Emisor emisor) {
        if (cerrado || !actual().permiteEnviar(correo, System.currentTimeMillis())) return;
        Estado pendiente = new Estado(correo, true, null);
        estado.setValue(pendiente);
        emisor.solicitar(correo, resultado -> {
            if (!cerrado && actual() == pendiente) estado.setValue(new Estado(correo, false, resultado));
        });
    }

    @Override protected void onCleared() {
        cerrado = true;
    }
}

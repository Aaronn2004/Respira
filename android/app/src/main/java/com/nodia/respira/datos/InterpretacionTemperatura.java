package com.nodia.respira.datos;

import com.nodia.respira.datos.DetalleRecorrido.SerieMedida;
import com.nodia.respira.datos.DetalleRecorrido.Lectura;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// La escala de Respira orienta sobre el calor observado. Los avisos oficiales usan otros criterios.
public final class InterpretacionTemperatura {
    private static final Magnitud TEMP = Magnitud.TEMP;

    private InterpretacionTemperatura() { }

    public static String media(SerieMedida serie) {
        String valor = TEMP.formatear(serie.media);
        // Evita que una media justo por debajo del umbral se muestre como si lo hubiera alcanzado.
        if (TEMP.nivel(Double.valueOf(valor)) != TEMP.nivel(serie.media)) {
            return "< " + valor;
        }
        return valor;
    }

    public static String texto(SerieMedida serie) {
        int total = serie.lecturas.size();
        if (total == 0) return "No hay temperaturas para valorar el recorrido.";
        Nivel nivel = TEMP.nivel(serie.media);
        String inicio = total == 1
                ? "Solo hay una lectura de " + media(serie) + " °C. Es de nivel "
                        + nivel.nombre.toLowerCase(Locale.ROOT) + " y describe ese punto del paseo."
                : "La media de " + media(serie) + " °C corresponde al nivel "
                        + nivel.nombre.toLowerCase(Locale.ROOT) + " de Respira. " + reparto(serie);
        String consejo;
        if (total == 1) {
            consejo = "Para saber cómo fue el resto del recorrido, comprueba que el sensor esté "
                    + "al alcance del móvil y que se hayan enviado las lecturas pendientes.";
            if (nivel == Nivel.MEDIO) {
                consejo += " Si vuelves a pasar por ese punto con una temperatura parecida, "
                        + "busca sombra, lleva agua y reduce el ritmo si notas cansancio.";
            }
        } else if (nivel == Nivel.ALTO) {
            consejo = "Con este calor, caminar durante mucho tiempo o a ritmo intenso puede provocar "
                    + "deshidratación y agotamiento. Si se repiten estas condiciones, evita esta ruta "
                    + "y otras igual de calurosas. Elige un paseo más corto y con sombra a primera hora "
                    + "o al atardecer. Lleva agua y descansa en un lugar fresco.";
        } else if (nivel == Nivel.MEDIO) {
            consejo = "El calor puede hacerse más intenso al caminar deprisa o al sol. Para repetir "
                    + "la ruta, busca calles con sombra, lleva agua y reduce el ritmo si notas cansancio. "
                    + "Si vas a caminar mucho tiempo, reserva una pausa en un lugar fresco.";
        } else {
            consejo = "En conjunto, las lecturas indican poco calor. Si vuelves en condiciones "
                    + "parecidas, puedes mantener un ritmo cómodo. Lleva agua si el paseo es largo "
                    + "y comprueba la previsión si cambias de hora.";
        }
        if (serie.picoAislado()) {
            return inicio + "\n\n" + consejo + "\n\n" + notaPuntual(serie);
        }
        if (serie.altas > 0 && (nivel != Nivel.ALTO || total == 1)) {
            String tramo = total == 1 ? "ese punto" : serie.picos.size() == 1
                    ? "el tramo señalado en la gráfica" : "los tramos señalados en la gráfica";
            consejo += "\n\nEl calor intenso puede causar mareos y agotamiento. Si vuelve a hacer "
                    + "tanto calor, evita " + tramo + " y busca una alternativa con sombra.";
        }
        if (serie.altas > 0) {
            consejo += "\n\nSi alguien se desorienta o pierde el conocimiento por el calor, llama al 112.";
        }
        return inicio + "\n\n" + consejo;
    }

    private static String notaPuntual(SerieMedida serie) {
        Lectura pico = serie.picos.get(0);
        int i = serie.lecturas.indexOf(pico);
        Lectura siguiente = serie.lecturas.get(i + 1);
        long intervalo = siguiente.momento - pico.momento;
        String cuando = intervalo == 60_000 ? "Un minuto después"
                : intervalo == 120_000 ? "Dos minutos después" : "En la siguiente lectura";
        String cambio = siguiente.valor == serie.lecturas.get(i - 1).valor ? "volvió a" : "bajó a";
        return "A las " + ResumenRecorrido.hora(Instant.ofEpochMilli(pico.momento).toString())
                + " se registraron " + grados(pico.valor) + ". " + cuando + ", la temperatura "
                + cambio + " " + grados(siguiente.valor) + ". Con una sola lectura alta, "
                + "es pronto para recomendarte otra ruta.";
    }

    private static String grados(double valor) {
        String texto = TEMP.formatear(valor);
        return (texto.endsWith(".0") ? texto.substring(0, texto.length() - 2) : texto.replace('.', ',')) + " °C";
    }

    private static String reparto(SerieMedida serie) {
        List<String> niveles = new ArrayList<>();
        if (serie.bajas > 0) niveles.add(serie.bajas + " de nivel bajo");
        if (serie.medias > 0) niveles.add(serie.medias + " de nivel medio");
        if (serie.altas > 0) niveles.add(serie.altas + " de nivel alto");
        if (niveles.size() == 1) return "Las " + serie.lecturas.size() + " lecturas estuvieron en ese nivel.";
        String ultima = niveles.remove(niveles.size() - 1);
        return "De las " + serie.lecturas.size() + " lecturas, hubo " + String.join(", ", niveles)
                + " y " + ultima + ".";
    }
}

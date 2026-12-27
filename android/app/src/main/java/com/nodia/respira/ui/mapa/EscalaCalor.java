package com.nodia.respira.ui.mapa;

import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Nivel;

/** Tres tramos de igual longitud en la leyenda, con cortes fijos por magnitud. */
public final class EscalaCalor {
    public final Magnitud magnitud;

    public String umbral(double valor) {
        return magnitud == Magnitud.O3 ? magnitud.formatear(valor)
                : java.math.BigDecimal.valueOf(valor).stripTrailingZeros().toPlainString();
    }

    private final int[] colores;
    private final double minimo;
    private final double maximo;

    public EscalaCalor(Magnitud magnitud, int bajo, int medio, int alto) {
        this.magnitud = magnitud;
        double ancho = magnitud.limiteAlto - magnitud.limiteMedio;
        minimo = Math.max(magnitud.rangoMin, magnitud.limiteMedio - 2 * ancho);
        maximo = magnitud.limiteAlto + ancho;
        colores = new int[]{0xff2964ce, 0xff12bcca, bajo, 0xffebce43, medio, 0xffef762e, alto};
    }

    public int color(double valor) {
        Nivel nivel = magnitud.nivel(valor);
        double medio = magnitud.limiteMedio;
        double alto = magnitud.limiteAlto;
        if (nivel == Nivel.BAJO) return tramo(0, 4, (valor - minimo) / (medio - minimo));
        if (nivel == Nivel.MEDIO) return tramo(4, 2, (valor - medio) / (alto - medio));
        return tramo(6, 1, (valor - alto) / (maximo - alto));
    }

    public int colorLeyenda(double posicion) {
        double tramo = posicion * 3;
        double medio = magnitud.limiteMedio;
        double alto = magnitud.limiteAlto;
        if (tramo < 1) return color(minimo + tramo * (medio - minimo));
        if (tramo < 2) return color(medio + (tramo - 1) * (alto - medio));
        return color(alto + (tramo - 2) * (maximo - alto));
    }

    private int tramo(int base, int segmentos, double fraccion) {
        double paso = segmentos * Math.max(0, Math.min(1, fraccion));
        int segmento = Math.min(segmentos - 1, (int) paso);
        int indice = base + segmento;
        double peso = paso - segmento;
        int rgb = 0xff000000;
        for (int bit = 0; bit <= 16; bit += 8) {
            int a = (colores[indice] >> bit) & 255;
            int b = indice == 6 ? a * 4 / 5 : (colores[indice + 1] >> bit) & 255;
            rgb |= (int) Math.round(a + (b - a) * peso) << bit;
        }
        return rgb;
    }
}

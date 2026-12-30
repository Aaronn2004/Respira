package com.nodia.respira.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.TypedValue;
import android.view.View;

import com.nodia.respira.R;
import com.nodia.respira.datos.DetalleRecorrido.Lectura;
import com.nodia.respira.datos.DetalleRecorrido.SerieMedida;
import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Nivel;

// Cada punto ocupa su instante real. Los huecos en la recepción quedan en blanco.
final class GraficaRecorrido extends View {
    private final SerieMedida serie;
    private final Paint pintura = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path linea = new Path();
    private final float dp;
    private final long inicio, fin;
    private final double minimo, maximo;
    private float izquierda, derecha, arriba, abajo;

    GraficaRecorrido(Context contexto, SerieMedida serie) {
        super(contexto);
        this.serie = serie;
        dp = getResources().getDisplayMetrics().density;
        pintura.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12, getResources().getDisplayMetrics()));
        inicio = serie.lecturas.get(0).momento;
        fin = serie.lecturas.get(serie.lecturas.size() - 1).momento;
        Magnitud m = serie.magnitud;
        minimo = Math.min(serie.minimo, m.limiteMedio);
        maximo = Math.max(serie.maximo, m.limiteAlto);
        setContentDescription("Evolución de " + m.nombre + " entre las " + ZonaActivity.hora(inicio, false)
                + " y las " + ZonaActivity.hora(fin, false) + ". " + serie.lecturas.size() + " mediciones.");
    }

    @Override protected void onMeasure(int ancho, int alto) {
        setMeasuredDimension(MeasureSpec.getSize(ancho), Ui.dp(getContext(), 172) + Math.round(pintura.getTextSize()));
    }

    private float x(long instante) {
        if (fin == inicio) return (izquierda + derecha) / 2;
        return izquierda + (derecha - izquierda) * (instante - inicio) / (fin - inicio);
    }

    private float y(double valor) {
        return abajo - (float) ((valor - minimo) / (maximo - minimo)) * (abajo - arriba);
    }

    @Override protected void onDraw(Canvas canvas) {
        Magnitud m = serie.magnitud;
        float texto = pintura.getTextSize();
        izquierda = 16 * dp + Math.max(pintura.measureText(m.formatear(m.limiteMedio)),
                pintura.measureText(m.formatear(m.limiteAlto))) + 10 * dp;
        derecha = getWidth() - 16 * dp;
        arriba = 14 * dp + texto / 2;
        abajo = getHeight() - 22 * dp - texto;
        if (derecha <= izquierda) return;

        pintura.setStyle(Paint.Style.FILL);
        pintura.setTextAlign(Paint.Align.RIGHT);
        for (Nivel nivel : new Nivel[]{Nivel.MEDIO, Nivel.ALTO}) {
            double limite = nivel == Nivel.MEDIO ? m.limiteMedio : m.limiteAlto;
            float altura = y(limite);
            pintura.setColor(Ui.color(getContext(), nivel.color));
            pintura.setStrokeWidth(dp);
            canvas.drawLine(izquierda, altura, derecha, altura, pintura);
            pintura.setColor(Ui.color(getContext(), R.color.tinta_2));
            float etiqueta = altura + texto / 3;
            if (y(m.limiteMedio) - y(m.limiteAlto) < texto * 1.3f) {
                etiqueta += nivel == Nivel.MEDIO ? texto * 0.7f : -texto * 0.7f;
            }
            canvas.drawText(m.formatear(limite), izquierda - 8 * dp, etiqueta, pintura);
        }

        linea.reset();
        Lectura anterior = null;
        for (Lectura lectura : serie.lecturas) {
            float cx = x(lectura.momento), cy = y(lectura.valor);
            if (anterior == null || serie.hayHueco(lectura, anterior)) linea.moveTo(cx, cy);
            else linea.lineTo(cx, cy);
            anterior = lectura;
        }
        pintura.setStyle(Paint.Style.STROKE);
        pintura.setStrokeJoin(Paint.Join.ROUND);
        pintura.setStrokeWidth(2 * dp);
        pintura.setColor(Ui.color(getContext(), R.color.primario));
        canvas.drawPath(linea, pintura);

        pintura.setStyle(Paint.Style.FILL);
        for (Lectura lectura : serie.lecturas) {
            canvas.drawCircle(x(lectura.momento), y(lectura.valor), 2 * dp, pintura);
        }
        boolean aislado = serie.picoAislado();
        pintura.setColor(Ui.color(getContext(), aislado ? R.color.tinta_2 : Nivel.ALTO.color));
        for (Lectura pico : serie.picos) {
            canvas.drawCircle(x(pico.momento), y(pico.valor), (aislado ? 3 : 5) * dp, pintura);
        }

        pintura.setColor(Ui.color(getContext(), R.color.tinta_2));
        float eje = getHeight() - 8 * dp;
        pintura.setTextAlign(inicio == fin ? Paint.Align.CENTER : Paint.Align.LEFT);
        canvas.drawText(ZonaActivity.hora(inicio, false), x(inicio), eje, pintura);
        if (inicio != fin) {
            pintura.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(ZonaActivity.hora(fin, false), derecha, eje, pintura);
        }
    }
}

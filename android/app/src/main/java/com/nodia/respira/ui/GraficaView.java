package com.nodia.respira.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;

import com.nodia.respira.R;
import com.nodia.respira.datos.Magnitud;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

// ==============================================================
// GraficaView: evolución de una magnitud con bandas de nivel.
// Huecos cortos (hasta 2 h) que el servidor aproxima: línea de puntos.
// Huecos largos (null y sin aproximación): franja gris, «sin datos».
// Interacción: tocar o deslizar en horizontal elige un punto y enseña su
// hora y su valor exactos; pellizcar amplía o reduce el tramo visible.
// Desde la pantalla: ampliar(), desplazar() y verTodo().
// ==============================================================
// --------------------------------------------------------------
// class GraficaView
// # Gráfica que distingue observaciones, simulaciones y aproximaciones.
// # View <--- GraficaView
// # Proyecciones lógicas de interfaz; se omiten mecanismos de Android.
// Entorno = { densidad: R, tema: Text }
// Atributos = Map[Text, Text]
// Lienzo = { ancho: R, alto: R }
// Escala = { minimo: R, maximo: R, altura: R }
// --------------------------------------------------------------
public class GraficaView extends View {

    private static final int MIN_VISIBLES = 4;
    private static final DateTimeFormatter FMT_HORA = DateTimeFormatter.ofPattern("HH:mm", new Locale("es", "ES"));
    private static final DateTimeFormatter FMT_DIA = DateTimeFormatter.ofPattern("EEE d", new Locale("es", "ES"));
    private static final DateTimeFormatter FMT_MOMENTO = DateTimeFormatter.ofPattern("d MMM, HH:mm", new Locale("es", "ES"));

    private Double[] datos = new Double[0];
    private Double[] aprox = new Double[0];
    private String[] origen;
    private Magnitud magnitud = Magnitud.O3;
    private boolean dia = true;
    private long desde = 0, paso = 0;          // ms del inicio de la serie y del tramo (0: sin horas)
    private int va = 0, vb = -1;               // tramo visible [va, vb]
    private Integer sel = null;                // punto elegido
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ScaleGestureDetector escala;
    private final int umbralToque;
    private float downX, downY;
    private boolean horizontal;
    private Runnable alCambiar;
    private double minimoEscala, maximoEscala;   // las bandas de nivel no se salen de la gráfica

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + c: Entorno
    //       -->
    //           GraficaView() -->
    // --------------------------------------------------------------
    public GraficaView(Context c) {
        this(c, null);
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + c: Entorno, a: Atributos
    //       -->
    //           GraficaView() -->
    // --------------------------------------------------------------
    public GraficaView(Context c, AttributeSet a) {
        super(c, a);
        umbralToque = ViewConfiguration.get(c).getScaledTouchSlop();
        escala = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                ampliarEn(d.getScaleFactor(), indiceEn(d.getFocusX()));
                return true;
            }
        });
        setFocusable(true);
    }

    // --------------------------------------------------------------
    // # Una aproximación ausente o de distinta longitud se representa con huecos.
    // # effects: actualiza la interfaz Android
    // + datos: [ (R | Ausente) ], aprox: [ (R | Ausente) ], origen: [ Text ], m: Magnitud, dia: B
    //       -->
    //           mostrar() -->
    // --------------------------------------------------------------
    public void mostrar(Double[] datos, Double[] aprox, String[] origen, Magnitud m, boolean dia) {
        this.origen = origen;
        this.datos = datos;
        this.aprox = aprox == null || aprox.length != datos.length ? new Double[datos.length] : aprox;
        this.magnitud = m;
        this.dia = dia;
        va = 0;
        vb = datos.length - 1;
        sel = null;
        describir();
        invalidate();
    }

    // Horas de la serie (GET /zonas/{id}/serie: «desde» y «paso_ms»). Sin ellas, el eje usa etiquetas fijas.
    public void tiempos(long desdeMs, long pasoMs) {
        desde = desdeMs;
        paso = pasoMs;
        invalidate();
    }

    // Avisa a la pantalla cuando cambia el zoom o el punto elegido (para activar sus botones).
    public void alCambiar(Runnable r) {
        alCambiar = r;
    }

    public boolean ampliada() {
        return va > 0 || vb < datos.length - 1;
    }

    // --------------------------------------------------------------
    // # effects: cambia el tramo visible y repinta
    // + factor: R (> 1 amplía, < 1 reduce)
    // --------------------------------------------------------------
    public void ampliar(double factor) {
        ampliarEn(factor, sel != null ? sel : (va + vb) / 2);
    }

    // --------------------------------------------------------------
    // # effects: mueve el tramo visible medio ancho hacia atrás (-1) o hacia delante (+1)
    // --------------------------------------------------------------
    public void desplazar(int sentido) {
        int vis = vb - va + 1, d = Math.max(1, vis / 2) * sentido;
        va = Math.max(0, Math.min(datos.length - vis, va + d));
        vb = va + vis - 1;
        cambiado();
    }

    public void verTodo() {
        va = 0;
        vb = datos.length - 1;
        cambiado();
    }

    private void ampliarEn(double factor, int centro) {
        if (datos.length < 2 || factor <= 0) return;
        int vis = vb - va + 1;
        int n = (int) Math.round(Math.max(MIN_VISIBLES, Math.min(datos.length, vis / factor)));
        va = Math.max(0, Math.min(datos.length - n, centro - n / 2));
        vb = va + n - 1;
        cambiado();
    }

    private void cambiado() {
        if (sel != null && (sel < va || sel > vb)) sel = null;
        describir();
        invalidate();
        if (alCambiar != null) alCambiar.run();
    }

    // ---------------- geometría ----------------
    private float x0() { return Ui.dp(getContext(), 40); }
    private float dcha() { return getWidth() - Ui.dp(getContext(), 8); }

    private float x(int i) {
        int vis = Math.max(1, vb - va);
        return x0() + (i - va) * (dcha() - x0()) / vis;
    }

    private int indiceEn(float px) {
        int vis = Math.max(1, vb - va);
        int i = Math.round(va + (px - x0()) / (dcha() - x0()) * vis);
        return Math.max(va, Math.min(vb, i));
    }

    // ---------------- toque ----------------
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (datos.length < 2) return false;
        escala.onTouchEvent(e);
        if (e.getPointerCount() > 1) {                       // pellizco: la página no debe moverse
            getParent().requestDisallowInterceptTouchEvent(true);
            horizontal = true;
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                horizontal = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = Math.abs(e.getX() - downX), dy = Math.abs(e.getY() - downY);
                if (!horizontal && dx > umbralToque && dx > dy) {   // deslizar en horizontal: recorrer puntos
                    horizontal = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (horizontal && !escala.isInProgress()) elegir(indiceEn(e.getX()));
                return true;
            case MotionEvent.ACTION_UP:
                if (!horizontal && Math.abs(e.getX() - downX) < umbralToque && Math.abs(e.getY() - downY) < umbralToque) {
                    elegir(indiceEn(e.getX()));
                    performClick();
                }
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            case MotionEvent.ACTION_CANCEL:
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void elegir(int i) {
        if (sel != null && sel == i) return;
        sel = i;
        describir();
        announceForAccessibility(textoPunto(i));
        invalidate();
        if (alCambiar != null) alCambiar.run();
    }

    private Double valorEn(int i) {
        return datos[i] != null ? datos[i] : aprox[i];
    }

    // Hora del tramo y valor exacto, como en la web
    public String textoPunto(int i) {
        Double v = valorEn(i);
        String cuando = paso > 0 ? momento(desde + i * paso) + " – " + FMT_HORA.format(zona(desde + (i + 1) * paso)) : "Tramo " + (i + 1);
        if (v == null) return cuando + ": sin datos";
        String tipo = datos[i] == null ? "aproximado" : simulado(i) ? "simulado" : "medido";
        return cuando + ": " + magnitud.formatear(v) + " " + magnitud.unidad + " · " + magnitud.nivel(v).nombre + " · " + tipo;
    }

    private void describir() {
        setContentDescription("Gráfica de " + magnitud.nombre + (ampliada() ? ", ampliada" : "")
                + (sel != null ? ". " + textoPunto(sel) : ". Toca un punto para ver su valor; pellizca para ampliar."));
    }

    private static java.time.ZonedDateTime zona(long ms) {
        return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault());
    }

    private static String momento(long ms) {
        return FMT_MOMENTO.format(zona(ms));
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + w: Z, h: Z
    //       -->
    //           onMeasure() -->
    // --------------------------------------------------------------
    @Override
    protected void onMeasure(int w, int h) {
        int ancho = MeasureSpec.getSize(w);
        setMeasuredDimension(ancho, Ui.dp(getContext(), 230));
    }

    // --------------------------------------------------------------
    // # Las aproximaciones no sustituyen los valores observados ni unen huecos largos.
    // # effects: actualiza la interfaz Android
    // + canvas: Lienzo
    //       -->
    //           onDraw() -->
    // --------------------------------------------------------------
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (datos.length < 2) {
            return;
        }
        if (vb < va || vb >= datos.length) {
            va = 0;
            vb = datos.length - 1;
        }
        Context c = getContext();
        float w = getWidth(), h = getHeight();
        float x0 = x0(), y0 = h - Ui.dp(c, 24), arriba = Ui.dp(c, 10), dcha = dcha();

        // escala vertical con lo que se ve (al ampliar, la gráfica se ajusta al tramo)
        double mn = Double.MAX_VALUE, mx = -Double.MAX_VALUE;
        for (int i = va; i <= vb; i++) {
            Double v = valorEn(i);
            if (v != null) {
                mn = Math.min(mn, v);
                mx = Math.max(mx, v);
            }
        }
        if (mn == Double.MAX_VALUE) {
            for (Double v : datos) {
                if (v != null) {
                    mn = Math.min(mn, v);
                    mx = Math.max(mx, v);
                }
            }
        }
        if (mn == Double.MAX_VALUE) {
            return;
        }
        // Escala centrada en los datos (como la web): el umbral de encima solo entra si está cerca.
        // Así una zona en Bajo se ve verde, como en el mapa, y no domina una franja naranja vacía.
        double lo = mn, hi = mx;
        Double umbral = hi < magnitud.limiteMedio ? Double.valueOf(magnitud.limiteMedio)
                : hi < magnitud.limiteAlto ? Double.valueOf(magnitud.limiteAlto) : null;
        boolean cerca = umbral != null && umbral - hi <= Math.max(hi - lo, Math.abs(hi) * 0.1) * 0.35;
        double techo = cerca ? umbral : hi;
        double rango = techo - lo != 0 ? techo - lo : (Math.abs(techo) * 0.2 != 0 ? Math.abs(techo) * 0.2 : 1);
        mn = lo - rango * 0.12;
        if (magnitud != Magnitud.TEMP) mn = Math.max(0, mn);
        mx = techo + rango * 0.12;
        final double min = mn, max = mx;
        java.util.function.DoubleUnaryOperator Y = v -> y0 - (v - min) / (max - min) * (y0 - arriba);
        minimoEscala = min;
        maximoEscala = max;
        java.util.function.IntToDoubleFunction X = this::x;
        int desdeI = Math.max(0, va - 1), hastaI = Math.min(datos.length - 1, vb + 1);

        // bandas de nivel
        banda(canvas, x0, dcha, Y, min, magnitud.limiteMedio, Ui.color(c, R.color.nivel_bajo_suave));
        banda(canvas, x0, dcha, Y, magnitud.limiteMedio, magnitud.limiteAlto, Ui.color(c, R.color.nivel_medio_suave));
        banda(canvas, x0, dcha, Y, magnitud.limiteAlto, max, Ui.color(c, R.color.nivel_alto_suave));

        // umbrales
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Ui.dp(c, 1));
        p.setColor(Ui.color(c, R.color.tinta_3));
        p.setPathEffect(new DashPathEffect(new float[]{Ui.dp(c, 4), Ui.dp(c, 4)}, 0));
        Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        txt.setColor(Ui.color(c, R.color.tinta_3));
        txt.setTextSize(Ui.dp(c, 10));
        txt.setTextAlign(Paint.Align.RIGHT);
        for (double t : new double[]{magnitud.limiteMedio, magnitud.limiteAlto}) {
            if (t > min && t < max) {
                float y = (float) Y.applyAsDouble(t);
                canvas.drawLine(x0, y, dcha, y, p);
                canvas.drawText(magnitud.formatear(t), x0 - Ui.dp(c, 4), y + Ui.dp(c, 4), txt);
            }
        }
        p.setPathEffect(null);

        canvas.save();
        canvas.clipRect(x0, 0, dcha, h);   // al ampliar, lo de fuera del tramo no se pinta

        // huecos sin datos
        Paint gris = new Paint();
        gris.setColor(Ui.color(c, R.color.superficie_2));
        txt.setTextAlign(Paint.Align.CENTER);
        float medioTramo = (float) ((X.applyAsDouble(va + 1) - X.applyAsDouble(va)) / 2);
        int ini = -1;
        for (int i = desdeI; i <= hastaI + 1; i++) {
            boolean hueco = i <= hastaI && datos[i] == null && aprox[i] == null;
            if (hueco && ini < 0) {
                ini = i;
            } else if (!hueco && ini >= 0) {
                float a = (float) X.applyAsDouble(ini), b = (float) X.applyAsDouble(i - 1);
                canvas.drawRect(a - medioTramo, arriba, b + medioTramo, y0, gris);
                if (b - a > Ui.dp(c, 50)) {
                    canvas.drawText("sin datos", (a + b) / 2, y0 / 2, txt);
                }
                ini = -1;
            }
        }

        // línea
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Ui.dp(c, 2.4f));
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(Ui.color(c, R.color.primario));
        DashPathEffect trazoSimulado = new DashPathEffect(new float[]{Ui.dp(c, 8), Ui.dp(c, 4)}, 0);
        for (int i = desdeI; i <= hastaI; i++) {
            if (datos[i] == null) continue;
            float xi = (float) X.applyAsDouble(i), y = (float) Y.applyAsDouble(datos[i]);
            if (i > 0 && datos[i - 1] != null) {
                p.setPathEffect(simulado(i) || simulado(i - 1) ? trazoSimulado : null);
                canvas.drawLine((float) X.applyAsDouble(i - 1), (float) Y.applyAsDouble(datos[i - 1]), xi, y, p);
            } else if (i == datos.length - 1 || datos[i + 1] == null) {
                p.setPathEffect(null);
                canvas.drawCircle(xi, y, Ui.dp(c, 2), p);
            }
        }
        p.setPathEffect(null);

        // huecos cortos aproximados: de punto real a punto real, en línea de puntos
        p.setStrokeWidth(Ui.dp(c, 2f));
        p.setPathEffect(new DashPathEffect(new float[]{Ui.dp(c, 2), Ui.dp(c, 4)}, 0));
        for (int i = desdeI; i <= hastaI; i++) {
            if (aprox[i] == null || datos[i] != null) {
                continue;
            }
            int a = i - 1;
            int b = i;
            while (b < datos.length && datos[b] == null && aprox[b] != null) {
                b++;
            }
            Path pa = new Path();
            if (a >= 0 && datos[a] != null) {
                pa.moveTo((float) X.applyAsDouble(a), (float) Y.applyAsDouble(datos[a]));
            } else {
                pa.moveTo((float) X.applyAsDouble(i), (float) Y.applyAsDouble(aprox[i]));
            }
            for (int k = i; k < b; k++) {
                pa.lineTo((float) X.applyAsDouble(k), (float) Y.applyAsDouble(aprox[k]));
            }
            if (b < datos.length && datos[b] != null) {
                pa.lineTo((float) X.applyAsDouble(b), (float) Y.applyAsDouble(datos[b]));
            }
            canvas.drawPath(pa, p);
            i = b - 1;
        }
        p.setPathEffect(null);

        Double ultimo = datos[datos.length - 1];
        if (ultimo != null && vb == datos.length - 1) {
            p.setStyle(Paint.Style.FILL);
            canvas.drawCircle((float) X.applyAsDouble(datos.length - 1), (float) Y.applyAsDouble(ultimo), Ui.dp(c, 5), p);
        }

        // punto elegido: línea vertical y marca
        if (sel != null && sel >= va && sel <= vb) {
            float xs = (float) X.applyAsDouble(sel);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Ui.dp(c, 1.5f));
            p.setColor(Ui.color(c, R.color.tinta_2));
            canvas.drawLine(xs, arriba, xs, y0, p);
            Double v = valorEn(sel);
            if (v != null) {
                float ys = (float) Y.applyAsDouble(v);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.color(c, R.color.superficie));
                canvas.drawCircle(xs, ys, Ui.dp(c, 7), p);
                p.setColor(Ui.color(c, R.color.primario));
                canvas.drawCircle(xs, ys, Ui.dp(c, 5), p);
            }
        }
        canvas.restore();

        // eje X con las horas reales del tramo visible
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Ui.dp(c, 1));
        p.setColor(Ui.color(c, R.color.linea));
        canvas.drawLine(x0, y0, dcha, y0, p);
        String[] et;
        if (paso > 0) {
            et = new String[5];
            long t0 = desde + va * paso, t1 = desde + (vb + 1) * paso;
            boolean horas = dia || (t1 - t0) <= 36L * 3600000L;
            for (int k = 0; k < 5; k++) {
                long t = t0 + (t1 - t0) * k / 4;
                et[k] = k == 4 && vb == datos.length - 1 ? "ahora" : (horas ? FMT_HORA : FMT_DIA).format(zona(t));
            }
        } else {
            et = dia ? new String[]{"00:00", "06:00", "12:00", "18:00", "ahora"} : new String[]{"lun", "mié", "vie", "dom", "hoy"};
        }
        for (int i = 0; i < et.length; i++) {
            txt.setTextAlign(i == 0 ? Paint.Align.LEFT : i == et.length - 1 ? Paint.Align.RIGHT : Paint.Align.CENTER);
            canvas.drawText(et[i], x0 + i * (dcha - x0) / 4, h - Ui.dp(c, 6), txt);
        }

        // recuadro con la hora y el valor exactos del punto elegido
        if (sel != null && sel >= va && sel <= vb) {
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setTextSize(Ui.dp(c, 12));
            t.setColor(Ui.color(c, R.color.tinta));
            String[] lineas = textoPunto(sel).split(": ", 2);
            float ancho = 0;
            for (String l : lineas) ancho = Math.max(ancho, t.measureText(l));
            float pad = Ui.dp(c, 8), alto = lineas.length * Ui.dp(c, 16) + pad * 2 - Ui.dp(c, 4);
            float xs = (float) X.applyAsDouble(sel);
            float bx = Math.max(x0, Math.min(dcha - ancho - pad * 2, xs - (ancho + pad * 2) / 2));
            RectF r = new RectF(bx, arriba, bx + ancho + pad * 2, arriba + alto);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.color(c, R.color.superficie));
            canvas.drawRoundRect(r, Ui.dp(c, 8), Ui.dp(c, 8), p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Ui.dp(c, 1));
            p.setColor(Ui.color(c, R.color.linea));
            canvas.drawRoundRect(r, Ui.dp(c, 8), Ui.dp(c, 8), p);
            t.setTextAlign(Paint.Align.LEFT);
            for (int k = 0; k < lineas.length; k++) {
                t.setFakeBoldText(k == lineas.length - 1);
                canvas.drawText(lineas[k], bx + pad, arriba + pad + Ui.dp(c, 12) + k * Ui.dp(c, 16), t);
            }
        }
    }

    // --------------------------------------------------------------
    // - i: N
    //       -->
    //           simulado() <--
    //       <--
    //   resultado: B
    // --------------------------------------------------------------
    private boolean simulado(int i) {
        return origen != null && i < origen.length && "simulado".equals(origen[i]);
    }

    // --------------------------------------------------------------
    // # effects: dibuja una banda sobre el lienzo recibido
    // - canvas: Lienzo, x0: R, x1: R, Y: Escala, a: R, b: R, color: Z
    //       -->
    //           banda() --x
    // --------------------------------------------------------------
    private void banda(Canvas canvas, float x0, float x1, java.util.function.DoubleUnaryOperator Y,
                       double a, double b, int color) {
        float ya = (float) Y.applyAsDouble(Math.max(a, minimoEscala)), yb = (float) Y.applyAsDouble(Math.min(b, maximoEscala));
        if (yb < ya) {
            Paint f = new Paint();
            f.setColor(color);
            canvas.drawRect(x0, yb, x1, ya, f);
        }
    }
}

package com.nodia.respira.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.FrameLayout;
import android.view.View;

import java.util.DoubleSummaryStatistics;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.button.MaterialButton;
import com.nodia.respira.datos.DatosDemo;
import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Nivel;
import com.nodia.respira.datos.Reglas;
import com.nodia.respira.datos.Repositorio;
import com.nodia.respira.datos.Salud;
import com.nodia.respira.datos.Serie;
import com.nodia.respira.datos.Zona;

// ==============================================================
// Zona: valores actuales, media de 24 h, efectos si hay nivel Medio/Alto
// y evolución en 24 h / 7 días (con huecos cortos aproximados,
// alertas y picos).
// ==============================================================
// --------------------------------------------------------------
// class ZonaActivity
// # Detalle de zona, series, estadísticas y alertas.
// # AppCompatActivity <--- ZonaActivity
// # Proyecciones lógicas de interfaz; se omiten mecanismos de Android.
// Entorno = { densidad: R, tema: Text }
// Vista = { contenido: Text, visible: B, habilitada: B }
// EstadoPantalla = Map[Text, Text | Z | R | B | Ausente]
// --------------------------------------------------------------
public class ZonaActivity extends AppCompatActivity {

    public static final String EXTRA_ZONA = "zona";

    private Repositorio repo;
    private Zona zona;
    private Magnitud magnitud = Magnitud.O3;
    private boolean dia = true;
    private LinearLayout c;
    private String zonaId;
    private Serie serieServidor;      // la última serie pedida a la API
    private boolean falloSerie;
    private int generacionSerie;
    private String claveSerie;        // de qué zona, magnitud y periodo es
    private EstadoGraficaZona estadoGrafica;
    private GraficaView graficaActual;
    private Serie serieGrafica;
    private String claveGrafica;

    // --------------------------------------------------------------
    // # effects: abre la pantalla de destino
    // + ctx: Entorno, zonaId: Text
    //       -->
    //           abrir() --x
    // --------------------------------------------------------------
    public static void abrir(Context ctx, String zonaId) {
        ctx.startActivity(new Intent(ctx, ZonaActivity.class).putExtra(EXTRA_ZONA, zonaId));
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + savedInstanceState: EstadoPantalla | Ausente
    //       -->
    //           onCreate() -->
    // --------------------------------------------------------------
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        estadoGrafica = new androidx.lifecycle.ViewModelProvider(this).get(EstadoGraficaZona.class);
        if (savedInstanceState != null) {
            magnitud = Magnitud.valueOf(savedInstanceState.getString("graficaMagnitud", Magnitud.O3.name()));
            dia = savedInstanceState.getBoolean("graficaDia", true);
        }
        repo = Repositorio.obtener(this);
        zonaId = getIntent().getStringExtra(EXTRA_ZONA);
        String clave = zonaId + ":" + magnitud.id + ":" + (dia ? "24h" : "7d");
        if (clave.equals(estadoGrafica.clave)) {
            claveSerie = clave;
            serieServidor = estadoGrafica.serie;
        }
        zona = repo.zona(zonaId);
        if (zona == null) {
            finish();
            return;
        }
        c = Ui.pantalla(this, zona.nombre);
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz
    // +
    //   onResume() -->
    // --------------------------------------------------------------
    @Override
    protected void onResume() {
        super.onResume();
        if (zona != null) {
            pintar();
        }
    }

    // --------------------------------------------------------------
    // # La generación descarta respuestas de una selección anterior; el resumen excluye aproximaciones.
    // # effects: lee el repositorio, solicita la serie y actualiza la interfaz
    // -
    //   pintar() -->
    // --------------------------------------------------------------
    private void pintar() {
        conservarGrafica();
        graficaActual = null;
        Zona actual = repo.zona(zonaId);   // las zonas se renuevan al leer la API
        if (actual != null) {
            zona = actual;
        }
        c.removeAllViews();
        String estado = zona.estado();
        Ui.texto(c, zona.tipoTexto() + " · " + zona.numMediciones + " mediciones en la última hora",
                13, false, com.nodia.respira.R.color.tinta_3);
        LinearLayout valores = Ui.tarjeta(c);
        for (Magnitud m : Magnitud.values()) Ui.datoZona(valores, zona, m);

        // media de las últimas 24 h (la da el servidor)
        if (!Reglas.ESTADO_SIN_DATOS.equals(estado)) {
            StringBuilder m24 = new StringBuilder();
            for (Magnitud m : Magnitud.values()) {
                Double v = zona.media24h(m);
                if (v != null) {
                    m24.append(m24.length() == 0 ? "" : " · ").append(m.abreviatura).append(" ")
                            .append(m.formatear(v)).append(" ").append(m.unidad);
                }
            }
            if (m24.length() > 0) {
                agregarMedia24h(valores, m24.toString());
            }
        }

        // efectos en la salud de lo que esté en Medio o Alto
        if (!Reglas.ESTADO_SIN_DATOS.equals(estado)) {
            for (Salud.Efecto ef : Salud.EFECTOS) {
                Double v = zona.valor(ef.magnitud);
                if (v == null || ef.magnitud.nivel(v) == Nivel.BAJO || ef.magnitud.nivel(v) == Nivel.NINGUNO) {
                    continue;
                }
                Nivel n = ef.magnitud.nivel(v);
                if (!Reglas.ESTADO_OK.equals(zona.estado(ef.magnitud))
                        || !"real".equals(zona.dato(ef.magnitud).origen)) continue;
                Ui.aviso(c, ef.nombre + " en nivel " + n.nombre + " en la escala de Respira. "
                        + ef.hacer + " Más sensibles: " + String.join(", ", ef.peorPara) + ".", n);
            }
            Ui.boton(c, "Efectos en la salud", Ui.BOTON_TEXTO, v -> startActivity(new Intent(this, EfectosActivity.class)));
        }

        if (zona.esParque()) {
            boolean fav = repo.esFavorito(zona.id);
            Ui.boton(c, fav ? "★ Guardado en Mis parques" : "☆ Guardar parque", fav ? Ui.BOTON_LLENO : Ui.BOTON_BORDE, v -> {
                repo.alternarFavorito(zona.id);
                pintar();
            });
            Ui.boton(c, "🔔 " + (repo.alerta(zona.id) == null ? "Crear alerta" : "Editar alerta"), Ui.BOTON_BORDE,
                    v -> AlertaActivity.abrir(this, zona.id));
        }

        Ui.etiqueta(c, "Evolución");
        ChipGroup chips = new ChipGroup(this);
        chips.setSingleSelection(true);
        chips.setSelectionRequired(true);
        for (Magnitud m : Magnitud.values()) {
            Chip chip = new Chip(this, null, com.google.android.material.R.attr.chipStyle);
            chip.setText(m.nombre);
            chip.setCheckable(true);
            chip.setChecked(m == magnitud);
            chip.setOnClickListener(v -> {
                magnitud = m;
                pintar();
            });
            chips.addView(chip);
        }
        c.addView(chips);

        MaterialButtonToggleGroup periodo = new MaterialButtonToggleGroup(this);
        periodo.setSingleSelection(true);
        periodo.setSelectionRequired(true);
        MaterialButton b24 = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b24.setText("24 horas");
        b24.setId(android.view.View.generateViewId());
        MaterialButton b7 = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b7.setText("7 días");
        b7.setId(android.view.View.generateViewId());
        periodo.addView(b24, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        periodo.addView(b7, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        periodo.check(dia ? b24.getId() : b7.getId());
        periodo.addOnButtonCheckedListener((g, id, marcado) -> {
            if (marcado && (id == b24.getId()) != dia) {
                dia = id == b24.getId();
                pintar();
            }
        });
        c.addView(periodo);

        String periodoElegido = dia ? "24h" : "7d";
        Serie serie;
        if (repo.datosReales()) {
            final String clave = zona.id + ":" + magnitud.id + ":" + periodoElegido;
            if (!clave.equals(claveSerie)) {
                claveSerie = clave;
                serieServidor = null;
                falloSerie = false;
                int solicitud = ++generacionSerie;
                repo.serie(zona.id, magnitud, periodoElegido, datos -> {
                    if (solicitud == generacionSerie && !isFinishing() && !isDestroyed()) {
                        serieServidor = datos;
                        falloSerie = datos == null;
                        pintar();
                    }
                });
            }
            if (falloSerie) {
                Ui.vacio(c, "No se pudo cargar la evolución", "Comprueba la conexión e inténtalo de nuevo.",
                        "Reintentar", v -> { claveSerie = null; pintar(); });
                return;
            }
            if (serieServidor == null) {
                Ui.nota(c, "Cargando la evolución desde el servidor…");
                return;
            }
            serie = serieServidor;
        } else {
            Double[] demo = DatosDemo.serie(zona, magnitud, periodoElegido);
            long hasta = System.currentTimeMillis();
            long pasoMs = dia ? 30 * 60000L : 3 * 3600000L;
            serie = new Serie(demo, null, hasta - demo.length * pasoMs, hasta, pasoMs);
            Ui.nota(c, "Datos de demostración: no hay conexión con el servidor. Horario de ejemplo relativo a este momento.");
        }
        if (java.util.Arrays.stream(serie.valores).allMatch(java.util.Objects::isNull)) {
            Ui.vacio(c, "Sin mediciones disponibles", "Elige otra magnitud u otro periodo para consultar la evolución.", null, null);
            return;
        }
        LinearLayout card = Ui.tarjeta(c);
        GraficaView g = new GraficaView(this);
        g.mostrar(serie, magnitud);
        LinearLayout cabecera = new LinearLayout(this);
        card.addView(cabecera);
        TextView resolucion = Ui.texto(cabecera, PresentacionGrafica.resolucion(serie.pasoMs), 14, true,
                com.nodia.respira.R.color.tinta);
        resolucion.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        MaterialButton ayuda = Ui.boton(cabecera, "ⓘ", Ui.BOTON_TEXTO, v -> mostrarAyudaGrafica());
        ayuda.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 48), -2));
        ayuda.setPadding(0, 0, 0, 0);
        ayuda.setMinHeight(Ui.dp(this, 48));
        ayuda.setContentDescription("Información de la gráfica y cómo consultarla");
        String avisoOrigen = PresentacionGrafica.avisoOrigen(serie);
        if (!avisoOrigen.isEmpty()) Ui.nota(card, avisoOrigen);
        if (java.util.Arrays.stream(serie.aprox).anyMatch(java.util.Objects::nonNull))
            Ui.nota(card, "Puntos: interpolaciones, no mediciones.");
        if (java.util.Arrays.stream(serie.valores).anyMatch(java.util.Objects::isNull))
            Ui.nota(card, "Hay intervalos sin mediciones.");
        agregarControlesGrafica(card, g);
        FrameLayout capa = new FrameLayout(this);
        capa.setClipChildren(true);
        capa.addView(g, new FrameLayout.LayoutParams(-1, -2));
        card.addView(capa, new LinearLayout.LayoutParams(-1, -2));
        MaterialButton expandir = Ui.boton(card, "Mostrar horas de eventos", Ui.BOTON_TEXTO, v -> {
            g.expandirReferencias(!g.referenciasExpandidas());
        });
        expandir.setMinHeight(Ui.dp(this, 48));
        LinearLayout referencias = new LinearLayout(this);
        referencias.setOrientation(LinearLayout.VERTICAL);
        referencias.setVisibility(View.GONE);
        card.addView(referencias);
        TextView pagina = Ui.texto(referencias, "", 12, false, com.nodia.respira.R.color.tinta_3);
        pagina.setMinLines(2);
        LinearLayout controles = new LinearLayout(this);
        controles.setOrientation(LinearLayout.HORIZONTAL);
        referencias.addView(controles);
        MaterialButton anterior = Ui.boton(controles, "Anterior", Ui.BOTON_TEXTO, v -> g.cambiarReferencias(-1));
        MaterialButton siguiente = Ui.boton(controles, "Siguiente", Ui.BOTON_TEXTO, v -> g.cambiarReferencias(1));
        anterior.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        siguiente.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        anterior.setContentDescription("Grupo anterior de horas de eventos");
        siguiente.setContentDescription("Grupo siguiente de horas de eventos");
        g.alCambiarReferencias((actualPagina, total) -> {
            expandir.setVisibility(serie.picos.isEmpty() && serie.alertas.isEmpty() ? View.GONE : View.VISIBLE);
            expandir.setText(g.referenciasExpandidas() ? "Ocultar horas de eventos" : "Mostrar horas de eventos");
            expandir.setContentDescription(expandir.getText());
            referencias.setVisibility(g.referenciasExpandidas() ? View.VISIBLE : View.GONE);
            // Reserva de controles según la serie completa: no cambia de altura durante un pan.
            controles.setVisibility(serie.picos.size() + 2L * serie.alertas.size() > 2 ? View.VISIBLE : View.GONE);
            pagina.setText(total == 0 ? "No hay eventos en la ventana visible."
                    : total > 1 ? "Horas de eventos · grupo " + (actualPagina + 1) + " de " + total
                    : "Horas de eventos · A: alerta · P: pico");
            anterior.setEnabled(actualPagina > 0);
            siguiente.setEnabled(actualPagina + 1 < total);
        });
        new TarjetaDetalleGrafica(card, capa, g, magnitud);
        graficaActual = g;
        serieGrafica = serie;
        claveGrafica = zona.id + ":" + magnitud.id + ":" + periodoElegido;
        estadoGrafica.restaurar(claveGrafica, serie, g);

        // mínimo, media y máximo: solo con lo medido (lo aproximado no cuenta)
        DoubleSummaryStatistics resumen = new DoubleSummaryStatistics();
        for (Double v : serie.valores) if (v != null) resumen.accept(v);
        boolean vacio = resumen.getCount() == 0;
        LinearLayout stats = Ui.tarjeta(c);
        Ui.nota(stats, "Estadísticas del periodo completo: " + (dia ? "24 horas" : "7 días") + ". No cambian con el zoom.");
        mostrarEstadistica(stats, "Mínimo", serie.conResumen ? serie.minimo : vacio ? null : resumen.getMin());
        mostrarEstadistica(stats, "Media", serie.conResumen ? serie.media : vacio ? null : resumen.getAverage());
        mostrarEstadistica(stats, "Máximo", serie.conResumen ? serie.maximo : vacio ? null : resumen.getMax());

        if (serieServidor != null) {
            Ui.etiqueta(c, "Alertas y picos");
            LinearLayout ev = Ui.tarjeta(c);
            if (serie.alertas.isEmpty() && serie.picos.isEmpty() && serie.avisos.isEmpty()) {
                Ui.nota(ev, "No hay alertas ni picos en este periodo.");
            }
            for (int i = 0; i < serie.alertas.size(); i++) {
                Serie.Evento a = serie.alertas.get(i);
                Nivel nv = Nivel.desdeId(a.nivel);
                evento(ev, a, "A" + (i + 1) + " · En " + nv.nombre + " " + franja(a.desde, a.hasta), "Máximo ", nv);
            }
            for (GraficaHistorica.Pico pico : GraficaHistorica.picos(serie)) {
                Serie.Evento p = pico.evento;
                evento(ev, p, "Pico " + pico.etiqueta + " · " + hora(p.desde, true), "", magnitud.nivel(p.valor));
            }
            for (Serie.Evento a : serie.avisos) {
                evento(ev, a, "Aviso emitido · " + hora(a.desde, true), "", magnitud.nivel(a.valor));
            }
        }

        Ui.nota(c, getString(com.nodia.respira.R.string.nota_privacidad_mapa));
    }

    // Controles de navegación locales: no solicitan series ni recalculan estadísticas.
    private void agregarControlesGrafica(LinearLayout card, GraficaView grafica) {
        LinearLayout fila = new LinearLayout(this);
        fila.setOrientation(LinearLayout.HORIZONTAL);
        fila.setGravity(android.view.Gravity.CENTER_VERTICAL);
        card.addView(fila);
        TextView visible = Ui.nota(card, "Vista visible: periodo completo");
        visible.setMinLines(2); // Reserva espacio para que el rango no desplace la gráfica al ampliar.
        TextView aumento = Ui.texto(fila, "1.0×", 13, true, com.nodia.respira.R.color.tinta);
        aumento.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        MaterialButton menos = Ui.boton(fila, "−", Ui.BOTON_TEXTO, v -> grafica.zoomConBoton(.5));
        MaterialButton mas = Ui.boton(fila, "+", Ui.BOTON_TEXTO, v -> grafica.zoomConBoton(2));
        menos.setContentDescription("Reducir gráfica");
        mas.setContentDescription("Ampliar gráfica");
        for (MaterialButton b : new MaterialButton[]{menos, mas}) {
            b.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 48), -2));
            b.setPadding(0, 0, 0, 0);
            b.setMinHeight(Ui.dp(this, 48));
        }
        MaterialButton restaurar = Ui.boton(card, "Restablecer vista", Ui.BOTON_TEXTO, v -> grafica.restablecerVista());
        restaurar.setContentDescription("Restablecer vista completa");
        restaurar.setMinHeight(Ui.dp(this, 48));
        grafica.alCambiarVentana(ventana -> {
            String rango = ventana == null ? "Horario no disponible"
                    : "Vista: " + PresentacionGrafica.franja(ventana.visibleDesde(), ventana.visibleHasta());
            if (!rango.contentEquals(visible.getText())) visible.setText(rango);
            String zoom = String.format(java.util.Locale.US, "%.1f×", ventana == null ? 1 : ventana.aumento());
            if (!zoom.contentEquals(aumento.getText())) aumento.setText(zoom);
            aumento.setContentDescription("Zoom " + zoom);
            restaurar.setEnabled(ventana != null && !ventana.esCompleta());
            menos.setEnabled(ventana != null && !ventana.esCompleta());
            mas.setEnabled(ventana != null && ventana.duracionVisible() > ventana.duracionMinima());
        });
    }

    /** Corrección local: el resumen largo ya no consume todo el ancho de una fila con peso. */
    static void agregarMedia24h(LinearLayout padre, String valor) {
        LinearLayout bloque = new LinearLayout(padre.getContext());
        bloque.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(padre.getContext(), 16);
        bloque.setPadding(p, 0, p, p);
        padre.addView(bloque, new LinearLayout.LayoutParams(-1, -2));
        Ui.texto(bloque, "Media de las últimas 24 h", 14, false, com.nodia.respira.R.color.tinta_2);
        Ui.texto(bloque, valor, 16, true, com.nodia.respira.R.color.tinta);
    }

    private void mostrarAyudaGrafica() {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Cómo leer la gráfica")
                .setMessage("La línea muestra medias por intervalo. P1–P3 son picos de lecturas individuales: "
                        + "pueden superar la curva de medias. A1–An identifican las alertas de la lista.\n\n"
                        + "Las bandas horizontales verde, amarilla y roja indican niveles Bajo, Medio y Alto. "
                        + "Las franjas verticales cálidas indican intervalos de alerta Alto; sus extremos proceden del servidor.\n\n"
                        + "Trazo discontinuo: datos simulados. La consulta indica el origen disponible, "
                        + "incluido mixto o desconocido. Puntos: aproximaciones por interpolación, no lecturas reales. "
                        + "Huecos grises: sin mediciones, nunca cero.\n\n"
                        + "Amplía con dos dedos o con +/−. Arrastra horizontalmente cuando esté ampliada. "
                        + "Arrastra verticalmente para recorrer la página. Restablecer vista recupera todo el periodo. "
                        + "El zoom solo separa los datos existentes; no obtiene más mediciones.\n\n"
                        + "Toca puntos, picos, franjas o sus horas para consultarlos. Si coinciden, elige un candidato. "
                        + "Consultar datos / alternativas permite acceder también con TalkBack. "
                        + "Ver detalle conserva segundos y UTC. Horario: Europe/Madrid. "
                        + "Las estadísticas siempre corresponden al periodo completo.")
                .setPositiveButton("Entendido", null).show();
    }

    private void conservarGrafica() {
        if (graficaActual != null) estadoGrafica.guardar(claveGrafica, serieGrafica, graficaActual);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        conservarGrafica();
        out.putString("graficaMagnitud", magnitud.name());
        out.putBoolean("graficaDia", dia);
        super.onSaveInstanceState(out);
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // - tarjeta: Vista, titulo: Text, valor: R | Ausente
    //       -->
    //           mostrarEstadistica() <--
    // --------------------------------------------------------------
    private void mostrarEstadistica(LinearLayout tarjeta, String titulo, Double valor) {
        Ui.valor(tarjeta, titulo, valor == null ? "—" : magnitud.formatear(valor) + " " + magnitud.unidad);
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // - lista: Vista, evento: Serie.Evento, titulo: Text, prefijo: Text, nivel: Nivel
    //       -->
    //           evento() <--
    // --------------------------------------------------------------
    private void evento(LinearLayout lista, Serie.Evento evento, String titulo, String prefijo, Nivel nivel) {
        String origen = "simulado".equals(evento.origen) ? " · Simulado" : "";
        LinearLayout fila = Ui.fila(lista, titulo, prefijo + magnitud.formatear(evento.valor)
                + " " + magnitud.unidad + origen, null);
        Ui.insignia(fila, nivel.nombre, nivel);
    }

    // ms --> hora() --> "lun 9 14:30" | "14:30"
    private static final java.time.format.DateTimeFormatter FMT_HORA = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
    private static final java.time.format.DateTimeFormatter FMT_DIA = java.time.format.DateTimeFormatter.ofPattern("EEE d HH:mm", new java.util.Locale("es", "ES"));

    // --------------------------------------------------------------
    // # Usa la misma zona horaria española que el eje de la gráfica.
    // + ms: DateTime, conDia: B
    //       -->
    //           hora() --x
    //       <--
    //   resultado: Text
    // --------------------------------------------------------------
    public static String hora(long ms, boolean conDia) {
        java.time.ZonedDateTime t = java.time.Instant.ofEpochMilli(ms).atZone(GraficaHistorica.ZONA);
        String texto = (conDia ? FMT_DIA : FMT_HORA).format(t);
        return GraficaHistorica.ZONA.getRules().getValidOffsets(t.toLocalDateTime()).size() > 1
                ? texto + " " + t.getOffset().getId() : texto;
    }

    // --------------------------------------------------------------
    // # Usa la misma zona horaria española que el eje de la gráfica.
    // + desde: DateTime, hasta: DateTime
    //       -->
    //           franja() --x
    //       <--
    //   resultado: Text
    // --------------------------------------------------------------
    static String franja(long desde, long hasta) {
        java.time.ZoneId z = GraficaHistorica.ZONA;
        boolean mismoDia = java.time.Instant.ofEpochMilli(desde).atZone(z).toLocalDate()
                .equals(java.time.Instant.ofEpochMilli(hasta).atZone(z).toLocalDate());
        return hora(desde, true) + " – " + (mismoDia ? hora(hasta, false) : hora(hasta, true));
    }
}

package com.nodia.respira.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.nodia.respira.R;
import com.nodia.respira.datos.Nivel;
import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Reglas;
import com.nodia.respira.datos.Zona;

// ==============================================================
// Ui: piezas de interfaz reutilizables (tarjetas, filas, avisos...).
// Las pantallas de listas se construyen con estas piezas en código
// en lugar de un XML por pantalla: así se "repintan" igual que en
// el prototipo cuando cambian los datos.
// ==============================================================
// --------------------------------------------------------------
// class Ui
// # Piezas comunes de las pantallas y formularios.
// # Proyecciones lógicas de interfaz; se omiten mecanismos de Android.
// Entorno = { densidad: R, tema: Text }
// Vista = { contenido: Text, visible: B, habilitada: B }
// Pantalla = { contenido: Vista, destino: Text }
// Disposicion = { ancho: Z, alto: Z, margen_superior: Z }
// ResultadoAccion = Completada | Fallo{ mensaje: Text, campos: Map[Text, Text] }
// Dato = Text | Z | R | B | Ausente
// --------------------------------------------------------------
public final class Ui {

    public static final int BOTON_LLENO = 0;

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + tarjeta: Vista, zona: Zona, magnitud: Magnitud
    //       -->
    //           datoZona() --x
    // --------------------------------------------------------------
    public static void datoZona(LinearLayout tarjeta, Zona zona, Magnitud magnitud) {
        Zona.Dato dato = zona.dato(magnitud);
        String estado = zona.estado(magnitud);
        Double valor = zona.valor(magnitud);
        Nivel nivel = magnitud.nivel(valor);
        String titulo = (dato.temperaturaDirecta ? "Temperatura DHT11" : magnitud.nombre)
                + (valor == null ? "" : " · " + magnitud.formatear(valor) + " " + magnitud.unidad);
        String detalle = null;
        String etiqueta = nivel.nombre;
        if (valor == null) {
            etiqueta = "Sin datos";
        } else if ("estimado".equals(estado)) {
            etiqueta = "Estimado";
            detalle = "Nivel " + nivel.nombre.toLowerCase(java.util.Locale.ROOT);
        } else {
            if (Reglas.ESTADO_ANTIGUO.equals(estado)) etiqueta = "Antiguo";
            String momento = dato.momento > 0 ? ZonaActivity.hora(dato.momento, true) : Reglas.haceTexto(zona.haceMin);
            detalle = ("simulado".equals(dato.origen) ? "Dato simulado · " : "Última medición · ") + momento;
            if (Reglas.ESTADO_ANTIGUO.equals(estado)) detalle += " · Nivel " + nivel.nombre.toLowerCase(java.util.Locale.ROOT);
        }
        LinearLayout fila = fila(tarjeta, titulo, detalle, null);
        insignia(fila, etiqueta, Reglas.ESTADO_OK.equals(estado) ? nivel : Nivel.NINGUNO);
    }
    public static final int BOTON_BORDE = 1;
    public static final int BOTON_TEXTO = 2;

    // --------------------------------------------------------------
    // -
    //   Ui() --x
    // --------------------------------------------------------------
    private Ui() { }

    // --------------------------------------------------------------
    // # effects: lee la densidad o los colores de los recursos Android
    // + c: Entorno, v: R
    //       -->
    //           dp() --x
    //       <--
    //   resultado: Z
    // --------------------------------------------------------------
    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    // --------------------------------------------------------------
    // # effects: lee la densidad o los colores de los recursos Android
    // + c: Entorno, res: N
    //       -->
    //           color() --x
    //       <--
    //   resultado: Z
    // --------------------------------------------------------------
    public static int color(Context c, int res) {
        return ContextCompat.getColor(c, res);
    }

    // --------------------------------------------------------------
    // # Se conserva el padding inicial para no acumular las barras en cada actualización.
    // # effects: actualiza la interfaz Android
    // + vista: Vista, arriba: B, abajo: B
    //       -->
    //           insets() --x
    // --------------------------------------------------------------
    public static void insets(View vista, boolean arriba, boolean abajo) {
        final int l = vista.getPaddingLeft(), t = vista.getPaddingTop();
        final int r = vista.getPaddingRight(), b = vista.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(vista, (v, w) -> {
            Insets i = w.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(l + i.left, t + (arriba ? i.top : 0), r + i.right, b + (abajo ? i.bottom : 0));
            return w;
        });
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + a: Pantalla, titulo: Text
    //       -->
    //           pantalla() --x
    //       <--
    //   resultado: Vista
    // --------------------------------------------------------------
    public static LinearLayout pantalla(AppCompatActivity a, String titulo) {
        LinearLayout raiz = new LinearLayout(a);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setBackgroundColor(color(a, R.color.fondo));

        MaterialToolbar barra = new MaterialToolbar(a);
        barra.setTitle(titulo);
        barra.setNavigationIcon(R.drawable.ic_atras);
        barra.setNavigationContentDescription("Atrás");
        barra.setNavigationOnClickListener(v -> a.getOnBackPressedDispatcher().onBackPressed());
        raiz.addView(barra, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        LinearLayout contenido = columna(a);
        scroll.addView(contenido);
        raiz.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        insets(raiz, true, true);
        a.setContentView(raiz);
        return contenido;
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + c: Entorno
    //       -->
    //           columna() --x
    //       <--
    //   resultado: Vista
    // --------------------------------------------------------------
    public static LinearLayout columna(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, 16);
        l.setPadding(p, dp(c, 8), p, dp(c, 24));
        return l;
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // - c: Entorno, arriba: Z
    //       -->
    //           separado() --x
    //       <--
    //   resultado: Disposicion
    // --------------------------------------------------------------
    private static LinearLayout.LayoutParams separado(Context c, int arriba) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, arriba);
        return lp;
    }

    // ---------- textos ----------
    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + padre: Vista, s: Text, sp: R, negrita: B, colorRes: Z
    //       -->
    //           texto() --x
    //       <--
    //   resultado: Vista
    // --------------------------------------------------------------
    // Roboto Medium (500): los títulos jerarquizan con tamaño y color, no con negrita
    public static final Typeface MEDIA = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    public static TextView texto(ViewGroup padre, String s, float sp, boolean negrita, int colorRes) {
        Context c = padre.getContext();
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color(c, colorRes));
        if (negrita) {
            t.setTypeface(MEDIA);
        }
        padre.addView(t, separado(c, 8));
        return t;
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + padre: Vista, s: Text
    //       -->
    //           titulo() --x
    //       <--
    //   resultado: Vista
    // --------------------------------------------------------------
    public static TextView titulo(ViewGroup padre, String s) {
        return texto(padre, s, 24, true, R.color.tinta);
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + padre: Vista, s: Text
    //       -->
    //           parrafo() --x
    //       <--
    //   resultado: Vista
    // --------------------------------------------------------------
    public static TextView parrafo(ViewGroup padre, String s) {
        return texto(padre, s, 15, false, R.color.tinta_2);
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + padre: Vista, s: Text
    //       -->
    //           nota() --x
    //       <--
    //   resultado: Vista
    // --------------------------------------------------------------
    public static TextView nota(ViewGroup padre, String s) {
        TextView t = texto(padre, s, 13, false, R.color.tinta_3);
        ((LinearLayout.LayoutParams) t.getLayoutParams()).topMargin = dp(padre.getContext(), 12);
        return t;
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + padre: Vista, s: Text
    //       -->
    //           etiqueta() --x
    //       <--
    //   resultado: Vista
    // --------------------------------------------------------------
    public static TextView etiqueta(ViewGroup padre, String s) {
        TextView t = texto(padre, s, 14, false, R.color.tinta_2);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        ((LinearLayout.LayoutParams) t.getLayoutParams()).topMargin = dp(padre.getContext(), 18);
        return t;
    }

    // ---------- tarjetas y filas ----------
    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + padre: Vista
    //       -->
    //           tarjeta() --x
    //       <--
    //   resultado: Vista
    // --------------------------------------------------------------
    public static LinearLayout tarjeta(ViewGroup padre) {
        Context c = padre.getContext();
        MaterialCardView card = new MaterialCardView(c);
        card.setRadius(dp(c, 16));
        card.setCardElevation(0);
        card.setStrokeColor(color(c, R.color.linea));
        card.setStrokeWidth(dp(c, 1));
        card.setCardBackgroundColor(color(c, R.color.superficie));
        LinearLayout dentro = new LinearLayout(c);
        dentro.setOrientation(LinearLayout.VERTICAL);
        card.addView(dentro);
        padre.addView(card, separado(c, 12));
        return dentro;
    }

    // Fila pulsable: título, subtítulo opcional y ">" a la derecha
    // --------------------------------------------------------------
    // # effects: actualiza la interfaz y registra la acción del usuario
    // + padre: Vista, titulo: Text, sub: Text
    //       -->
    //           fila() --x
    //       <--
    //   resultado: Vista
    // --------------------------------------------------------------
    public static LinearLayout fila(ViewGroup padre, String titulo, String sub, View.OnClickListener al) {
        Context c = padre.getContext();
        LinearLayout f = new LinearLayout(c);
        f.setOrientation(LinearLayout.HORIZONTAL);
        f.setGravity(Gravity.CENTER_VERTICAL);
        int p = dp(c, 16);
        f.setPadding(p, dp(c, 14), p, dp(c, 14));
        f.setMinimumHeight(dp(c, 56));

        LinearLayout textos = new LinearLayout(c);
        textos.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(c);
        t.setText(titulo);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setTextColor(color(c, R.color.tinta));
        t.setTypeface(MEDIA);
        textos.addView(t);
        if (sub != null) {
            TextView s = new TextView(c);
            s.setText(sub);
            s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            s.setTextColor(color(c, R.color.tinta_2));
            textos.addView(s);
        }
        f.addView(textos, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        if (al != null) {
            TextView flecha = new TextView(c);
            flecha.setText("›");
            flecha.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
            flecha.setTextColor(color(c, R.color.tinta_3));
            f.addView(flecha);
            TypedValue fondo = new TypedValue();
            c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, fondo, true);
            f.setBackgroundResource(fondo.resourceId);
            f.setOnClickListener(al);
        }
        padre.addView(f);
        return f;
    }

    // Fila de valor: "etiqueta ........ valor"
    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + padre: Vista, etiqueta: Text, valor: Text
    //       -->
    //           valor() --x
    // --------------------------------------------------------------
    public static void valor(ViewGroup padre, String etiqueta, String valor) {
        LinearLayout f = fila(padre, etiqueta, null, null);
        TextView e = (TextView) ((LinearLayout) f.getChildAt(0)).getChildAt(0);
        e.setTypeface(Typeface.DEFAULT);
        TextView v = new TextView(padre.getContext());
        v.setText(valor);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        v.setTypeface(MEDIA);
        v.setFontFeatureSettings("tnum");
        v.setTextColor(color(padre.getContext(), R.color.tinta));
        f.addView(v);
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + padre: Vista, txt: Text, n: Nivel
    //       -->
    //           insignia() --x
    //       <--
    //   resultado: Vista
    // --------------------------------------------------------------
    public static TextView insignia(ViewGroup padre, String txt, Nivel n) {
        Context c = padre.getContext();
        TextView t = new TextView(c);
        t.setText(txt);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        t.setTypeface(MEDIA);
        t.setTextColor(color(c, n == Nivel.NINGUNO ? R.color.tinta_2 : n.color));
        GradientDrawable fondo = new GradientDrawable();
        fondo.setCornerRadius(dp(c, 999));
        fondo.setColor(color(c, n.colorSuave));
        t.setBackground(fondo);
        t.setPadding(dp(c, 10), dp(c, 3), dp(c, 10), dp(c, 3));
        padre.addView(t);
        return t;
    }

    // Aviso de color (ok / atención / error)
    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + padre: Vista, txt: Text, n: Nivel
    //       -->
    //           aviso() --x
    //       <--
    //   resultado: Vista
    // --------------------------------------------------------------
    public static TextView aviso(ViewGroup padre, String txt, Nivel n) {
        Context c = padre.getContext();
        TextView t = new TextView(c);
        t.setText(txt);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setTextColor(color(c, R.color.tinta));
        GradientDrawable fondo = new GradientDrawable();
        fondo.setCornerRadius(dp(c, 14));
        fondo.setColor(color(c, n.colorSuave));
        fondo.setStroke(dp(c, 1), color(c, n.color));
        t.setBackground(fondo);
        int p = dp(c, 14);
        t.setPadding(p, p, p, p);
        padre.addView(t, separado(c, 12));
        return t;
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz y registra la acción del usuario
    // + padre: Vista, txt: Text, estilo: N
    //       -->
    //           boton() --x
    //       <--
    //   resultado: Vista
    // --------------------------------------------------------------
    public static MaterialButton boton(ViewGroup padre, String txt, int estilo, View.OnClickListener al) {
        Context c = padre.getContext();
        int attr = estilo == BOTON_BORDE ? com.google.android.material.R.attr.materialButtonOutlinedStyle
                : estilo == BOTON_TEXTO ? androidx.appcompat.R.attr.borderlessButtonStyle
                : com.google.android.material.R.attr.materialButtonStyle;
        MaterialButton b = new MaterialButton(c, null, attr);
        b.setText(txt);
        b.setAllCaps(false);
        b.setMinHeight(dp(c, 52));
        b.setOnClickListener(al);
        padre.addView(b, separado(c, 10));
        return b;
    }

    // Estado vacío: título + texto + botón opcional
    // --------------------------------------------------------------
    // # effects: actualiza la interfaz y registra la acción del usuario
    // + padre: Vista, titulo: Text, texto: Text, boton: Text
    //       -->
    //           vacio() --x
    // --------------------------------------------------------------
    public static void vacio(ViewGroup padre, String titulo, String texto, String boton, View.OnClickListener al) {
        LinearLayout c = tarjeta(padre);
        int p = dp(padre.getContext(), 20);
        c.setPadding(p, p, p, p);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView t = texto(c, titulo, 19, true, R.color.tinta);
        t.setGravity(Gravity.CENTER);
        TextView x = parrafo(c, texto);
        x.setGravity(Gravity.CENTER);
        if (boton != null) {
            boton(c, boton, BOTON_LLENO, al);
        }
    }

    // Pide iniciar sesión (cuentas: APP-10)
    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + padre: Vista, a: Pantalla, titulo: Text, texto: Text
    //       -->
    //           necesitaSesion() --x
    // --------------------------------------------------------------
    public static void necesitaSesion(ViewGroup padre, Activity a, String titulo, String texto) {
        LinearLayout c = tarjeta(padre);
        int p = dp(a, 20);
        c.setPadding(p, p, p, p);
        texto(c, titulo, 19, true, R.color.tinta);
        parrafo(c, texto);
        boton(c, "Iniciar sesión", BOTON_LLENO, v -> a.startActivity(new Intent(a, LoginActivity.class)));
        boton(c, "Crear cuenta", BOTON_BORDE, v -> a.startActivity(new Intent(a, RegistroActivity.class)));
    }

    // Campo de texto con etiqueta y mensaje de error (Material)
    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + padre: Vista, etiqueta: Text, tipoEntrada: N
    //       -->
    //           campo() --x
    //       <--
    //   resultado: Vista
    // --------------------------------------------------------------
    public static TextInputLayout campo(ViewGroup padre, String etiqueta, int tipoEntrada) {
        Context c = padre.getContext();
        TextInputLayout campo = new TextInputLayout(c, null,
                com.google.android.material.R.attr.textInputOutlinedStyle);
        campo.setHint(etiqueta);
        TextInputEditText e = new TextInputEditText(campo.getContext());
        e.setSingleLine(true);          // antes que setInputType: si no, la contraseña se vería
        e.setInputType(tipoEntrada);
        campo.addView(e);
        if ((tipoEntrada & InputType.TYPE_TEXT_VARIATION_PASSWORD) == InputType.TYPE_TEXT_VARIATION_PASSWORD) {
            campo.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        }
        padre.addView(campo, separado(c, 14));
        return campo;
    }

    // --------------------------------------------------------------
    // # effects: lee el texto introducido en la interfaz
    // + campo: Vista
    //       -->
    //           leer() --x
    //       <--
    //   resultado: Text
    // --------------------------------------------------------------
    public static String leer(TextInputLayout campo) {
        return campo.getEditText() == null || campo.getEditText().getText() == null
                ? "" : campo.getEditText().getText().toString();
    }

    // --------------------------------------------------------------
    // Respuesta del servidor para acciones sencillas: si va bien, alAcabar;
    // si no, enseña el mensaje del servidor (p. ej. «Sin conexión…»)
    // --------------------------------------------------------------
    // --------------------------------------------------------------
    // # Contrato de la respuesta futura; se omite el adaptador de callbacks.
    // # effects: prepara la confirmación de la acción o su aviso de error
    // + c: Entorno
    //       -->
    //           hecho() --x
    //       <--
    //   resultado: ResultadoAccion
    // --------------------------------------------------------------
    public static <T> com.nodia.respira.datos.Repositorio.Hecho<T> hecho(Context c, Runnable alAcabar) {
        return new com.nodia.respira.datos.Repositorio.Hecho<T>() {
            // --------------------------------------------------------------
            // # effects: actualiza la interfaz Android
            // + r: Dato
            //       -->
            //           ok() -->
            // --------------------------------------------------------------
            @Override
            public void ok(T r) {
                alAcabar.run();
            }

            // --------------------------------------------------------------
            // # effects: actualiza la interfaz Android
            // + mensaje: Text, campos: Map[Text, Text]
            //       -->
            //           error() -->
            // --------------------------------------------------------------
            @Override
            public void error(String mensaje, java.util.Map<String, String> campos) {
                android.widget.Toast.makeText(c, mensaje, android.widget.Toast.LENGTH_LONG).show();
            }
        };
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz y registra la acción del usuario
    // + c: Entorno, titulo: Text, mensaje: Text, ok: Text
    //       -->
    //           confirmar() --x
    // --------------------------------------------------------------
    public static void confirmar(Context c, String titulo, String mensaje, String ok, Runnable accion) {
        new MaterialAlertDialogBuilder(c)
                .setTitle(titulo)
                .setMessage(mensaje)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton(ok, (d, w) -> accion.run())
                .show();
    }
}

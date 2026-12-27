package com.nodia.respira.ui.mapa;

import com.nodia.respira.ui.mapa.InterpoladorCalor.Muestra;
import com.nodia.respira.ui.mapa.InterpoladorCalor.Parametros;
import com.nodia.respira.ui.mapa.InterpoladorCalor.Resultado;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class InterpoladorCalorTest {
    private static final double TOLERANCIA = 1e-8;
    private static final Parametros ADMITE_AISLADAS = new Parametros(15, 15, 45, 1, 15);

    @Test
    public void mantieneUnCampoConstante() {
        InterpoladorCalor calor = new InterpoladorCalor(DatosCalorPrueba.campoConstante());
        for (int este = -85; este <= 85; este += 5) {
            assertEquals(22, valor(consultar(calor, este, 13)), TOLERANCIA);
        }
    }

    @Test
    public void promediaDosCeldasEquidistantes() {
        InterpoladorCalor calor = new InterpoladorCalor(Arrays.asList(ecuador(-20, 10), ecuador(20, 30)));
        Resultado centro = consultarEcuador(calor, 0);
        assertEquals(20, valor(centro), TOLERANCIA);
        assertEquals(1, centro.opacidad, TOLERANCIA);
    }

    @Test
    public void usaPesosGaussianosNormalizadosEnMetros() {
        InterpoladorCalor calor = new InterpoladorCalor(Arrays.asList(
                ecuador(-24, 10), ecuador(12, 34), ecuador(46, 1_000)));
        double pesoIzquierdo = Math.exp(-0.5 * Math.pow(24.0 / 15, 2));
        double pesoDerecho = Math.exp(-0.5 * Math.pow(12.0 / 15, 2));
        double esperado = (10 * pesoIzquierdo + 34 * pesoDerecho) / (pesoIzquierdo + pesoDerecho);
        assertEquals(esperado, valor(consultarEcuador(calor, 0)), TOLERANCIA);
    }

    @Test
    public void transicionEntreDosZonasQuedaDentroDelRango() {
        InterpoladorCalor calor = new InterpoladorCalor(DatosCalorPrueba.transicion());
        double anterior = 19;
        for (int este = -80; este <= 80; este += 2) {
            double temperatura = valor(consultar(calor, este, 0));
            assertTrue(temperatura >= 19 && temperatura <= 31);
            assertTrue(temperatura >= anterior - TOLERANCIA);
            anterior = temperatura;
        }
        assertEquals(25, valor(consultar(calor, 0, 0)), 0.01);
    }

    @Test
    public void mantieneElCentroCalienteYUnaPeriferiaFria() {
        InterpoladorCalor calor = new InterpoladorCalor(DatosCalorPrueba.focoCentral());
        assertTrue(valor(consultar(calor, 0, 0)) > 30);
        assertTrue(valor(consultar(calor, 95, 0)) < 20);
    }

    @Test
    public void conservaVariosFocosSeparados() {
        InterpoladorCalor calor = new InterpoladorCalor(DatosCalorPrueba.variosFocos());
        assertTrue(valor(consultar(calor, 95, 156)) > 30);
        assertTrue(valor(consultar(calor, 223, 111)) > 30);
        assertTrue(valor(consultar(calor, 532, 182)) > 29);
        assertTrue(valor(consultar(calor, 156, 218)) < 21);
    }

    @Test
    public void repetirLaSerieDeUnaPosicionNoAumentaSuPesoEspacial() {
        Muestra caliente = ecuador(20, 38);
        Muestra templada = ecuador(20, 28);
        List<Muestra> muestras = new ArrayList<>(Arrays.asList(ecuador(-20, 18), caliente, templada));
        InterpoladorCalor sinRepetir = new InterpoladorCalor(muestras);
        muestras.addAll(Collections.nCopies(2_500, caliente));
        muestras.addAll(Collections.nCopies(2_500, templada));
        InterpoladorCalor repetida = new InterpoladorCalor(muestras);
        assertEquals(25.5, valor(consultarEcuador(repetida, 0)), TOLERANCIA);
        for (int este = -20; este <= 20; este++) {
            comparar(consultarEcuador(sinRepetir, este), consultarEcuador(repetida, este));
        }
    }

    @Test
    public void promediaLasMuestrasPorPosicionYDaUnVotoACadaPosicionDeLaCelda() {
        List<Muestra> muestras = Arrays.asList(ecuador(1, 10), ecuador(1, 20), ecuador(1, 30),
                ecuador(3, 40));
        InterpoladorCalor calor = new InterpoladorCalor(muestras, ADMITE_AISLADAS);
        assertEquals(30, valor(consultarEcuador(calor, 2)), TOLERANCIA);
        sinDatos(consultarEcuador(new InterpoladorCalor(muestras), 2));
    }

    @Test
    public void conservaLecturasIgualesDeMomentosDistintos() {
        InterpoladorCalor calor = new InterpoladorCalor(
                DatosCalorPrueba.mismaPosicionEnTresMomentos(), ADMITE_AISLADAS);
        assertEquals(25, valor(consultar(calor, 0, 0)), TOLERANCIA);
    }

    @Test
    public void laFrecuenciaTemporalCambiaLaMediaLocalPeroNoElPesoDeLaCelda() {
        InterpoladorCalor calor = new InterpoladorCalor(Arrays.asList(
                ecuador(-20, 15), ecuador(20, 20), ecuador(20, 20), ecuador(20, 35)));
        assertEquals(20, valor(consultarEcuador(calor, 0)), TOLERANCIA);
    }

    @Test
    public void mediaDeLasMuestrasDelParqueConTresFranjas() {
        List<Double> temperaturas = DatosCalorPrueba.temperaturasParque();
        assertEquals(54, temperaturas.size());
        assertEquals(26.6666666667, temperaturas.stream().mapToDouble(Double::doubleValue)
                .average().getAsDouble(), TOLERANCIA);
    }

    @Test
    public void distingueTresFranjasDentroDelMismoParqueA45Y50Metros() {
        List<Muestra> muestras = DatosCalorPrueba.parqueConGradiente();
        assertEquals(54, muestras.size());
        for (int radio : new int[]{45, 50}) {
            InterpoladorCalor calor = new InterpoladorCalor(muestras, new Parametros(15, 15, radio, 2, 15));
            assertEquals(20, valor(consultar(calor, 45, 126)), 0.3);
            assertEquals(25, valor(consultar(calor, 45, 72)), 0.3);
            assertEquals(35, valor(consultar(calor, 45, 18)), 0.5);
            for (int norte = 0; norte <= 144; norte += 4) {
                for (int este = 0; este <= 90; este += 4) {
                    double valor = valor(consultar(calor, este, norte));
                    assertTrue(valor >= 20 && valor <= 35);
                }
            }
            sinDatos(consultar(calor, 45, -55));
            sinDatos(consultar(calor, 45, 200));
        }
    }

    @Test
    public void comparaLaCoberturaAlVariarSoloElRadio() {
        List<Muestra> muestras = DatosCalorPrueba.variosFocos();
        int anterior = -1;
        for (int radio : new int[]{30, 45, 50, 75}) {
            InterpoladorCalor calor = new InterpoladorCalor(muestras, new Parametros(15, 15, radio, 2, 15));
            int cobertura = 0;
            for (int norte = 0; norte <= 300; norte += 5) {
                for (int este = -50; este <= 650; este += 5) {
                    if (consultar(calor, este, norte).tieneDatos()) cobertura++;
                }
            }
            assertTrue(cobertura > anterior);
            assertEquals(radio == 75, consultar(calor, 369, 171).tieneDatos());
            anterior = cobertura;
        }
    }

    @Test
    public void rechazaMuestrasInvalidasYConservaCeroYNegativos() {
        InterpoladorCalor calor = new InterpoladorCalor(Arrays.asList(ecuador(0, 0), ecuador(180, -5),
                null, new Muestra(null, 0.0, 900.0), new Muestra(0.0, null, 900.0),
                new Muestra(0.0, 0.0, null), new Muestra(91.0, 0.0, 900.0),
                new Muestra(0.0, -181.0, 900.0), new Muestra(Double.NaN, 0.0, 900.0),
                new Muestra(0.0, Double.POSITIVE_INFINITY, 900.0), new Muestra(0.0, 0.0, Double.NaN),
                new Muestra(0.0, 0.0, Double.NEGATIVE_INFINITY), new Muestra(0.0, 0.0, Double.POSITIVE_INFINITY)),
                ADMITE_AISLADAS);
        assertEquals(0, valor(consultarEcuador(calor, 0)), TOLERANCIA);
        assertEquals(-5, valor(consultarEcuador(calor, 180)), TOLERANCIA);
        sinDatos(consultarEcuador(calor, 90));
    }

    @Test
    public void rechazaCoordenadasDeConsultaInvalidas() {
        InterpoladorCalor calor = new InterpoladorCalor(Collections.singletonList(ecuador(0, 10)), ADMITE_AISLADAS);
        sinDatos(calor.consultar(0, Double.NaN));
        sinDatos(calor.consultar(Double.NEGATIVE_INFINITY, 0));
        sinDatos(calor.consultar(-90.01, 0));
        sinDatos(calor.consultar(0, 180.01));
    }

    @Test
    public void limitaElRadioYReduceOpacidadEnElBorde() {
        InterpoladorCalor calor = new InterpoladorCalor(Collections.singletonList(ecuador(0, 24)), ADMITE_AISLADAS);
        assertEquals(1, consultarEcuador(calor, 30).opacidad, TOLERANCIA);
        assertEquals(0.5, consultarEcuador(calor, 37.5).opacidad, TOLERANCIA);
        Resultado casiFuera = consultarEcuador(calor, 44.99);
        assertEquals(24, valor(casiFuera), TOLERANCIA);
        assertTrue(casiFuera.opacidad > 0 && casiFuera.opacidad < 0.00001);
        sinDatos(consultarEcuador(calor, 45.01));
    }

    @Test
    public void exigeElMinimoDeCeldasEnCadaVecindad() {
        List<Muestra> muestras = Arrays.asList(ecuador(0, 22), ecuador(120, 26));
        sinDatos(consultarEcuador(new InterpoladorCalor(muestras), 0));
        InterpoladorCalor admiteAisladas = new InterpoladorCalor(muestras, ADMITE_AISLADAS);
        assertEquals(22, valor(consultarEcuador(admiteAisladas, 0)), TOLERANCIA);
        sinDatos(consultarEcuador(admiteAisladas, 60));
    }

    @Test
    public void noUneParquesLejanos() {
        InterpoladorCalor calor = new InterpoladorCalor(DatosCalorPrueba.parquesSeparados());
        assertEquals(20, valor(consultar(calor, 0, 0)), TOLERANCIA);
        assertEquals(35, valor(consultar(calor, 550, 0)), TOLERANCIA);
        for (int este = 70; este <= 480; este += 10) sinDatos(consultar(calor, este, 0));
    }

    @Test
    public void noDependeDelOrdenDeEntrada() {
        List<Muestra> muestras = DatosCalorPrueba.variosFocos();
        InterpoladorCalor ordenado = new InterpoladorCalor(muestras);
        Collections.shuffle(muestras, new Random(23));
        InterpoladorCalor barajado = new InterpoladorCalor(muestras);
        for (int este = 0; este <= 640; este += 3) {
            comparar(consultar(ordenado, este, 120), consultar(barajado, este, 120));
        }
    }

    @Test
    public void mantieneUnaInstantaneaParaLecturasConcurrentes() throws Exception {
        List<Muestra> muestras = DatosCalorPrueba.variosFocos();
        InterpoladorCalor calor = new InterpoladorCalor(muestras);
        Resultado[] esperados = new Resultado[150];
        for (int i = 0; i < esperados.length; i++) esperados[i] = consultar(calor, i * 4, 150);
        muestras.clear();
        ExecutorService ejecutor = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> tareas = new ArrayList<>();
            for (int hilo = 0; hilo < 8; hilo++) {
                tareas.add(ejecutor.submit(() -> {
                    for (int i = 0; i < esperados.length; i++) {
                        comparar(esperados[i], consultar(calor, i * 4, 150));
                    }
                }));
            }
            for (Future<?> tarea : tareas) tarea.get();
        } finally {
            ejecutor.shutdownNow();
        }
    }

    @Test
    public void consultaContinuaACadaLadoDeUnLimiteDeCuadricula() {
        InterpoladorCalor calor = new InterpoladorCalor(Arrays.asList(ecuador(-0.1, 10), ecuador(0.1, 30)));
        assertEquals(20, valor(consultarEcuador(calor, 0)), TOLERANCIA);
        double izquierda = valor(consultarEcuador(calor, -0.01));
        double derecha = valor(consultarEcuador(calor, 0.01));
        assertTrue(izquierda < 20 && derecha > 20 && derecha - izquierda < 0.001);
    }

    @Test
    public void desvaneceUnaCeldaAlEntrarEnElRadioSinSaltoDeValor() {
        List<Muestra> muestras = Arrays.asList(ecuador(0, 10), ecuador(65, 36));
        InterpoladorCalor calor = new InterpoladorCalor(muestras, ADMITE_AISLADAS);
        assertEquals(10, valor(consultarEcuador(calor, 19.9)), TOLERANCIA);
        double casiEnElBorde = valor(consultarEcuador(calor, 20.1));
        assertTrue(casiEnElBorde > 10 && casiEnElBorde < 10.001);
        assertTrue(valor(consultarEcuador(calor, 40)) > 25);
    }

    @Test
    public void desvaneceLaCoberturaCuandoSePierdeUnaCeldaNecesaria() {
        InterpoladorCalor calor = new InterpoladorCalor(Arrays.asList(ecuador(0, 10), ecuador(65, 36)));
        sinDatos(consultarEcuador(calor, 19.99));
        Resultado borde = consultarEcuador(calor, 20.01);
        assertTrue(borde.tieneDatos());
        assertTrue(borde.opacidad > 0 && borde.opacidad < 0.00001);
        assertTrue(consultarEcuador(calor, 21).opacidad > borde.opacidad);
    }

    @Test
    public void conservaLasDistanciasAlCruzarElAntimeridiano() {
        InterpoladorCalor calor = new InterpoladorCalor(Arrays.asList(
                new Muestra(0.0, 179.99985, 10.0), new Muestra(0.0, -179.99985, 30.0)));
        assertEquals(20, valor(calor.consultar(0, 180)), TOLERANCIA);
        comparar(calor.consultar(0, 180), calor.consultar(0, -180));
    }

    @Test
    public void devuelveSinDatosConEntradasVacias() {
        sinDatos(consultarEcuador(new InterpoladorCalor(Collections.emptyList()), 0));
        sinDatos(consultarEcuador(new InterpoladorCalor(null), 0));
    }

    @Test
    public void conservaLaCeldaCercanaAunqueSigmaSeaMuyPequeno() {
        InterpoladorCalor calor = new InterpoladorCalor(Arrays.asList(ecuador(-12, 17), ecuador(25, 30)),
                new Parametros(15, 0.001, 45, 2, 15));
        assertEquals(17, valor(consultarEcuador(calor, 0)), TOLERANCIA);
    }

    @Test(timeout = 15_000)
    public void consultaVeinteMilPosicionesSobreSeisMilMuestras() {
        List<Muestra> muestras = DatosCalorPrueba.minutos6000();
        assertEquals(6_000, muestras.size());
        InterpoladorCalor calor = new InterpoladorCalor(muestras);
        for (int i = 0; i < 20_000; i++) {
            double temperatura = valor(consultar(calor, 20 + i % 95 * 19.5, 20 + (i / 95) % 55 * 19.5));
            assertTrue(temperatura >= 16 && temperatura <= 28);
        }
    }

    private static Resultado consultar(InterpoladorCalor calor, double este, double norte) {
        return calor.consultar(DatosCalorPrueba.latitud(norte), DatosCalorPrueba.longitud(este));
    }

    private static Muestra ecuador(double este, double temperatura) {
        return new Muestra(0.0, longitudEcuador(este), temperatura);
    }

    private static Resultado consultarEcuador(InterpoladorCalor calor, double este) {
        return calor.consultar(0, longitudEcuador(este));
    }

    private static double longitudEcuador(double este) {
        return Math.toDegrees(este / 6_371_008.8);
    }

    private static double valor(Resultado resultado) {
        assertTrue("Debe haber datos en la posición consultada", resultado.tieneDatos());
        return resultado.valor;
    }

    private static void sinDatos(Resultado resultado) {
        assertFalse(resultado.tieneDatos());
        assertNull(resultado.valor);
        assertEquals(0, resultado.opacidad, 0);
    }

    private static void comparar(Resultado esperado, Resultado resultado) {
        if (esperado.tieneDatos()) {
            assertEquals(esperado.valor, valor(resultado), TOLERANCIA);
            assertEquals(esperado.opacidad, resultado.opacidad, TOLERANCIA);
        } else {
            sinDatos(resultado);
        }
    }
}

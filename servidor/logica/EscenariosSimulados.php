<?php
// S04-T06 · Escenarios ficticios para una demostración aislada.
// No describen episodios de contaminación observados en Gandia.

require_once __DIR__ . '/Logica.php';

final class EscenariosSimulados {
    // Magnitud, centro del episodio (hora de Madrid), foco en metros al este y al norte
    // de la etiqueta, valor orientativo en el foco. No son umbrales de peligrosidad.
    private const FOCOS = [
        'clot'        => ['temp',  14.5,  36,  24,  37.0],  // sol y sombra
        'baladre'     => ['o3',    16.0, -24,  36, 0.114],  // ozono de tarde
        'castell'     => ['ruido', 11.0, -12,  24,  78.0],  // obras
        'oller'       => ['no2',    8.5, -24,  24, 250.0],  // tráfico de mañana
        'platja-nord' => ['so2',    5.5,  36, -24, 425.0],  // episodio local
        'venecia'     => ['co',    19.0,   0, -36,  13.5],  // tráfico de tarde
    ];

    private const PASO_M = 12;
    private const SIGMA_M = 38;
    private const MESETA_H = 2.2;    // semiancho
    private const RAMPA_H = 2.5;

    private string $id;
    private ?array $foco;
    private array $posiciones = [];

    // Se prepara una sola vez por zona y pasada, para los dos grupos de magnitudes.
    public function __construct(array $zona) {
        $this->id = $zona['id'];
        $this->foco = self::FOCOS[$this->id] ?? null;
        $partes = self::poligonos($zona['area']);
        $lat = (float) $zona['etiqueta_lat'];
        $lng = (float) $zona['etiqueta_lng'];
        if (!$partes || !self::valida($lat, $lng) || abs($lat) >= 90) {
            return;
        }
        $metrosLng = 111195 * cos(deg2rad($lat));
        // Hasta 121 candidatos en 120 x 120 m. El centro también se comprueba.
        $limite = $this->foco ? 5 : 2;
        for ($i = -$limite; $i <= $limite; $i++) {
            for ($j = -$limite; $j <= $limite; $j++) {
                $x = $i * self::PASO_M;
                $y = $j * self::PASO_M;
                $a = round($lat + $y / 111195, 6);
                $b = round($lng + $x / $metrosLng, 6);
                if (self::valida($a, $b) && self::dentro($a, $b, $partes)) {
                    $distancia = $this->foco ? hypot($x - $this->foco[2], $y - $this->foco[3]) : 0;
                    $this->posiciones[] = [$a, $b, $distancia];
                }
            }
        }
        usort($this->posiciones, static fn($a, $b) => $a[2] <=> $b[2]);
    }

    private static function valida(float $lat, float $lng): bool {
        return is_finite($lat) && is_finite($lng) && abs($lat) <= 90 && abs($lng) <= 180;
    }

    // Anillo antiguo [lat,lng] o GeoJSON [lng,lat]. Si falla un hueco se descarta
    // la geometría entera para no presentar su interior como superficie válida.
    private static function poligonos(string $json): array {
        $area = json_decode($json, true);
        if (!is_array($area)) return [];
        $tipo = $area['type'] ?? null;
        $partes = match ($tipo) {
            null => [[$area]],
            'Polygon' => [$area['coordinates'] ?? null],
            'MultiPolygon' => $area['coordinates'] ?? null,
            default => null,
        };
        if (!is_array($partes)) return [];
        $resultado = [];
        foreach ($partes as $parte) {
            if (!is_array($parte) || !$parte) return [];
            $anillos = [];
            foreach ($parte as $anillo) {
                if (!is_array($anillo) || count($anillo) < 3) return [];
                $puntos = [];
                foreach ($anillo as $p) {
                    if (!is_array($p) || !is_numeric($p[0] ?? null) || !is_numeric($p[1] ?? null)) return [];
                    [$a, $b] = $tipo === null ? [$p[0], $p[1]] : [$p[1], $p[0]];
                    if (!self::valida($a, $b)) return [];
                    $puntos[] = [$a, $b];
                }
                $anillos[] = $puntos;
            }
            $resultado[] = $anillos;
        }
        return $resultado;
    }

    // Comprobar la geometría propia: zonaDe() da prioridad al parque sobre
    // el barrio cuando se solapan y no sirve para validar pertenencia múltiple.
    private static function dentro(float $lat, float $lng, array $partes): bool {
        foreach ($partes as $anillos) {
            if (!Logica::dentro($lat, $lng, $anillos[0])) continue;
            for ($i = 1; $i < count($anillos); $i++) {
                if (Logica::dentro($lat, $lng, $anillos[$i])) continue 2;
            }
            return true;
        }
        return false;
    }

    public function tienePosiciones(): bool {
        return count($this->posiciones) > 0;
    }

    // ms: Instante --> muestra() --> [lat, lng, intensidad local]
    // Un punto por instante. El recorrido ficticio se acerca al foco durante
    // el episodio y vuelve a la periferia sin mezclar ambos en el mismo minuto.
    public function muestra(int $ms): array {
        $n = count($this->posiciones);
        if (!$n) throw new LogicException('La zona no tiene posiciones verificadas.');
        $u = Simulador::azar("pos|$this->id|$ms");
        if (!$this->foco) {
            [$lat, $lng] = $this->posiciones[(int) ($u * $n)];
            return [$lat, $lng, 0.0];
        }
        $local = (new DateTimeImmutable('@' . intdiv($ms, 1000)))->setTimezone(new DateTimeZone(Base::ZONA_HORARIA));
        $h = (int) $local->format('G') + (int) $local->format('i') / 60;
        $dia = $local->format('Y-m-d');
        $centro = $this->foco[1] + (Simulador::azar("hora|$this->id|$dia") - 0.5) * 0.6;
        $t = min(1, max(0, 1 - (abs($h - $centro) - self::MESETA_H) / self::RAMPA_H));
        $fase = $t * $t * (3 - 2 * $t);
        // Durante la meseta se recorren varias celdas próximas. En las rampas
        // se reduce la dispersión para no saltar de un extremo al otro.
        // De 3 a 9 candidatos cercanos, salvo en zonas con menos de 3 posiciones.
        $cerca = $u * min(9, max(3, ceil($n / 6)), $n);
        $lejos = (0.4 + 0.6 * ($u * (1 - $fase) + 0.5 * $fase)) * $n;
        [$lat, $lng, $d] = $this->posiciones[(int) ($fase * $cerca + (1 - $fase) * $lejos)];
        $amplitud = 0.98 + 0.04 * Simulador::azar("nivel|$this->id|$dia");
        if (in_array($this->foco[0], ['no2', 'co'], true) && (int) $local->format('N') >= 6) {
            $amplitud *= 0.96;
        }
        return [$lat, $lng, $fase * $amplitud * exp(-0.5 * ($d / self::SIGMA_M) ** 2)];
    }

    // El fondo ya contiene el ciclo diario y la variación de Simulador::medida.
    public function valor(string $magnitud, float $base, float $intensidad): float {
        if (!$this->foco || $magnitud !== $this->foco[0]) return $base;
        $v = $base + ($this->foco[4] - $base) * $intensidad;
        [$min, $max] = Logica::RANGO[$magnitud] ?? [0, $this->foco[4] * 1.02];
        return round(max($min, min($max, $v)), Logica::DECIMALES[$magnitud]);
    }
}

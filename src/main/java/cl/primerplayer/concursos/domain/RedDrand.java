package cl.primerplayer.concursos.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * Parámetros públicos de drand "quicknet" (League of Entropy): una ronda cada 3 segundos, firmada en conjunto por varias
 * organizaciones. Son constantes a propósito: no se pueden cambiar por configuración.
 *
 * @see <a href="https://api.drand.sh/v2/beacons/quicknet/info">parámetros publicados por la red</a>
 */
public final class RedDrand {

    public static final String CADENA = "52db9ba70e0cc0f6eaf7803dd07447a1f5477735fd3f661792ba94600c84e971";
    public static final String CLAVE_PUBLICA =
            "83cf0f2896adee7eb8b5f01fcad3912212c437e0073e911fb90022d3e760183c8c4b450b6a0a6c3ac6a5776a2d106451"
            + "0d1fec758c921cc22b0e17e63aaf4bcb5ed66304de9cf809bd274ca73bab4af5a6e9c76a4bc09e76eae8991ef5ece45a";
    public static final Instant GENESIS = Instant.ofEpochSecond(1_692_803_367L);
    public static final Duration PERIODO = Duration.ofSeconds(3);

    private RedDrand() {}

    /** Primera ronda que se publica en ese instante o después. */
    public static long rondaDesde(Instant instante) {
        long ms = Duration.between(GENESIS, instante).toMillis();
        if (ms <= 0) {
            return 1;
        }
        return Math.ceilDiv(ms, PERIODO.toMillis()) + 1;
    }

    /** Momento en que la red publica la ronda. */
    public static Instant momento(long ronda) {
        return GENESIS.plus(PERIODO.multipliedBy(ronda - 1));
    }
}

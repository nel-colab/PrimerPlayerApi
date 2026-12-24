package cl.primerplayer.concursos.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import cl.primerplayer.concursos.domain.Cadena.Cabeza;
import cl.primerplayer.concursos.domain.Cadena.Nuevo;
import cl.primerplayer.concursos.domain.Cadena.Tipo;
import cl.primerplayer.concursos.domain.Sorteo.Boleto;
import cl.primerplayer.concursos.domain.Sorteo.Lugar;

class SorteoTest {

    /** Ronda real 35095869 de drand quicknet. */
    static final String NUMERO = "dac5e92d48d91e875ccc3c9dbd7d77447b3d8dab1a0ee71bb5b2d977e96e2e01";
    static final List<Boleto> LISTA = List.of(new Boleto(1, "P-AAAAAA"), new Boleto(2, "P-AAAAAA"),
            new Boleto(3, "P-BBBBBB"), new Boleto(5, "P-CCCCCC"), new Boleto(10, "P-BBBBBB"));

    /** Valores calculados con otro programa (Node.js): si la regla cambia un solo byte, esto falla. */
    @Test
    void coincideConUnaImplementacionIndependiente() {
        assertThat(Sorteo.huella(LISTA)).isEqualTo("3226407374170d533ae82796ba09c013d309f57e7f52ec740318ed888a23adb4");
        var orden = Sorteo.orden("PPC-2026-001", LISTA, NUMERO);
        assertThat(orden).extracting(p -> p.boleto().numero()).containsExactly(3, 1, 2, 5, 10);
        assertThat(orden.getFirst().puntaje()).isEqualTo("4aa7fade9241e534220dbf0b3e19727ba286fa7cc84a34fcb9cfc55bcea22332");
    }

    /** RFC 4231, caso 2. */
    @Test
    void hmacCumpleElEstandar() {
        var mac = Huellas.hmac("4a656665");
        assertThat(Huellas.hex(mac.doFinal("what do ya want for nothing?".getBytes())))
                .isEqualTo("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843");
    }

    @Test
    void elOrdenDeEntradaNoInfluye() {
        assertThat(Sorteo.huella(LISTA.reversed())).isEqualTo(Sorteo.huella(LISTA));
        assertThat(Sorteo.lugares("X", LISTA.reversed(), NUMERO, 1)).isEqualTo(Sorteo.lugares("X", LISTA, NUMERO, 1));
    }

    @Test
    void cadaParticipanteOcupaUnSoloLugar() {
        List<Lugar> l = Sorteo.lugares("PPC-2026-001", LISTA, NUMERO, 2);
        assertThat(l).hasSize(3).extracting(x -> x.boleto().participante()).doesNotHaveDuplicates();
        assertThat(l).extracting(Lugar::ganador).containsExactly(true, true, false);
        assertThat(l).extracting(Lugar::puesto).containsExactly(1, 2, 3);
    }

    @Test
    void guardaHastaDiezSuplentesYUnConcursoVacioQuedaDesierto() {
        List<Boleto> muchos = IntStream.rangeClosed(1, 50).mapToObj(i -> new Boleto(i, "P-" + i)).toList();
        assertThat(Sorteo.lugares("X", muchos, NUMERO, 3)).hasSize(13);
        assertThat(Sorteo.lugares("X", List.of(), NUMERO, 1)).isEmpty();
    }

    /**
     * Uniformidad: chi-cuadrado sobre muchos sorteos simulados, con 4 personas de 1, 2, 3 y 4 boletos. Los números son
     * fijos (SHA-256 de un contador), así que la prueba no falla por azar. Con -Dconcursos.sorteos=1000000 corre la
     * versión larga.
     */
    @Test
    void ningunBoletoTieneVentaja() {
        int sorteos = Integer.getInteger("concursos.sorteos", 100_000);
        List<Boleto> lista = new ArrayList<>();
        for (int persona = 1; persona <= 4; persona++) {
            for (int i = 0; i < persona; i++) {
                lista.add(new Boleto(lista.size() + 1, "P-" + persona));
            }
        }
        int[] ganados = IntStream.range(0, sorteos).parallel()
                .map(i -> Sorteo.orden("SIM", lista, Huellas.sha256("sorteo " + i)).getFirst().boleto().numero())
                .collect(() -> new int[11], (a, n) -> a[n]++, (a, b) -> { for (int i = 0; i < a.length; i++) a[i] += b[i]; });
        double esperado = sorteos / 10.0;
        double chi = IntStream.rangeClosed(1, 10).mapToDouble(n -> Math.pow(ganados[n] - esperado, 2) / esperado).sum();
        System.out.printf("Uniformidad: %d sorteos, chi-cuadrado %.2f (límite 99 %%: 21,67)%n", sorteos, chi);
        assertThat(chi).isLessThan(21.67);   // 9 grados de libertad, 99 % de confianza
        int cuarta = ganados[7] + ganados[8] + ganados[9] + ganados[10];
        assertThat(cuarta / (double) sorteos).isBetween(0.39, 0.41);   // 4 de 10 boletos
    }

    // ---------- red pública ----------

    @Test
    void laRondaSeCalculaDesdeLaHora() {
        Instant t = Instant.parse("2026-12-24T05:42:51Z");
        assertThat(RedDrand.rondaDesde(t)).isEqualTo(35_095_869L);
        assertThat(RedDrand.momento(35_095_869L)).isEqualTo(t);
        assertThat(RedDrand.rondaDesde(t.plusMillis(1))).isEqualTo(35_095_870L);   // nunca una anterior
        assertThat(RedDrand.rondaDesde(RedDrand.GENESIS)).isEqualTo(1);
        assertThat(RedDrand.rondaDesde(Instant.EPOCH)).isEqualTo(1);
    }

    // ---------- registro y reglas ----------

    @Test
    void elRegistroQuedaEncadenado() {
        var nuevos = List.of(new Nuevo(Tipo.EMISION, 1, 7, "P-AAAAAA", 9, 1), new Nuevo(Tipo.ANULACION, 1, 7, "P-AAAAAA", 9, 1));
        var r = Cadena.continuar("PPC-2026-001", new Cabeza(0, "0".repeat(64)), nuevos, 1766554971000L);
        assertThat(r.getFirst().huella()).isEqualTo("c6b32a3060b57be02d4994f0b0e3fd6f10345d34a005c3bd5f8d3b52992b4297");
        assertThat(r.getLast().anterior()).isEqualTo(r.getFirst().huella());
        assertThat(r.getLast().secuencia()).isEqualTo(2);
    }

    @Test
    void cualquierCambioEnLasBasesCambiaLaHuellaDeLasReglas() {
        assertThat(Huellas.sha256(reglas("bases"))).isNotEqualTo(Huellas.sha256(reglas("bases.")));
        assertThat(reglas("bases")).contains("titulo=Un título", "ronda=9", "ganadores=1", "animacion=KARTS").doesNotContain("Un\n");
    }

    private static String reglas(String bases) {
        Instant t = Instant.parse("2027-01-01T00:00:00Z");
        return Reglas.texto("C", "Un\n título ", "Premio", 1000, 1, 2, 500, t, t, t, 9, "KARTS", bases);
    }
}

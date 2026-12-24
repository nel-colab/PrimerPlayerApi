package cl.primerplayer.concursos.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.sun.net.httpserver.HttpServer;

import cl.primerplayer.concursos.application.port.out.FuenteAzar.AzarNoDisponibleException;
import cl.primerplayer.concursos.domain.Huellas;
import tools.jackson.databind.json.JsonMapper;

/** Rondas reales de drand quicknet: la firma se comprueba de verdad, sin internet. */
class DrandTest {

    static final long RONDA = 35_095_869L;
    static final String NUMERO = "dac5e92d48d91e875ccc3c9dbd7d77447b3d8dab1a0ee71bb5b2d977e96e2e01";
    static final String FIRMA = "9293e53acbbfcb1e4c0c653b20aba604f7afe555486043f545470f89b97100e6157a428accf83c26a8597c11e9ef2214";
    static final String OTRA_FIRMA = "83dbc7b7ef33362e0a30235cbf3342a857935c5e622a73bcca5fb5e9c82af7d63fcdab9251b008e9cbc4abd1157182ff";

    HttpServer servidor;
    String base;

    @BeforeEach
    void levantar() throws Exception {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.start();
        base = "http://127.0.0.1:" + servidor.getAddress().getPort();
        responder("/bueno", 200, json(RONDA, NUMERO, FIRMA));
        responder("/caido", 503, "");
        responder("/basura", 200, "<html>");
        responder("/otra-ronda", 200, json(35_090_000L, Huellas.sha256(java.util.HexFormat.of().parseHex(OTRA_FIRMA)), OTRA_FIRMA));
        responder("/falso", 200, json(RONDA, "00".repeat(32), FIRMA));
    }

    @AfterEach
    void bajar() {
        servidor.stop(0);
    }

    void responder(String ruta, int estado, String cuerpo) {
        servidor.createContext(ruta, ex -> {
            byte[] b = cuerpo.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(estado, b.length == 0 ? -1 : b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
    }

    static String json(long ronda, String numero, String firma) {
        return "{\"round\":%d,\"randomness\":\"%s\",\"signature\":\"%s\"}".formatted(ronda, numero, firma);
    }

    DrandFuente fuente(String... rutas) {
        return new DrandFuente(new JsonMapper(), List.of(rutas).stream().map(r -> base + r).toList());
    }

    @ParameterizedTest
    @CsvSource({
        "35095869, 9293e53acbbfcb1e4c0c653b20aba604f7afe555486043f545470f89b97100e6157a428accf83c26a8597c11e9ef2214",
        "35090000, 83dbc7b7ef33362e0a30235cbf3342a857935c5e622a73bcca5fb5e9c82af7d63fcdab9251b008e9cbc4abd1157182ff",
        "35080000, 828b7bff93771fe5c24e8e411feff87c6c5f849add7b40d51ab5562bfc75dbe1ab8a404c0dfa5cc09efb785d67d743de" })
    void aceptaLaFirmaRealYSoloParaSuRonda(long ronda, String firma) {
        String numero = Huellas.sha256(java.util.HexFormat.of().parseHex(firma));
        assertThat(FirmaDrand.valida(ronda, numero, firma)).isTrue();
        assertThat(FirmaDrand.valida(ronda + 1, numero, firma)).isFalse();
    }

    @Test
    void rechazaNumerosOFirmasInventadas() {
        assertThat(FirmaDrand.valida(RONDA, "00".repeat(32), FIRMA)).isFalse();
        assertThat(FirmaDrand.valida(RONDA, null, FIRMA)).isFalse();
        assertThat(FirmaDrand.valida(RONDA, NUMERO, null)).isFalse();
        assertThat(FirmaDrand.valida(RONDA, NUMERO, "abc")).isFalse();
        String inventada = "ff".repeat(48);   // no es un punto de la curva
        assertThat(FirmaDrand.valida(RONDA, Huellas.sha256(java.util.HexFormat.of().parseHex(inventada)), inventada)).isFalse();
    }

    @Test
    void siUnServidorFallaOMienteUsaElSiguiente() {
        var p = fuente("/caido", "/basura", "/otra-ronda", "/falso", "/bueno").obtener(RONDA);
        assertThat(p.numero()).isEqualTo(NUMERO);
        assertThat(p.firma()).isEqualTo(FIRMA);
        assertThat(p.ronda()).isEqualTo(RONDA);
    }

    @Test
    void sinNingunaRespuestaValidaNoHaySorteo() {
        var f = fuente("/caido", "/falso");
        assertThatThrownBy(() -> f.obtener(RONDA)).isInstanceOf(AzarNoDisponibleException.class);
        Thread.currentThread().interrupt();
        assertThatThrownBy(() -> f.obtener(RONDA)).isInstanceOf(AzarNoDisponibleException.class);
        assertThat(Thread.interrupted()).isTrue();
    }
}

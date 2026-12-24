package cl.primerplayer.concursos.infrastructure;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import cl.primerplayer.concursos.application.port.out.FuenteAzar;
import cl.primerplayer.concursos.domain.RedDrand;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pide la ronda a los servidores públicos de drand, en orden. No confía en ninguno: solo acepta una respuesta con la
 * firma válida de la red, así que da lo mismo quién la entregue.
 */
@Component
@Slf4j
class DrandFuente implements FuenteAzar {

    private static final Duration ESPERA = Duration.ofSeconds(8);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(ESPERA).build();
    private final JsonMapper json;
    private final List<String> servidores;

    DrandFuente(JsonMapper json, @Value("${pp.concursos.drand:https://api.drand.sh,https://drand.cloudflare.com,"
            + "https://api2.drand.sh,https://api3.drand.sh}") List<String> servidores) {
        this.json = json;
        this.servidores = servidores;
    }

    @Override
    public Pulso obtener(long ronda) {
        for (String servidor : servidores) {
            try {
                var res = http.send(HttpRequest.newBuilder(URI.create(servidor + "/" + RedDrand.CADENA + "/public/" + ronda))
                        .timeout(ESPERA).build(), BodyHandlers.ofString());
                if (res.statusCode() == 200) {
                    JsonNode n = json.readTree(res.body());
                    Pulso p = new Pulso(n.path("round").asLong(), n.path("randomness").asString(), n.path("signature").asString());
                    if (p.ronda() == ronda && FirmaDrand.valida(ronda, p.numero(), p.firma())) {
                        return p;
                    }
                    log.error("drand: {} entregó la ronda {} con una firma que no es válida", servidor, ronda);
                } else {
                    log.warn("drand: {} respondió {} para la ronda {}", servidor, res.statusCode(), ronda);
                }
            } catch (IOException | JacksonException e) {
                log.warn("drand: {} no respondió la ronda {}: {}", servidor, ronda, e.toString());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        throw new AzarNoDisponibleException("Ningún servidor de drand entregó la ronda " + ronda + ".");
    }
}

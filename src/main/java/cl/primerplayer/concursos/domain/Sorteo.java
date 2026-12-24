package cl.primerplayer.concursos.domain;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import javax.crypto.Mac;

/**
 * La regla del sorteo. Función pura: con la misma lista y el mismo número público da siempre el mismo resultado, así
 * que cualquiera puede repetirla.
 *
 * <pre>
 * lista    = "boleto;participante" por línea, en orden de boleto, separadas por \n
 * huella   = SHA-256(lista)
 * puntaje  = HMAC-SHA256(clave = número público, mensaje = concurso|huella|boleto)
 * </pre>
 *
 * Gana el puntaje más bajo. No recibe probabilidades: todos los boletos pasan por la misma función.
 */
public final class Sorteo {

    /** Versión de la regla; va dentro de las reglas que se firman al publicar. */
    public static final String VERSION = "primer-player-concurso/1";
    public static final int SUPLENTES = 10;

    private Sorteo() {}

    public record Boleto(int numero, String participante) {}

    public record Puntuado(Boleto boleto, String puntaje) {}

    public record Lugar(int puesto, boolean ganador, Boleto boleto, String puntaje) {}

    public static String lista(List<Boleto> boletos) {
        return boletos.stream().sorted(Comparator.comparingInt(Boleto::numero))
                .map(b -> b.numero() + ";" + b.participante()).collect(Collectors.joining("\n"));
    }

    public static String huella(List<Boleto> boletos) {
        return Huellas.sha256(lista(boletos));
    }

    /** Todos los boletos, del primero al último. */
    public static List<Puntuado> orden(String concurso, List<Boleto> boletos, String numeroPublico) {
        String prefijo = concurso + "|" + huella(boletos) + "|";
        Mac mac = Huellas.hmac(numeroPublico);
        return boletos.stream()
                .map(b -> new Puntuado(b, Huellas.hex(mac.doFinal((prefijo + b.numero()).getBytes(StandardCharsets.UTF_8)))))
                .sorted(Comparator.comparing(Puntuado::puntaje).thenComparingInt(p -> p.boleto().numero()))
                .toList();
    }

    /** Ganadores y luego suplentes; cada participante ocupa un solo lugar (el de su mejor boleto). */
    public static List<Lugar> lugares(String concurso, List<Boleto> boletos, String numeroPublico, int ganadores) {
        List<Lugar> lugares = new ArrayList<>();
        Set<String> vistos = new HashSet<>();
        for (Puntuado p : orden(concurso, boletos, numeroPublico)) {
            if (lugares.size() == ganadores + SUPLENTES) {
                break;
            }
            if (vistos.add(p.boleto().participante())) {
                int puesto = lugares.size() + 1;
                lugares.add(new Lugar(puesto, puesto <= ganadores, p.boleto(), p.puntaje()));
            }
        }
        return List.copyOf(lugares);
    }
}

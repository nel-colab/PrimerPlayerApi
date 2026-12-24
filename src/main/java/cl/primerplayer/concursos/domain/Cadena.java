package cl.primerplayer.concursos.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * Registro encadenado de boletos: la huella de cada movimiento incluye la del anterior, partiendo por la huella de las
 * reglas. Cambiar un movimiento antiguo rompe todos los siguientes.
 */
public final class Cadena {

    public enum Tipo { EMISION, ANULACION }

    /** Punto donde continúa la cadena. */
    public record Cabeza(int secuencia, String huella) {}

    /** @param participante código público */
    public record Nuevo(Tipo tipo, int boleto, long participanteId, String participante, long pedidoItemId, int unidad) {}

    public record Eslabon(int secuencia, Nuevo dato, long momentoMs, String anterior, String huella) {}

    private Cadena() {}

    public static String huella(String anterior, String concurso, int secuencia, Tipo tipo, int boleto,
                                String participante, long momentoMs) {
        return Huellas.sha256(String.join("|", anterior, concurso, String.valueOf(secuencia), tipo.name(),
                String.valueOf(boleto), participante, String.valueOf(momentoMs)));
    }

    public static List<Eslabon> continuar(String concurso, Cabeza cabeza, List<Nuevo> nuevos, long momentoMs) {
        List<Eslabon> r = new ArrayList<>(nuevos.size());
        String anterior = cabeza.huella();
        int secuencia = cabeza.secuencia();
        for (Nuevo n : nuevos) {
            secuencia++;
            String h = huella(anterior, concurso, secuencia, n.tipo(), n.boleto(), n.participante(), momentoMs);
            r.add(new Eslabon(secuencia, n, momentoMs, anterior, h));
            anterior = h;
        }
        return r;
    }
}

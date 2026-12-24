package cl.primerplayer.concursos.domain;

import java.time.Instant;

/** Texto canónico de lo que se anuncia. Su SHA-256 se publica con el concurso y es el origen de la cadena de boletos. */
public final class Reglas {

    private Reglas() {}

    public static String texto(String codigo, String titulo, String premio, long premioValor, int ganadores,
                               long productoId, long productoPrecio, Instant inicia, Instant cierra, Instant sorteo,
                               long ronda, String tematica, String bases) {
        return String.join("\n",
                Sorteo.VERSION,
                "concurso=" + codigo,
                "titulo=" + unaLinea(titulo),
                "premio=" + unaLinea(premio),
                "valor=" + premioValor,
                "ganadores=" + ganadores,
                "producto=" + productoId,
                "precio=" + productoPrecio,
                "inicio=" + inicia,
                "cierre=" + cierra,
                "sorteo=" + sorteo,
                "red=drand-quicknet/" + RedDrand.CADENA,
                "ronda=" + ronda,
                "animacion=" + tematica,
                "bases=" + Huellas.sha256(bases));
    }

    private static String unaLinea(String s) {
        return s.replaceAll("\\s+", " ").strip();
    }
}

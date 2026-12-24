package cl.primerplayer.concursos.events;

/**
 * Cómo se nombra lo que corre en la animación de un concurso.
 *
 * @param uno    {@code pato}
 * @param varios {@code patos}
 * @param evento {@code carrera} (siempre femenino: "ya está en la carrera")
 */
public record Animacion(String uno, String varios, String evento) {}

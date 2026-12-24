package cl.primerplayer.concursos.api;

import java.time.Instant;
import java.util.List;

/** Concurso completo. Los campos posteriores a {@code estado} son {@code null} hasta llegar a esa etapa. */
public record ConcursoVista(long id, String codigo, DatosConcurso datos, String productoNombre, long productoPrecio,
                            EstadoConcurso estado, Instant publicadoEn, Long ronda, String reglas, String huellaReglas,
                            Instant cerradoEn, Long rondaFinal, Integer totalBoletos, String huellaLista,
                            Instant sorteadoEn, String numeroPublico, String firmaPublica, Conteo conteo,
                            List<LugarVista> lugares) {

    public enum EstadoConcurso { BORRADOR, PUBLICADO, CERRADO, SORTEADO, CANCELADO }

    /**
     * Boletos vigentes en este momento.
     *
     * @param mayor  boletos del participante que más tiene
     * @param cabeza última huella del registro encadenado ({@code null} sin movimientos)
     */
    public record Conteo(int boletos, int web, int mostrador, int participantes, int mayor, String cabeza) {

        public static final Conteo VACIO = new Conteo(0, 0, 0, 0, 0, null);
    }

    public record LugarVista(int puesto, boolean ganador, int boleto, String participante, String puntaje) {}
}

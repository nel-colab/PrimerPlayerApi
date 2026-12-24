package cl.primerplayer.concursos.api;

import java.util.List;

/** Lectura pública y boletos propios. */
public interface ConsultarConcursosUseCase {

    /** Publicados, cerrados y sorteados; primero los abiertos. */
    List<ConcursoVista> publicos();

    /** @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si no existe, es borrador o se canceló */
    ConcursoVista publico(String codigo);

    /** Lista vigente ({@code boleto;participante} por línea). Cerrado el concurso, su SHA-256 es la huella publicada. */
    String lista(String codigo);

    /** Registro encadenado: {@code secuencia;tipo;boleto;participante;momentoMs;huella} por línea. */
    String registro(String codigo);

    List<MisBoletos> deCliente(long clienteId);

    record MisBoletos(ConcursoVista concurso, String participante, List<Integer> boletos) {}
}

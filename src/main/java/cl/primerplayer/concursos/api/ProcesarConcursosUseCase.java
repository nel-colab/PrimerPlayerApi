package cl.primerplayer.concursos.api;

/** Avanza los concursos según la hora: emite boletos, cierra y sortea. Lo llama la tarea programada; no hay endpoint. */
public interface ProcesarConcursosUseCase {

    void procesar();
}

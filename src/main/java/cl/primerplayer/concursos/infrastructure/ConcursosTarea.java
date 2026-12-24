package cl.primerplayer.concursos.infrastructure;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import cl.primerplayer.concursos.api.ProcesarConcursosUseCase;
import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;

/** Emite boletos, cierra y sortea según la hora. Es la única forma en que un concurso avanza. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "pp.tareas.habilitadas", havingValue = "true", matchIfMissing = true)
class ConcursosTarea {

    private final ProcesarConcursosUseCase concursos;

    @Scheduled(fixedDelayString = "PT20S", initialDelayString = "PT20S")
    @SchedulerLock(name = "concursos-procesar", lockAtMostFor = "PT5M")
    void ejecutar() {
        concursos.procesar();
    }
}

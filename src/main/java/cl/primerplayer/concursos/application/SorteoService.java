package cl.primerplayer.concursos.application;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.function.LongConsumer;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import cl.primerplayer.concursos.api.AdministrarConcursosUseCase.Contacto;
import cl.primerplayer.concursos.api.ConcursoVista;
import cl.primerplayer.concursos.api.ConcursoVista.EstadoConcurso;
import cl.primerplayer.concursos.api.ProcesarConcursosUseCase;
import cl.primerplayer.concursos.application.port.out.ConcursoRepositorio;
import cl.primerplayer.concursos.application.port.out.FuenteAzar;
import cl.primerplayer.concursos.application.port.out.FuenteAzar.Pulso;
import cl.primerplayer.concursos.domain.RedDrand;
import cl.primerplayer.concursos.domain.Sorteo;
import cl.primerplayer.concursos.domain.Sorteo.Lugar;
import cl.primerplayer.concursos.events.PremioGanado;
import lombok.extern.slf4j.Slf4j;

/** Avanza cada concurso por su cuenta: si uno falla, se reintenta en la pasada siguiente sin afectar a los demás. */
@Service
@Slf4j
class SorteoService implements ProcesarConcursosUseCase {

    private final ConcursoRepositorio concursos;
    private final BoletosService boletos;
    private final Contactos contactos;
    private final FuenteAzar azar;
    private final ApplicationEventPublisher eventos;
    private final TransactionTemplate tx;
    private final Clock clock;

    SorteoService(ConcursoRepositorio concursos, BoletosService boletos, Contactos contactos, FuenteAzar azar,
                  ApplicationEventPublisher eventos, PlatformTransactionManager tm, Clock clock) {
        this.concursos = concursos;
        this.boletos = boletos;
        this.contactos = contactos;
        this.azar = azar;
        this.eventos = eventos;
        this.tx = new TransactionTemplate(tm);
        this.clock = clock;
    }

    @Override
    public void procesar() {
        cadaUno(EstadoConcurso.PUBLICADO, "emitir boletos", boletos::sincronizar);
        cadaUno(EstadoConcurso.PUBLICADO, "cerrar", boletos::cerrar);
        cadaUno(EstadoConcurso.CERRADO, "sortear", this::sortear);
    }

    private void cadaUno(EstadoConcurso estado, String accion, LongConsumer tarea) {
        for (long id : concursos.idsEn(estado)) {
            try {
                tarea.accept(id);
            } catch (RuntimeException e) {
                log.error("Concurso {}: no se pudo {} (se reintenta en la próxima pasada)", id, accion, e);
            }
        }
    }

    /** El número se pide fuera de la transacción (regla 4) y es siempre el de la ronda comprometida. */
    private void sortear(long id) {
        ConcursoVista c = concursos.porId(id).orElseThrow();
        if (clock.instant().isBefore(RedDrand.momento(c.rondaFinal()))) {
            return;
        }
        Pulso pulso = azar.obtener(c.rondaFinal());
        if (pulso.ronda() != c.rondaFinal()) {
            throw new FuenteAzar.AzarNoDisponibleException("La red respondió otra ronda.");
        }
        tx.executeWithoutResult(s -> registrar(id, pulso));
    }

    private void registrar(long id, Pulso pulso) {
        ConcursoVista c = concursos.bloquear(id).orElseThrow();
        if (c.estado() != EstadoConcurso.CERRADO) {
            return;   // otra instancia ya lo hizo
        }
        List<Lugar> lugares = Sorteo.lugares(c.codigo(), concursos.vigentes(id), pulso.numero(), c.datos().ganadores());
        concursos.guardarResultado(id, lugares, pulso.numero(), pulso.firma(), clock.instant());
        Map<String, Contacto> personas = contactos.de(id);
        lugares.stream().filter(Lugar::ganador).forEach(l -> {
            Contacto p = personas.get(l.boleto().participante());
            if (p != null) {
                eventos.publishEvent(new PremioGanado(p.correo(), p.nombre(), c.codigo(), c.datos().titulo(),
                        c.datos().premio(), l.boleto().numero(), c.datos().tematica().getAnimacion()));
            }
        });
        log.info("Concurso {} sorteado con la ronda {}: {} boletos, {} lugares", c.codigo(), pulso.ronda(),
                c.totalBoletos(), lugares.size());
    }
}

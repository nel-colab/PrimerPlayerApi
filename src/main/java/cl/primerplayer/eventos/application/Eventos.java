package cl.primerplayer.eventos.application;

import cl.primerplayer.eventos.api.DatosEvento;
import cl.primerplayer.eventos.api.EventoVista;
import cl.primerplayer.eventos.domain.Evento;
import cl.primerplayer.shared.api.Revision;
import cl.primerplayer.shared.api.RevisionesRepositorio.FilaRevision;

final class Eventos {

    private Eventos() {}

    static EventoVista vista(Evento e) {
        return vista(e, null, null);
    }

    /**
     * @param r         estado de aprobación ({@code null} = aprobado)
     * @param propuesta cambios propuestos por un DISENADOR ({@code null} si no hay)
     */
    static EventoVista vista(Evento e, FilaRevision r, DatosEvento propuesta) {
        DatosEvento d = e.datos();
        return new EventoVista(e.id(), d.titulo(), d.tipo(), d.inicio(), d.fin(), d.lugar(), d.precio(),
                d.cuposTotales(), e.cuposOcupados(), e.cuposDisponibles(), d.limitePorCliente(), d.descripcion(),
                d.consideraciones(), d.imagenUrl(), d.publicado(), e.version(),
                r == null ? Revision.aprobada() : r.revision(), propuesta);
    }

    /** Los mismos datos con la publicación indicada. */
    static DatosEvento conPublicado(DatosEvento d, boolean publicado) {
        return new DatosEvento(d.titulo(), d.tipo(), d.inicio(), d.fin(), d.lugar(), d.precio(), d.cuposTotales(),
                d.limitePorCliente(), d.descripcion(), d.consideraciones(), d.imagenUrl(), publicado);
    }
}

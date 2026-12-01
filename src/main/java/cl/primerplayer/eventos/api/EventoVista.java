package cl.primerplayer.eventos.api;

import java.time.Instant;
import java.util.List;

import cl.primerplayer.shared.api.Revision;

/**
 * Evento para leer (admin y público). En la vista pública nunca hay datos del cliente de un cumpleaños.
 *
 * @param cuposDisponibles {@code cuposTotales - cuposOcupados}; {@code null} para cumpleaños
 * @param revision         estado de aprobación (lo que propone un DISENADOR espera a un ADMIN)
 * @param propuesta        cambios propuestos por un DISENADOR sobre uno aprobado ({@code null} si no hay)
 */
public record EventoVista(
        long id,
        String titulo,
        TipoEvento tipo,
        Instant inicio,
        Instant fin,
        String lugar,
        long precio,
        Integer cuposTotales,
        int cuposOcupados,
        Integer cuposDisponibles,
        Integer limitePorCliente,
        String descripcion,
        List<String> consideraciones,
        String imagenUrl,
        boolean publicado,
        int version,
        Revision revision,
        DatosEvento propuesta) {

    public EventoVista(long id, String titulo, TipoEvento tipo, Instant inicio, Instant fin, String lugar, long precio,
                       Integer cuposTotales, int cuposOcupados, Integer cuposDisponibles, Integer limitePorCliente,
                       String descripcion, List<String> consideraciones, String imagenUrl, boolean publicado,
                       int version) {
        this(id, titulo, tipo, inicio, fin, lugar, precio, cuposTotales, cuposOcupados, cuposDisponibles,
                limitePorCliente, descripcion, consideraciones, imagenUrl, publicado, version, Revision.aprobada(), null);
    }
}

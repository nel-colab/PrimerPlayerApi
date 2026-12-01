package cl.primerplayer.shared.api;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * Puerto de salida común: columnas de aprobación ({@code aprobacion}, {@code propuesta}, {@code solicitado_*},
 * {@code revisado_*}, {@code motivo_rechazo}) de banners, paneles del inicio y eventos.
 */
public interface RevisionesRepositorio {

    /** Bloquea la fila ({@code FOR UPDATE}) y devuelve su estado; vacío si no existe. */
    Optional<FilaRevision> bloquearRevision(long id);

    Map<Long, FilaRevision> revisiones(Collection<Long> ids);

    /** Alta (o reenvío de una rechazada o pendiente) que espera aprobación. Descarta cualquier propuesta. */
    void marcarPendiente(long id, long solicitante, Instant ahora);

    /** Edición propuesta sobre uno aprobado; reemplaza la propuesta anterior. */
    void proponer(long id, String propuestaJson, long solicitante, Instant ahora);

    /** Deja el contenido aprobado y sin propuesta (los datos propuestos ya se copiaron). */
    void aprobar(long id, long revisor, Instant ahora);

    /** Alta pendiente → RECHAZADO; edición propuesta → se descarta. Guarda el motivo. */
    void rechazar(long id, String motivo, long revisor, Instant ahora);

    /** Cuántos esperan revisión (alta pendiente o edición propuesta). */
    long porRevisar();

    /** @param propuestaJson datos propuestos sobre uno aprobado ({@code null} si no hay) */
    record FilaRevision(Revision revision, String propuestaJson) {}
}

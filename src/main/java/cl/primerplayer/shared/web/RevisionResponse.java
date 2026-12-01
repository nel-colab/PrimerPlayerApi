package cl.primerplayer.shared.web;

import java.time.OffsetDateTime;

import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.shared.api.Revision;
import io.swagger.v3.oas.annotations.media.Schema;

/** Estado de aprobación de un contenido propuesto por un DISENADOR (banners, paneles del inicio y eventos). */
public record RevisionResponse(
        @Schema(allowableValues = {"PENDIENTE", "APROBADO", "RECHAZADO"},
                description = "PENDIENTE = alta que aún no se publica; RECHAZADO = alta rechazada") String estado,
        @Schema(description = "Hay cambios propuestos sobre uno aprobado (sigue rigiendo lo aprobado)") boolean cambiosPropuestos,
        @Schema(description = "Espera una decisión del administrador") boolean porRevisar,
        Long solicitadoPor,
        OffsetDateTime solicitadoEn,
        Long revisadoPor,
        OffsetDateTime revisadoEn,
        @Schema(description = "Motivo del último rechazo") String motivoRechazo) {

    public static RevisionResponse de(Revision r) {
        return r == null ? null : new RevisionResponse(r.estado().name(), r.cambiosPropuestos(), r.porRevisar(),
                r.solicitadoPor(), FechasTienda.enZona(r.solicitadoEn()), r.revisadoPor(),
                FechasTienda.enZona(r.revisadoEn()), r.motivoRechazo());
    }
}

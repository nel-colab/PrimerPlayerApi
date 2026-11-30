package cl.primerplayer.catalogo.events;

import java.time.Instant;

/**
 * Un VENDEDOR propuso un descuento nuevo ({@code porcentajeActual = null}) o un cambio de porcentaje de uno aprobado.
 * No cambia precios hasta que un ADMIN lo apruebe. Lo escucha {@code notificaciones} para avisar por correo a los
 * administradores.
 *
 * @param porcentajeActual % aprobado que rige hoy; {@code null} si es un descuento nuevo
 * @param precioPropuesto  precio que quedaría al aprobar
 */
public record DescuentoEnRevision(
        long descuentoId,
        long productoId,
        String productoNombre,
        long precioNormal,
        Integer porcentajeActual,
        int porcentajePropuesto,
        long precioPropuesto,
        Instant inicio,
        Instant termino,
        long solicitadoPor,
        Instant solicitadoEn) {
}

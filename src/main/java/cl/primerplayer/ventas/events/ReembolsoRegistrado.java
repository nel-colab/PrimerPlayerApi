package cl.primerplayer.ventas.events;

import java.time.Instant;

/**
 * Se registró un reembolso o cambio en la tienda. Lo escucha {@code auditoria}.
 *
 * @param detalle JSON con el reembolso completo (ítems, montos, medio, venta de cambio)
 */
public record ReembolsoRegistrado(long actorId, long reembolsoId, String codigo, String codigoVenta, String tipo,
                                  String detalle, Instant ocurridoEn) {}

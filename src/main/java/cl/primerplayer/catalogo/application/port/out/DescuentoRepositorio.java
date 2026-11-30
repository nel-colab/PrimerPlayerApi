package cl.primerplayer.catalogo.application.port.out;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Puerto de salida: tabla {@code descuento_producto}. Todos los cambios son UPDATE condicionales. */
public interface DescuentoRepositorio {

    /**
     * Bloquea la fila del producto (serializa la creación y aprobación de descuentos del mismo producto).
     *
     * @return precio y nombre; vacío si no existe o fue eliminado
     */
    Optional<ProductoBase> bloquearProducto(long productoId);

    /**
     * Hay otro descuento no quitado ni rechazado del producto que se cruza con {@code [inicio, termino)}.
     *
     * @param soloAprobados {@code true} = solo contra aprobados (al aprobar); {@code false} = también pendientes
     * @param excepto       id a ignorar ({@code null} = ninguno)
     */
    boolean seCruza(long productoId, Instant inicio, Instant termino, boolean soloAprobados, Long excepto);

    /** @param pendiente lo propuso un vendedor ({@code creadoPor} queda como solicitante) */
    long insertar(long productoId, int porcentaje, Instant inicio, Instant termino, long creadoPor, Instant ahora,
                  boolean pendiente);

    Optional<Fila> porId(long id);

    /**
     * Cambia el % de uno no terminado ni rechazado y descarta un cambio propuesto pendiente.
     *
     * @return {@code false} si ya terminó, se quitó o fue rechazado
     */
    boolean cambiarPorcentaje(long id, int porcentaje, Instant ahora);

    /** Deja un cambio de % propuesto sobre uno aprobado y no terminado. @return {@code false} si no se pudo */
    boolean proponerPorcentaje(long id, int porcentaje, long solicitante, Instant ahora);

    /** Aplica lo pendiente (nuevo o cambio de %). @return {@code false} si no había nada pendiente o ya terminó */
    boolean aprobar(long id, long revisor, Instant ahora);

    /** Rechaza lo pendiente. @return {@code false} si no había nada pendiente */
    boolean rechazar(long id, String motivo, long revisor, Instant ahora);

    /**
     * Programado o nunca aprobado → eliminado; aprobado vigente → termina ahora.
     *
     * @return {@code false} si ya terminó o se quitó
     */
    boolean quitar(long id, Instant ahora);

    /** No quitados ni rechazados con término &gt; {@code desde}, más los rechazados después de {@code rechazadosDesde}. */
    List<Fila> desde(Instant desde, Instant rechazadosDesde);

    /** Aprobados y vigentes en {@code ahora} de esos productos. */
    List<Fila> vigentes(Collection<Long> productoIds, Instant ahora);

    /** Aprobados y vigentes de productos publicados y no eliminados, del que termina antes al que termina después. */
    List<Fila> vigentesPublicados(Instant ahora);

    record ProductoBase(long id, String nombre, long precio) {}

    /** @param aprobacion PENDIENTE, APROBADO o RECHAZADO */
    record Fila(long id, long productoId, String producto, long precioNormal, int porcentaje, Instant inicio,
                Instant termino, String aprobacion, Integer porcentajePropuesto, String motivoRechazo) {}
}

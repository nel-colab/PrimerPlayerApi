package cl.primerplayer.catalogo.api;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import cl.primerplayer.catalogo.api.AdministrarProductosUseCase.Actor;

/**
 * Descuentos por producto (porcentaje con inicio y término). Igual que los productos: lo que hace un ADMIN rige de
 * inmediato; lo que propone un VENDEDOR (un descuento nuevo o un cambio de %) queda esperando la aprobación de un ADMIN
 * y no cambia precios hasta entonces. Mientras un descuento aprobado está vigente, el catálogo público entrega el
 * precio rebajado y es el que se cobra en la web y en el mostrador.
 */
public interface DescuentosUseCase {

    int PORCENTAJE_MIN = 1;
    int PORCENTAJE_MAX = 90;
    int MAX_MOTIVO = 500;

    /**
     * ADMIN: queda aprobado. VENDEDOR: queda {@code PENDIENTE} y se avisa a los administradores.
     *
     * @param inicio {@code null} = ahora
     * @throws cl.primerplayer.shared.api.ValidacionException porcentaje fuera de 1..90, término no posterior al inicio
     *         o ya pasado
     * @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si el producto no existe o fue eliminado
     * @throws DescuentoSolapadoException 409 {@code discount-overlap} si se cruza con otro descuento del producto
     */
    Resultado crear(long productoId, int porcentaje, Instant inicio, Instant termino, Actor actor);

    /**
     * ADMIN: rige de inmediato (y descarta un cambio propuesto pendiente). VENDEDOR: sobre uno aprobado queda como
     * cambio propuesto (sigue rigiendo el % aprobado); sobre uno nuevo aún pendiente, cambia la propuesta.
     *
     * @throws cl.primerplayer.shared.api.ValidacionException porcentaje fuera de 1..90
     * @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si no existe, ya terminó, se quitó o fue rechazado
     */
    Resultado cambiarPorcentaje(long id, int porcentaje, Actor actor);

    /**
     * ADMIN: aprueba lo pendiente (el descuento nuevo o el cambio de %).
     *
     * @throws RevisionNoPendienteException 409 {@code review-not-pending} si no hay nada pendiente
     * @throws DescuentoSolapadoException si al aprobar un descuento nuevo ya hay otro aprobado en esas fechas
     * @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si no existe o ya terminó
     */
    DescuentoVista aprobar(long id, long adminId);

    /**
     * ADMIN: rechaza lo pendiente. Un descuento nuevo queda {@code RECHAZADO}; un cambio de % se descarta (sigue el
     * aprobado).
     *
     * @throws cl.primerplayer.shared.api.ValidacionException motivo vacío o largo
     * @throws RevisionNoPendienteException si no hay nada pendiente
     */
    DescuentoVista rechazar(long id, String motivo, long adminId);

    /**
     * ADMIN: si aún no empieza (o nunca se aprobó) se elimina; si está vigente termina ahora (queda en el historial).
     *
     * @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si no existe, ya terminó o ya se quitó
     */
    DescuentoVista quitar(long id, long adminId);

    /**
     * Vigentes, programados y pendientes; rechazados de los últimos 7 días (para que el vendedor vea el motivo); con
     * {@code incluirTerminados}, también los terminados de los últimos 30 días.
     */
    List<DescuentoVista> listar(boolean incluirTerminados);

    /** Descuento aprobado y vigente ahora de cada producto (los que no tienen no aparecen). */
    Map<Long, Oferta> vigentes(Collection<Long> productoIds);

    /** Productos publicados con descuento aprobado y vigente, del que termina antes al que termina después. */
    OfertasVigentes ofertas();

    enum EstadoDescuento { PROGRAMADO, VIGENTE, TERMINADO }

    enum Aprobacion { PENDIENTE, APROBADO, RECHAZADO }

    /**
     * @param estado              por fechas (independiente de la aprobación)
     * @param aprobacion          {@code PENDIENTE} = descuento nuevo propuesto por un vendedor (no rige)
     * @param porcentajePropuesto cambio de % propuesto por un vendedor, pendiente ({@code null} si no hay)
     * @param precioPropuesto     precio que quedaría con el % propuesto ({@code null} si no hay)
     * @param motivoRechazo       motivo del último rechazo ({@code null} si nunca se rechazó)
     */
    record DescuentoVista(long id, long productoId, String producto, long precioNormal, int porcentaje,
                          long precioOferta, Instant inicio, Instant termino, EstadoDescuento estado,
                          Aprobacion aprobacion, Integer porcentajePropuesto, Long precioPropuesto,
                          String motivoRechazo) {

        /** Hay algo esperando la aprobación de un ADMIN. */
        public boolean pendiente() {
            return aprobacion == Aprobacion.PENDIENTE || porcentajePropuesto != null;
        }
    }

    /** @param enRevision lo propuso un vendedor y espera la aprobación de un ADMIN */
    record Resultado(DescuentoVista descuento, boolean enRevision) {}

    /** @param terminaPrimero término más próximo entre los vigentes ({@code null} si no hay ofertas) */
    record OfertasVigentes(Instant terminaPrimero, List<ProductoPublico> productos) {

        public OfertasVigentes {
            productos = List.copyOf(productos);
        }
    }
}

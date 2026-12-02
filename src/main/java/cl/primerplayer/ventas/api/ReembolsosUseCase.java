package cl.primerplayer.ventas.api;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Reembolsos y cambios presenciales (los orquesta {@code pos}). Se pueden devolver unidades de una venta de mostrador
 * (PAGADO o ENTREGADO) o de un pedido web ya entregado, dentro del plazo ({@code pp.reembolsos.plazo-dias}, 30 por
 * omisión), varias veces hasta agotar lo vendido. Lo devuelto vale su precio original. La venta original no cambia de
 * estado: caja y reportes restan los reembolsos el día en que ocurren.
 */
public interface ReembolsosUseCase {

    /** Medios por los que se devuelve el dinero. {@code nota-credito} emite un código {@code NC-<año>-<n>}. */
    java.util.Set<String> MEDIOS = java.util.Set.of("efectivo", "transferencia", "debito", "credito", "prepago",
            "nota-credito");

    int MAX_MOTIVO = 500;
    int MAX_REFERENCIA = 60;

    /**
     * Venta con lo que aún se puede devolver por ítem, el plazo y los reembolsos previos. Siempre responde (aunque no
     * sea elegible: {@code motivoNoElegible} dice por qué).
     *
     * @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si el código no existe
     */
    VentaReembolsable reembolsable(String codigoVenta);

    /**
     * Reintento con la misma {@code Idempotency-Key}: serializa los envíos con esa clave hasta el fin de la transacción
     * y devuelve el reembolso ya registrado. Exige transacción.
     *
     * @throws IdempotenciaConflictoException misma clave con otro cuerpo
     */
    Optional<ReembolsoVista> previo(UUID idempotencyKey, String hash);

    /**
     * Registra el reembolso: valida elegibilidad, plazo y cantidades (UPDATE condicional por ítem), repone stock de lo
     * devuelto en buen estado (kardex DEVOLUCION), libera cupos de eventos y reparte el valor devuelto entre la venta
     * de cambio y el dinero devuelto. Exige la transacción de quien orquesta (la venta de cambio va en la misma).
     *
     * @throws ReembolsoInvalidoException {@code refund-not-eligible}, {@code refund-window-expired},
     *         {@code refund-quantity-exceeded}, {@code refund-method-required}
     * @throws cl.primerplayer.eventos.api.CuposInsuficientesException {@code event-past} (el evento ya ocurrió)
     */
    ReembolsoVista registrar(NuevoReembolso reembolso);

    /** @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si no existe */
    ReembolsoVista porCodigo(String codigo);

    /** Reembolsos registrados en {@code [desde, hasta)}, en orden cronológico (caja, reportes, listado del día). */
    List<ReembolsoVista> entre(Instant desde, Instant hasta);

    /**
     * Una línea devuelta: {@code tipo} + {@code itemId} identifican el ítem de la venta.
     *
     * @param danado solo productos: {@code true} = no vuelve al stock (merma)
     */
    /** @param varianteId variante devuelta (si la venta tiene el mismo producto en varias variantes) */
    record LineaReembolso(String tipo, long itemId, int cantidad, boolean danado, Long varianteId) {

        public LineaReembolso(String tipo, long itemId, int cantidad, boolean danado) {
            this(tipo, itemId, cantidad, danado, null);
        }
    }

    /**
     * @param medio  obligatorio si queda dinero por devolver; se ignora si todo va al cambio
     * @param cambio productos o eventos que se lleva a cambio (vacío = devolución de dinero): se crea una venta de
     *               mostrador aparte, cuyos pagos registra quien orquesta (ver {@code ReembolsoVista.ventaCambioId})
     */
    record NuevoReembolso(long usuarioId, String codigoVenta, List<LineaReembolso> lineas, String motivo, String medio,
                          String referencia, List<VentaWebUseCase.LineaCarrito> cambio, UUID idempotencyKey,
                          String hash) {

        public NuevoReembolso {
            lineas = lineas == null ? List.of() : List.copyOf(lineas);
            cambio = cambio == null ? List.of() : List.copyOf(cambio);
        }
    }

    /**
     * @param montoItems        valor de lo devuelto (precio original)
     * @param montoCambio       parte de lo devuelto que pagó la venta de cambio
     * @param montoReembolsado  dinero devuelto al cliente por {@code medio}
     * @param totalCambio       total de la venta de cambio (0 si no hubo)
     * @param cobroExtra        lo que el cliente pagó además ({@code totalCambio − montoCambio})
     */
    record ReembolsoVista(long id, String codigo, String codigoVenta, String tipo, String motivo, long montoItems,
                          long montoCambio, long montoReembolsado, String medio, String referencia,
                          String notaCreditoCodigo, Long ventaCambioId, String codigoVentaCambio, long totalCambio, long usuarioId,
                          String usuarioNombre, Instant creadoEn, List<ItemReembolsado> items) {

        public ReembolsoVista {
            items = List.copyOf(items);
        }

        public long cobroExtra() {
            return totalCambio - montoCambio;
        }
    }

    /** @param estado {@code BUENO} o {@code DANADO} (productos); {@code null} en eventos */
    record ItemReembolsado(String tipo, long itemId, String nombre, int cantidad, long precioUnitario, long monto,
                           String estado) {}

    /**
     * @param motivoNoElegible {@code null} si se puede reembolsar; si no, {@code refund-not-eligible} o
     *                         {@code refund-window-expired}
     * @param detalle          explicación para mostrar ({@code null} si es elegible)
     */
    record VentaReembolsable(PedidoVista venta, Instant plazoHasta, String motivoNoElegible, String detalle,
                             List<ItemReembolsable> items, List<ReembolsoVista> reembolsos) {

        public VentaReembolsable {
            items = List.copyOf(items);
            reembolsos = List.copyOf(reembolsos);
        }

        public boolean elegible() {
            return motivoNoElegible == null;
        }
    }

    /** @param disponible unidades que aún se pueden devolver */
    record ItemReembolsable(String tipo, long itemId, String nombre, int cantidad, int reembolsada, int disponible,
                            long precioUnitario, Long varianteId) {

        public ItemReembolsable(String tipo, long itemId, String nombre, int cantidad, int reembolsada, int disponible,
                                long precioUnitario) {
            this(tipo, itemId, nombre, cantidad, reembolsada, disponible, precioUnitario, null);
        }
    }
}

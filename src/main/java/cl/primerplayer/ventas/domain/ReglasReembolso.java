package cl.primerplayer.ventas.domain;

import java.time.Duration;
import java.time.Instant;

import cl.primerplayer.ventas.api.CanalPedido;
import cl.primerplayer.ventas.api.EstadoPedido;

/** Reglas puras del reembolso presencial: qué ventas se pueden devolver, hasta cuándo y cómo se reparte el valor. */
public final class ReglasReembolso {

    private ReglasReembolso() {}

    /**
     * Ventas de mostrador vigentes (PAGADO = solo eventos, ENTREGADO = con productos) y pedidos web ya retirados
     * (ENTREGADO). Un pedido web aún no retirado se gestiona desde el panel de pedidos, no en el mostrador.
     *
     * @return {@code null} si es elegible; si no, el motivo para mostrar
     */
    public static String motivoNoElegible(CanalPedido canal, EstadoPedido estado) {
        if (canal == CanalPedido.TIENDA && (estado == EstadoPedido.ENTREGADO || estado == EstadoPedido.PAGADO)) {
            return null;
        }
        if (canal == CanalPedido.WEB && estado == EstadoPedido.ENTREGADO) {
            return null;
        }
        if (canal == CanalPedido.WEB && (estado == EstadoPedido.PAGADO || estado == EstadoPedido.LISTO_RETIRO)) {
            return "El pedido web aún no se retira: solo se reembolsa en la tienda una vez entregado.";
        }
        return "La venta está %s y no se puede reembolsar.".formatted(estado);
    }

    /** El plazo se cuenta desde el pago (o la creación, si no tiene fecha de pago). */
    public static Instant plazoHasta(Instant pagadoEn, Instant creadoEn, int dias) {
        return (pagadoEn != null ? pagadoEn : creadoEn).plus(Duration.ofDays(dias));
    }

    public static boolean dentroDelPlazo(Instant plazoHasta, Instant ahora) {
        return !ahora.isAfter(plazoHasta);
    }

    /**
     * Reparte el valor de lo devuelto: primero paga la venta de cambio y el resto se devuelve en dinero.
     *
     * @param totalCambio total de la venta de cambio ({@code 0} si es solo devolución de dinero)
     */
    public static Reparto repartir(long montoItems, long totalCambio) {
        if (montoItems < 0 || totalCambio < 0) {
            throw new IllegalArgumentException("Montos negativos");
        }
        long cambio = Math.min(montoItems, totalCambio);
        return new Reparto(cambio, montoItems - cambio, totalCambio - cambio);
    }

    /**
     * @param cambio      parte de lo devuelto que paga la venta de cambio
     * @param reembolsado dinero a devolver al cliente
     * @param extra       lo que el cliente debe pagar además en la venta de cambio
     */
    public record Reparto(long cambio, long reembolsado, long extra) {}
}

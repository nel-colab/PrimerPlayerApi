package cl.primerplayer.pos.api;

import java.util.List;

import cl.primerplayer.pagos.api.PagosMostrador.PagoMostrador;
import cl.primerplayer.ventas.api.ReembolsosUseCase.LineaReembolso;
import cl.primerplayer.ventas.api.VentaWebUseCase.LineaCarrito;

/**
 * Reembolso o cambio presencial pedido en el mostrador.
 *
 * @param medio      cómo se devuelve el dinero (obligatorio si queda dinero por devolver)
 * @param referencia n° de operación, voucher o folio (opcional)
 * @param cambio     productos o eventos que se lleva a cambio (vacío = solo devolución de dinero)
 * @param pagos      pagos del cobro extra cuando el cambio vale más que lo devuelto
 */
public record SolicitudReembolso(String codigoVenta, List<LineaReembolso> lineas, String motivo, String medio,
                                 String referencia, List<LineaCarrito> cambio, List<PagoMostrador> pagos,
                                 boolean confirmarVueltoDistinto) {

    public SolicitudReembolso {
        lineas = lineas == null ? List.of() : List.copyOf(lineas);
        cambio = cambio == null ? List.of() : List.copyOf(cambio);
        pagos = pagos == null ? List.of() : List.copyOf(pagos);
    }
}

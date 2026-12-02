package cl.primerplayer.pos.web.dto;

import java.time.OffsetDateTime;
import java.util.List;

import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.ventas.api.PedidoResponse;
import cl.primerplayer.ventas.api.ReembolsosUseCase.VentaReembolsable;
import io.swagger.v3.oas.annotations.media.Schema;

/** Venta buscada en la ventanita de reembolso: lo que aún se puede devolver por ítem y los reembolsos previos. */
public record VentaReembolsableResponse(
        PedidoResponse sale,
        boolean eligible,
        @Schema(description = "null si es elegible; refund-not-eligible | refund-window-expired") String reason,
        @Schema(description = "Explicación para mostrar") String detail,
        @Schema(description = "Último momento para reembolsar") OffsetDateTime deadline,
        List<Item> items,
        List<ReembolsoResponse> refunds) {

    /** @param available unidades que aún se pueden devolver */
    public record Item(String type, long itemId, String name, int quantity, int refunded, int available,
                       long unitPrice, Long varianteId) {}

    public static VentaReembolsableResponse de(VentaReembolsable v) {
        return new VentaReembolsableResponse(PedidoResponse.de(v.venta()), v.elegible(), v.motivoNoElegible(),
                v.detalle(), FechasTienda.enZona(v.plazoHasta()),
                v.items().stream().map(i -> new Item(i.tipo(), i.itemId(), i.nombre(), i.cantidad(), i.reembolsada(),
                        i.disponible(), i.precioUnitario(), i.varianteId())).toList(),
                v.reembolsos().stream().map(ReembolsoResponse::de).toList());
    }
}

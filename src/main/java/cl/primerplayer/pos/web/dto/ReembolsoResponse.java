package cl.primerplayer.pos.web.dto;

import java.time.OffsetDateTime;
import java.util.List;

import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.ventas.api.ReembolsosUseCase.ReembolsoVista;
import io.swagger.v3.oas.annotations.media.Schema;

/** Reembolso o cambio registrado. Montos en CLP. */
public record ReembolsoResponse(
        @Schema(example = "RB-2026-000001") String code,
        @Schema(example = "PP-2026-000123") String saleCode,
        @Schema(description = "DEVOLUCION | CAMBIO") String type,
        String reason,
        @Schema(description = "Valor de lo devuelto (precio original)") long itemsAmount,
        @Schema(description = "Parte de lo devuelto que pagó la venta de cambio") long exchangeAmount,
        @Schema(description = "Dinero devuelto al cliente") long refundedAmount,
        @Schema(description = "Medio de la devolución; null si todo fue al cambio") String method,
        String reference,
        @Schema(description = "Código de la nota de crédito emitida (medio nota-credito)") String creditNoteCode,
        @Schema(description = "Código de la venta de cambio") String exchangeSaleCode,
        @Schema(description = "Total de la venta de cambio") long exchangeTotal,
        @Schema(description = "Lo que el cliente pagó además en el cambio") long extraCharged,
        @Schema(description = "Quién lo registró") String seller,
        OffsetDateTime createdAt,
        List<Item> items) {

    /** @param condition {@code BUENO} (volvió al stock), {@code DANADO} (merma) o null (eventos) */
    public record Item(String type, long itemId, String name, int quantity, long unitPrice, long amount,
                       String condition) {}

    public static ReembolsoResponse de(ReembolsoVista r) {
        return new ReembolsoResponse(r.codigo(), r.codigoVenta(), r.tipo(), r.motivo(), r.montoItems(), r.montoCambio(),
                r.montoReembolsado(), r.medio(), r.referencia(), r.notaCreditoCodigo(), r.codigoVentaCambio(),
                r.totalCambio(), r.cobroExtra(), r.usuarioNombre(), FechasTienda.enZona(r.creadoEn()),
                r.items().stream().map(i -> new Item(i.tipo(), i.itemId(), i.nombre(), i.cantidad(), i.precioUnitario(),
                        i.monto(), i.estado())).toList());
    }
}

package cl.primerplayer.pos.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * Reembolso o cambio presencial. Sin {@code cambio} = devolución de dinero por {@code devolucion.medio}. Con
 * {@code cambio}: lo devuelto paga primero los productos nuevos; si sobra, se devuelve por {@code devolucion.medio};
 * si falta, se cobra con {@code cambio.pagos} (mismo formato que la venta).
 */
public record ReembolsoPosRequest(
        @Schema(example = "PP-2026-000123") @NotNull String codigoVenta,
        @NotNull @Valid List<Item> items,
        @Schema(example = "Producto con falla de fábrica", description = "Obligatorio (3 a 500 caracteres)")
        String motivo,
        @Valid Devolucion devolucion,
        @Valid Cambio cambio) {

    public record Item(
            @Schema(example = "product", description = "product | event") @NotNull String type,
            @Schema(example = "42") @NotNull Long itemId,
            @Schema(example = "1") @NotNull Integer quantity,
            @Schema(description = "Solo productos: true = viene dañado y no vuelve al stock (merma)") Boolean damaged,
            @Schema(description = "variante devuelta (la de la venta)") Long varianteId) {}

    public record Devolucion(
            @Schema(example = "efectivo", description = "efectivo | transferencia | debito | credito | prepago | "
                    + "nota-credito. Obligatorio si queda dinero por devolver") String medio,
            @Schema(example = "Op. 123456", description = "N° de operación, voucher o folio (opcional, máx. 60)")
            String referencia) {}

    public record Cambio(
            @NotNull @Valid List<VentaPosRequest.Linea> lineas,
            @Schema(description = "Cobro extra si el cambio vale más que lo devuelto") @Valid List<VentaPosRequest.Pago> pagos,
            @Schema(description = "true para aceptar un vuelto distinto al calculado") Boolean confirmarVueltoDistinto) {}
}

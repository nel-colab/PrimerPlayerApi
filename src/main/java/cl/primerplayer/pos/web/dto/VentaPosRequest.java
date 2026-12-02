package cl.primerplayer.pos.web.dto;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Venta de mostrador. {@code pagos} usa el mismo formato que {@code Payment} del frontend:
 * {@code {method, amount, details}}. Pago mixto = varios elementos cuyos {@code amount} suman el total.
 */
public record VentaPosRequest(
        @NotNull @Valid List<Linea> lineas,
        @Valid List<Pago> pagos,
        @Schema(description = "true para aceptar un vuelto distinto al calculado (tras la advertencia cash-change-mismatch)")
        Boolean confirmarVueltoDistinto) {

    public record Linea(
            @Schema(example = "product", description = "product | event | rental (itemId = consola, quantity = 1)")
            @NotNull String type,
            @Schema(example = "42") @NotNull Long itemId,
            @Schema(example = "1") @NotNull Integer quantity,
            @Schema(example = "7", description = "variante (color, modelo…); obligatoria si el producto tiene variedad")
            Long varianteId,
            @Schema(example = "2026-12-05T15:17", description = "arriendo: inicio de la hora (hora de Chile o ISO con zona)")
            String inicio,
            @Schema(example = "60", description = "arriendo: 30 | 60") Integer minutos,
            @Schema(example = "Diego", description = "arriendo: quien juega (obligatorio)") @Size(max = 80) String nombre,
            @Schema(description = "arriendo: teléfono (opcional)") @Size(max = 20) String telefono) {}

    public record Pago(
            @Schema(example = "efectivo", description = "efectivo | debito | credito | prepago | transferencia | "
                    + "cartas-tcg | nota-credito") @NotNull String method,
            @Schema(example = "10000", description = "Parte del total cubierta con este pago (CLP)") @NotNull Long amount,
            @Valid Detalles details) {}

    public record Detalles(
            @Schema(description = "débito, crédito y prepago (obligatorio)") String receiptNumber,
            @Schema(description = "transferencia (obligatorio): id del comprobante ya subido") UUID transferProofId,
            @Schema(description = "cartas-tcg (obligatorio)") @Valid Carta tcgCard,
            @Schema(description = "efectivo (obligatorio): billetes recibidos") Long cashReceived,
            @Schema(description = "efectivo: vuelto entregado; si falta se usa el calculado") Long changeGiven) {}

    public record Carta(String name, String code, Long value) {}
}

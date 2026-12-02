package cl.primerplayer.checkout.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** Mismo formato para validar el carrito y para el checkout. Ítems repetidos: agrúpalos en una línea. */
public record CarritoRequest(@NotNull @Valid List<Linea> lineas) {

    public record Linea(
            @Schema(example = "product", description = "product | event | rental (itemId = consola, quantity = 1)")
            @NotNull String type,
            @Schema(example = "42") @NotNull Long itemId,
            @Schema(example = "2", description = "1 a 999") @NotNull Integer quantity,
            @Schema(example = "7", description = "variante (color, modelo…); obligatoria si el producto tiene variedad")
            Long varianteId,
            @Schema(example = "2026-12-05T15:17", description = "arriendo: inicio de la hora (hora de Chile o ISO con zona)")
            String inicio,
            @Schema(example = "60", description = "arriendo: 30 | 60") Integer minutos) {}
}

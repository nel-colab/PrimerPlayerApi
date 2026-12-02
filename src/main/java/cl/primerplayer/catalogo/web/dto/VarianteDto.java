package cl.primerplayer.catalogo.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Variante de un producto (color, modelo, edición…).
 *
 * @param id           al editar, la variante existente; {@code null} = nueva (nace con stock 0)
 * @param stock        solo en respuestas (se ajusta con {@code POST /admin/inventario/{id}/ajustes})
 */
public record VarianteDto(
        Long id,
        @Schema(example = "Sylveon", description = "null solo en un producto sin variedad") @Size(max = 80) String nombre,
        @Schema(description = "opcional: código propio de la variante") @Pattern(
                regexp = "^$|^([0-9]{8}|[0-9]{12}|[0-9]{13})$", message = "debe tener 8, 12 o 13 dígitos")
        String codigoBarras,
        @Schema(accessMode = Schema.AccessMode.READ_ONLY) Integer stock) {
}

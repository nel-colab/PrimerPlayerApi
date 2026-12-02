package cl.primerplayer.catalogo.web.dto;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** Forma del {@code Product} del frontend para la tienda pública. {@code imagenes}: URLs con la portada primero. */
public record ProductoPublicoResponse(
        long id,
        String nombre,
        String descripcion,
        @Schema(description = "CLP", example = "6990") long precio,
        @Schema(example = "tcg") String categoria,
        String tipo,
        String idioma,
        String marca,
        String plataforma,
        String franquicia,
        String linea,
        @Schema(description = "Máximo por cliente; null = sin límite") Integer limitePorUsuario,
        int stock,
        int popularidad,
        @Schema(description = "Fecha de ingreso") LocalDate fecha,
        @Schema(description = "URL de la portada") String imagen,
        List<String> imagenes,
        @Schema(description = "Con descuento vigente: precio sin descuento (precio = el rebajado); null si no hay")
        Long precioNormal,
        @Schema(description = "Porcentaje de descuento vigente; null si no hay") Integer descuento,
        @Schema(description = "Término del descuento vigente; null si no hay") java.time.Instant descuentoHasta,
        @Schema(description = "Qué distingue a las variantes (Color, Pokémon…); null = sin variedad") String etiquetaVariante,
        @Schema(description = "Variantes para elegir (vacía si el producto no tiene variedad)") List<VarianteDto> variantes) {
}

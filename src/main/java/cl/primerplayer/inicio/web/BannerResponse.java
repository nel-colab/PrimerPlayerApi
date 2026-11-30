package cl.primerplayer.inicio.web;

import java.time.OffsetDateTime;
import java.util.UUID;

import cl.primerplayer.inicio.api.BannersUseCase.Banner;
import cl.primerplayer.shared.api.FechasTienda;
import io.swagger.v3.oas.annotations.media.Schema;

/** Banner del carrusel. Las fechas van con el desfase de Chile. */
record BannerResponse(
        long id,
        @Schema(description = "nombre interno; el frontend lo usa como texto alternativo de la imagen") String titulo,
        UUID imagenId,
        @Schema(description = "URL pública de la imagen") String imagenUrl,
        @Schema(example = "/catalogo/tcg", description = "ruta interna al hacer clic; null = no es clicable") String url,
        OffsetDateTime inicio,
        OffsetDateTime termino,
        int orden) {

    static BannerResponse de(Banner b) {
        return new BannerResponse(b.id(), b.titulo(), b.imagenId(), b.imagenUrl(), b.url(),
                FechasTienda.enZona(b.inicio()), FechasTienda.enZona(b.termino()), b.orden());
    }
}

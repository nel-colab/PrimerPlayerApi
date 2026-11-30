package cl.primerplayer.inicio.web;

import java.util.UUID;

import cl.primerplayer.inicio.api.PanelesUseCase.Panel;
import io.swagger.v3.oas.annotations.media.Schema;

/** Panel de categoría del inicio. */
record PanelResponse(
        long id,
        @Schema(example = "TCG Pokémon") String titulo,
        @Schema(example = "/catalogo/tcg?franquicia=Pokémon", description = "ruta interna al hacer clic") String url,
        @Schema(description = "null = sin imagen") UUID imagenId,
        @Schema(description = "URL pública de la imagen (null si no tiene)") String imagenUrl,
        @Schema(allowableValues = {"izquierda", "derecha"}, description = "lado de la imagen; el título va al otro")
        String lado,
        int orden) {

    static PanelResponse de(Panel p) {
        return new PanelResponse(p.id(), p.titulo(), p.url(), p.imagenId(), p.imagenUrl(), p.lado().valor(),
                p.orden());
    }
}

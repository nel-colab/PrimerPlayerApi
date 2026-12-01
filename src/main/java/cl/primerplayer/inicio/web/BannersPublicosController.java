package cl.primerplayer.inicio.web;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import cl.primerplayer.inicio.api.BannersUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** Carrusel del inicio (público, sin token). */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Banners (público)")
class BannersPublicosController {

    private final BannersUseCase banners;

    @GetMapping("/banners")
    @Operation(summary = "Banners vigentes del inicio, por orden",
            description = "Solo los que están dentro de su vigencia (inicio <= ahora < término). Máximo 7.")
    List<BannerResponse> vigentes() {
        return banners.vigentes().stream().map(BannerResponse::publico).toList();
    }
}

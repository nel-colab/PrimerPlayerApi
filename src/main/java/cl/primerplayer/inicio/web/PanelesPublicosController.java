package cl.primerplayer.inicio.web;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import cl.primerplayer.inicio.api.PanelesUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** Paneles de categoría del inicio (público, sin token). */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Inicio (público)")
class PanelesPublicosController {

    private final PanelesUseCase paneles;

    @GetMapping("/inicio/paneles")
    @Operation(summary = "Paneles de categoría del inicio, por orden")
    List<PanelResponse> todos() {
        return paneles.publicados().stream().map(PanelResponse::publico).toList();
    }
}

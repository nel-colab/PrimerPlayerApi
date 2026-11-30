package cl.primerplayer.inicio.web;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import cl.primerplayer.inicio.api.PanelesUseCase;
import cl.primerplayer.inicio.api.PanelesUseCase.DatosPanel;
import cl.primerplayer.inicio.api.PanelesUseCase.LadoImagen;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

/**
 * Mantenedor de los paneles de categoría del inicio (solo ADMIN). La imagen (opcional) se sube antes con
 * {@code POST /admin/media/imagenes}.
 */
@RestController
@RequestMapping("/api/v1/admin/inicio/paneles")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Admin · Inicio")
@SecurityRequirement(name = "bearer")
class AdminPanelesController {

    private final PanelesUseCase paneles;

    @GetMapping
    @Operation(summary = "Paneles de categoría del inicio, por orden")
    List<PanelResponse> todos() {
        return paneles.todos().stream().map(PanelResponse::de).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Crear panel", description = "Máximo 12. Errores: panel-limit (409), validation (400).")
    PanelResponse crear(@Valid @RequestBody PanelRequest req) {
        return PanelResponse.de(paneles.crear(req.datos()));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Editar panel", description = "Errores: validation (400), item-unavailable (404).")
    PanelResponse actualizar(@PathVariable long id, @Valid @RequestBody PanelRequest req) {
        return PanelResponse.de(paneles.actualizar(id, req.datos()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Eliminar panel", description = "Errores: item-unavailable (404).")
    void eliminar(@PathVariable long id) {
        paneles.eliminar(id);
    }

    record PanelRequest(
            @Schema(example = "TCG Pokémon") @NotBlank @Size(max = 60) String titulo,
            @Schema(example = "/catalogo/tcg?franquicia=Pokémon") @NotBlank @Size(max = 300) String url,
            @Schema(description = "opcional: id devuelto por POST /admin/media/imagenes") UUID imagenId,
            @Schema(allowableValues = {"izquierda", "derecha"}, description = "opcional: derecha por defecto")
            @Pattern(regexp = "izquierda|derecha", message = "Usa izquierda o derecha.") String lado,
            @Schema(example = "10", description = "opcional: al crear va al final; al editar se mantiene")
            @Min(0) @Max(9999) Integer orden) {

        DatosPanel datos() {
            return new DatosPanel(titulo, url, imagenId, LadoImagen.de(lado), orden);
        }
    }
}

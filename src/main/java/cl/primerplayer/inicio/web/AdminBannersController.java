package cl.primerplayer.inicio.web;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import cl.primerplayer.inicio.api.BannersUseCase;
import cl.primerplayer.inicio.api.BannersUseCase.DatosBanner;
import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.shared.api.UsuarioActual;
import cl.primerplayer.shared.web.RechazoRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

/**
 * Mantenedor de banners del inicio (ADMIN o DISENADOR). Lo que crea o cambia un DISENADOR queda pendiente hasta que un
 * ADMIN lo aprueba. La imagen se sube antes con {@code POST /admin/media/imagenes}.
 */
@RestController
@RequestMapping("/api/v1/admin/banners")
@PreAuthorize("hasAnyRole('DISENADOR','ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Admin · Banners")
@SecurityRequirement(name = "bearer")
class AdminBannersController {

    private final BannersUseCase banners;

    @GetMapping
    @Operation(summary = "Todos los banners (vigentes, programados, vencidos y por aprobar), por orden")
    List<BannerResponse> todos() {
        return banners.todos().stream().map(BannerResponse::de).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Crear banner", description = "Máximo 7 en total. De un diseñador queda PENDIENTE (no se "
            + "muestra) hasta que un administrador lo apruebe. Errores: banner-limit (409), validation (400).")
    BannerResponse crear(@Valid @RequestBody BannerRequest req, @AuthenticationPrincipal UsuarioActual actor) {
        return BannerResponse.de(banners.crear(req.datos(), actor));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Editar banner", description = "De un diseñador sobre uno aprobado queda como propuesta: sigue "
            + "rigiendo lo aprobado. Errores: validation (400), item-unavailable (404).")
    BannerResponse actualizar(@PathVariable long id, @Valid @RequestBody BannerRequest req,
                              @AuthenticationPrincipal UsuarioActual actor) {
        return BannerResponse.de(banners.actualizar(id, req.datos(), actor));
    }

    @PostMapping("/{id}/aprobacion")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Aprobar (publica el alta o aplica los cambios propuestos)",
            description = "Errores: nothing-to-review (409), item-unavailable (404).")
    BannerResponse aprobar(@PathVariable long id, @AuthenticationPrincipal UsuarioActual actor) {
        return BannerResponse.de(banners.aprobar(id, actor.id()));
    }

    @PostMapping("/{id}/rechazo")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Rechazar el alta o descartar los cambios propuestos",
            description = "Errores: nothing-to-review (409), validation (400), item-unavailable (404).")
    BannerResponse rechazar(@PathVariable long id, @Valid @RequestBody RechazoRequest req,
                            @AuthenticationPrincipal UsuarioActual actor) {
        return BannerResponse.de(banners.rechazar(id, req.motivo(), actor.id()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Eliminar banner", description = "Un diseñador solo quita los que aún no se aprueban. "
            + "Errores: approval-required (409), item-unavailable (404).")
    void eliminar(@PathVariable long id, @AuthenticationPrincipal UsuarioActual actor) {
        banners.eliminar(id, actor);
    }

    /** Fechas en ISO 8601 o fecha-hora local de la tienda ({@code <input type="datetime-local">}). */
    record BannerRequest(
            @Schema(example = "Preventa Pokémon") @NotBlank @Size(max = 80) String titulo,
            @Schema(description = "id devuelto por POST /admin/media/imagenes") @NotNull UUID imagenId,
            @Schema(example = "/catalogo/tcg", description = "opcional: ruta interna de la tienda") @Size(max = 300) String url,
            @Schema(example = "2026-12-01T00:00") @NotBlank String inicio,
            @Schema(example = "2026-12-31T23:59") @NotBlank String termino,
            @Schema(example = "10", description = "opcional: al crear va al final; al editar se mantiene")
            @Min(0) @Max(9999) Integer orden) {

        DatosBanner datos() {
            return new DatosBanner(titulo, imagenId, url, FechasTienda.parse("inicio", inicio),
                    FechasTienda.parse("termino", termino), orden);
        }
    }
}

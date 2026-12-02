package cl.primerplayer.catalogo.web;

import java.util.List;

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

import cl.primerplayer.catalogo.api.AdministrarTiposProductoUseCase;
import cl.primerplayer.catalogo.api.AdministrarTiposProductoUseCase.DatosTipo;
import cl.primerplayer.catalogo.api.AdministrarTiposProductoUseCase.EditorialAdmin;
import cl.primerplayer.catalogo.api.AdministrarTiposProductoUseCase.TipoAdmin;
import cl.primerplayer.shared.api.UsuarioActual;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

/** Tipos de producto y editoriales (solo ADMIN), en la configuración de inventario del panel. */
@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Admin · Tipos de producto y editoriales")
@SecurityRequirement(name = "bearer")
class AdminTiposProductoController {

    private final AdministrarTiposProductoUseCase tipos;

    // ---------- tipos ----------

    @GetMapping("/tipos-producto")
    @Operation(summary = "Tipos de producto con su uso",
            description = "Por categoría. franquicia/editorial null = aplica a toda la categoría. valor = lo que "
                    + "guarda el producto (no cambia); nombre = lo que se muestra. enUso = no se puede eliminar.")
    List<TipoResponse> tipos() {
        return tipos.tipos().stream().map(TipoResponse::de).toList();
    }

    @PostMapping("/tipos-producto")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Crear tipo de producto",
            description = "categoriaId obligatoria; franquiciaId o editorialId opcionales (no ambos). "
                    + "Errores: product-type-exists (409), validation (400).")
    TipoResponse crearTipo(@Valid @RequestBody TipoRequest req, @AuthenticationPrincipal UsuarioActual usuario) {
        return TipoResponse.de(tipos.crearTipo(usuario.id(), req.datos()));
    }

    @PutMapping("/tipos-producto/{id}")
    @Operation(summary = "Renombrar, reordenar o cambiar a quién aplica un tipo",
            description = "La categoría no cambia. Errores: product-type-exists (409), product-type-in-use (409) si "
                    + "cambia la franquicia o editorial de un tipo en uso, not-found (404).")
    TipoResponse actualizarTipo(@PathVariable int id, @Valid @RequestBody TipoRequest req,
                                @AuthenticationPrincipal UsuarioActual usuario) {
        return TipoResponse.de(tipos.actualizarTipo(usuario.id(), id, req.datos()));
    }

    @DeleteMapping("/tipos-producto/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Eliminar tipo", description = "Solo si nunca se usó. product-type-in-use (409).")
    void eliminarTipo(@PathVariable int id, @AuthenticationPrincipal UsuarioActual usuario) {
        tipos.eliminarTipo(usuario.id(), id);
    }

    // ---------- editoriales ----------

    @GetMapping("/editoriales")
    @Operation(summary = "Editoriales con su uso")
    List<EditorialResponse> editoriales() {
        return tipos.editoriales().stream().map(EditorialResponse::de).toList();
    }

    @PostMapping("/editoriales")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Crear editorial", description = "Errores: publisher-exists (409), validation (400).")
    EditorialResponse crearEditorial(@Valid @RequestBody EditorialRequest req,
                                     @AuthenticationPrincipal UsuarioActual usuario) {
        return EditorialResponse.de(tipos.crearEditorial(usuario.id(), req.nombre()));
    }

    @PutMapping("/editoriales/{id}")
    @Operation(summary = "Renombrar editorial", description = "También cambia la marca de los productos que la usan. "
            + "Errores: publisher-exists (409), not-found (404).")
    EditorialResponse renombrarEditorial(@PathVariable int id, @Valid @RequestBody EditorialRequest req,
                                         @AuthenticationPrincipal UsuarioActual usuario) {
        return EditorialResponse.de(tipos.renombrarEditorial(usuario.id(), id, req.nombre()));
    }

    @DeleteMapping("/editoriales/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Eliminar editorial", description = "Solo si ningún producto ni tipo la usa. "
            + "publisher-in-use (409).")
    void eliminarEditorial(@PathVariable int id, @AuthenticationPrincipal UsuarioActual usuario) {
        tipos.eliminarEditorial(usuario.id(), id);
    }

    // ---------- DTO ----------

    record TipoRequest(Integer categoriaId, Integer franquiciaId, Integer editorialId,
                       @NotBlank @Size(max = 40) String nombre, @Min(0) @Max(9999) Integer orden) {
        DatosTipo datos() {
            return new DatosTipo(categoriaId, franquiciaId, editorialId, nombre, orden);
        }
    }

    record TipoResponse(int id, int categoriaId, String categoria, String categoriaTitulo, Integer franquiciaId,
                        String franquicia, Integer editorialId, String editorial, String valor, String nombre,
                        int orden, long productos, boolean enUso) {
        static TipoResponse de(TipoAdmin t) {
            return new TipoResponse(t.id(), t.categoriaId(), t.categoria(), t.categoriaTitulo(), t.franquiciaId(),
                    t.franquicia(), t.editorialId(), t.editorial(), t.valor(), t.nombre(), t.orden(), t.productos(),
                    t.enUso());
        }
    }

    record EditorialRequest(@NotBlank @Size(max = 60) String nombre) {}

    record EditorialResponse(int id, String nombre, long productos, boolean enUso) {
        static EditorialResponse de(EditorialAdmin e) {
            return new EditorialResponse(e.id(), e.nombre(), e.productos(), e.enUso());
        }
    }
}

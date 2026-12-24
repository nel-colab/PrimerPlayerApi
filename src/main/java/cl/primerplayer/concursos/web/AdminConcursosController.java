package cl.primerplayer.concursos.web;

import java.net.URI;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import cl.primerplayer.concursos.api.AdministrarConcursosUseCase;
import cl.primerplayer.concursos.api.AdministrarConcursosUseCase.BoletosMostrador;
import cl.primerplayer.concursos.api.AdministrarConcursosUseCase.LugarContacto;
import cl.primerplayer.concursos.web.dto.ConcursoDtos.ConcursoRequest;
import cl.primerplayer.concursos.web.dto.ConcursoDtos.ConcursoResponse;
import cl.primerplayer.concursos.web.dto.ConcursoDtos.ContactoRequest;
import cl.primerplayer.shared.api.UsuarioActual;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Sin endpoint para sortear, cerrar, agregar boletos ni tocar un concurso publicado: es intencional. */
@RestController
@RequestMapping("/api/v1/admin/concursos")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearer")
@Tag(name = "Concursos (tienda)")
class AdminConcursosController {

    private final AdministrarConcursosUseCase concursos;

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    List<ConcursoResponse> listar() {
        return concursos.listar().stream().map(ConcursoResponse::de).toList();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    ConcursoResponse obtener(@PathVariable long id) {
        return ConcursoResponse.de(concursos.obtener(id));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Crear borrador")
    ResponseEntity<ConcursoResponse> crear(@Valid @RequestBody ConcursoRequest req,
                                           @AuthenticationPrincipal UsuarioActual usuario) {
        var c = concursos.crear(req.datos(), usuario.id());
        return ResponseEntity.created(URI.create("/api/v1/admin/concursos/" + c.id())).body(ConcursoResponse.de(c));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Editar borrador", description = "contest-not-editable (409) si ya se publicó.")
    ConcursoResponse editar(@PathVariable long id, @Valid @RequestBody ConcursoRequest req) {
        return ConcursoResponse.de(concursos.editar(id, req.datos()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Eliminar borrador")
    ResponseEntity<Void> eliminar(@PathVariable long id) {
        concursos.eliminar(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/publicacion")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Publicar: fija las reglas para siempre", description = "contest-not-editable, contest-product-busy (409).")
    ConcursoResponse publicar(@PathVariable long id, @AuthenticationPrincipal UsuarioActual usuario) {
        return ConcursoResponse.de(concursos.publicar(id, usuario.id()));
    }

    @PostMapping("/{id}/cancelacion")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Cancelar un concurso publicado que aún no tiene boletos")
    ConcursoResponse cancelar(@PathVariable long id) {
        return ConcursoResponse.de(concursos.cancelar(id));
    }

    @GetMapping("/{id}/resultado")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Ganadores y suplentes con sus datos de contacto")
    List<LugarContacto> resultado(@PathVariable long id) {
        return concursos.resultado(id);
    }

    @GetMapping("/ventas/{codigo}")
    @PreAuthorize("hasAnyRole('VENDEDOR','ADMIN')")
    @Operation(summary = "Boletos de una venta de mostrador")
    List<BoletosMostrador> boletosDeVenta(@PathVariable String codigo) {
        return concursos.boletosDeVenta(codigo);
    }

    @PostMapping("/ventas/{codigo}/contacto")
    @PreAuthorize("hasAnyRole('VENDEDOR','ADMIN')")
    @Operation(summary = "Identificar al comprador de una venta de mostrador (una sola vez)")
    List<BoletosMostrador> identificar(@PathVariable String codigo, @Valid @RequestBody ContactoRequest req,
                                       @AuthenticationPrincipal UsuarioActual usuario) {
        return concursos.identificar(codigo, req.contacto(), usuario.id());
    }
}

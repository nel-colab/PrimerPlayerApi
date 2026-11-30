package cl.primerplayer.catalogo.web;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import cl.primerplayer.catalogo.api.ConsultarProductosAdminUseCase;
import cl.primerplayer.catalogo.web.dto.ProductoResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/**
 * Lectura por código de barras para el mostrador. La pistola lectora es un teclado: escribe el código donde está el
 * foco y presiona Enter. Para la API es lo mismo que tipearlo a mano: un GET común por código.
 */
@RestController
@PreAuthorize("hasAnyRole('VENDEDOR','ADMIN')")
@RequiredArgsConstructor
@Tag(name = "POS (mostrador)")
@SecurityRequirement(name = "bearer")
class PosProductosController {

    private final ConsultarProductosAdminUseCase consultar;
    private final CatalogoWebMapper mapper;
    private final cl.primerplayer.catalogo.api.DescuentosUseCase descuentos;

    @GetMapping("/api/v1/admin/pos/productos/codigo/{codigo}")
    @Operation(summary = "Buscar un producto por código de barras (pistola lectora o tipeo)",
            description = "Coincidencia exacta; solo productos publicados y no eliminados. Incluye stock para avisar "
                    + "si está agotado y el descuento vigente (oferta). 404 item-unavailable si no hay uno a la venta con ese código.")
    ResponseEntity<ProductoResponse> porCodigo(@PathVariable String codigo) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())   // el stock cambia con cada venta
                .body(conOferta(consultar.porCodigoBarras(codigo)));
    }

    /** Con descuento vigente, {@code oferta.precio} es lo que se cobra en el mostrador. */
    private ProductoResponse conOferta(cl.primerplayer.catalogo.api.ProductoAdmin p) {
        return ProductoResponse.conOferta(mapper.toResponse(p), descuentos.vigentes(java.util.List.of(p.id())).get(p.id()));
    }
}

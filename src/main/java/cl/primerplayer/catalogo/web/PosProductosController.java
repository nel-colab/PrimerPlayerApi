package cl.primerplayer.catalogo.web;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import cl.primerplayer.catalogo.api.CodigoBarrasAmbiguoException;
import cl.primerplayer.catalogo.api.ConsultarProductosAdminUseCase;
import cl.primerplayer.catalogo.api.ProductoAdmin;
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

    @GetMapping("/api/v1/admin/pos/productos/codigo/{codigo}/variantes")
    @Operation(summary = "Productos con ese código de barras (pistola lectora o tipeo)",
            description = "Coincidencia exacta; solo publicados y no eliminados, por id. Varios cuando el SKU es "
                    + "compartido entre variantes (Battle Deck Sylveon y Umbreon): el vendedor elige. Incluye stock y "
                    + "el descuento vigente (oferta). 404 item-unavailable si no hay ninguno a la venta.")
    ResponseEntity<List<ProductoResponse>> variantes(@PathVariable String codigo) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())   // el stock cambia con cada venta
                .body(conOferta(consultar.porCodigoBarras(codigo)));
    }

    @GetMapping("/api/v1/admin/pos/productos/codigo/{codigo}")
    @Operation(summary = "Buscar UN producto por código de barras",
            description = "Como /variantes, pero exige que el código identifique un solo producto. 409 barcode-ambiguous "
                    + "si varios lo comparten (usa /variantes); 404 item-unavailable si no hay ninguno a la venta.")
    ResponseEntity<ProductoResponse> porCodigo(@PathVariable String codigo) {
        List<ProductoResponse> encontrados = conOferta(consultar.porCodigoBarras(codigo));
        if (encontrados.size() > 1) {
            throw new CodigoBarrasAmbiguoException(codigo.strip(), encontrados.size());
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(encontrados.getFirst());
    }

    /** Con descuento vigente, {@code oferta.precio} es lo que se cobra en el mostrador. */
    private List<ProductoResponse> conOferta(List<ProductoAdmin> productos) {
        var ofertas = descuentos.vigentes(productos.stream().map(ProductoAdmin::id).toList());
        return productos.stream().map(p -> ProductoResponse.conOferta(mapper.toResponse(p), ofertas.get(p.id()))).toList();
    }
}

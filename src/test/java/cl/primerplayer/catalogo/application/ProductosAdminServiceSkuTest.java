package cl.primerplayer.catalogo.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import cl.primerplayer.catalogo.api.UmbralStockBajo;
import cl.primerplayer.catalogo.application.port.out.ProductoRepositorio;
import cl.primerplayer.catalogo.application.port.out.RevisionRepositorio;
import cl.primerplayer.catalogo.domain.Producto;
import cl.primerplayer.shared.api.RecursoNoEncontradoException;

/** SKU compartido entre variantes: búsqueda por código + nombre (importación) y por código (mostrador). */
class ProductosAdminServiceSkuTest {

    final ProductoRepositorio productos = mock(ProductoRepositorio.class);
    final ProductosAdminService service = new ProductosAdminService(productos, mock(RevisionRepositorio.class),
            mock(ReferenciasProducto.class), mock(UmbralStockBajo.class), Clock.systemUTC(),
            mock(ApplicationEventPublisher.class));

    @Test
    void porCodigoYNombre_sinCodigoONombre_noBusca() {
        assertThat(service.porCodigoYNombre(null, "Battle Deck Sylveon")).isEmpty();
        assertThat(service.porCodigoYNombre("  ", "Battle Deck Sylveon")).isEmpty();
        assertThat(service.porCodigoYNombre("2000000000039", null)).isEmpty();
        assertThat(service.porCodigoYNombre("2000000000039", "   ")).isEmpty();
        verify(productos, never()).buscarPorCodigoBarras(anyString());
    }

    @Test
    void porCodigoYNombre_sinProductosConEseCodigo_vacio() {
        when(productos.buscarPorCodigoBarras("2000000000039")).thenReturn(List.of());
        assertThat(service.porCodigoYNombre(" 2000000000039 ", "Battle Deck Sylveon")).isEmpty();
    }

    @Test
    void porCodigoBarras_nuloONingunoALaVenta_404() {
        when(productos.buscarPorCodigoBarras("")).thenReturn(List.of());
        assertThatThrownBy(() -> service.porCodigoBarras(null)).isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    void nombreClave_ignoraMayusculasTildesYEspacios() {
        assertThat(Producto.nombreClave("  Battle  Deck\tSylveón ")).isEqualTo("battle deck sylveon");
        assertThat(Producto.nombreClave("BATTLE DECK SYLVEON")).isEqualTo(Producto.nombreClave("battle deck sylveón"));
        assertThat(Producto.nombreClave("Battle Deck Umbreon")).isNotEqualTo(Producto.nombreClave("Battle Deck Sylveon"));
        assertThat(Producto.nombreClave(null)).isEmpty();
    }
}

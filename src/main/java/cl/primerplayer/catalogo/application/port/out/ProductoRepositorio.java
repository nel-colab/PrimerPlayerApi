package cl.primerplayer.catalogo.application.port.out;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import cl.primerplayer.catalogo.api.ConsultarProductosAdminUseCase.FiltroProductos;
import cl.primerplayer.catalogo.api.ConsultarProductosAdminUseCase.IndicadoresProductos;
import cl.primerplayer.catalogo.domain.Producto;
import cl.primerplayer.shared.api.Pagina;

/** Puerto de salida: persistencia de productos. Nunca escribe la columna {@code stock}. */
public interface ProductoRepositorio {

    /** Producto no eliminado. */
    Optional<Producto> buscarActivo(long id);

    /** Incluye eliminados (historial de revisiones). */
    Optional<Producto> buscarPorId(long id);

    /** Productos (eliminados o no) por id, para armar vistas en lote. */
    Map<Long, Producto> buscarPorIds(Collection<Long> ids);

    /** Productos no eliminados con ese código de barras exacto (el SKU se repite entre variantes), por id. */
    List<Producto> buscarPorCodigoBarras(String codigo);

    Optional<Producto> buscarPorNombreExacto(String nombre);

    List<Producto> todosActivos();

    /** Siguiente número de {@code producto_codigo_interno_seq} (no transaccional: dos llamadas nunca repiten). */
    long siguienteCorrelativoInterno();

    /** Algún producto, incluso eliminado, usa ese código (para no reutilizar un código interno generado). */
    boolean codigoBarrasEnUso(String codigo);

    /** @throws cl.primerplayer.catalogo.api.ProductoDuplicadoException */
    Producto guardarNuevo(Producto producto);

    /**
     * Guarda los cambios si la versión en la base sigue siendo {@code versionEsperada}.
     *
     * @throws cl.primerplayer.shared.api.ConflictoVersionException
     * @throws cl.primerplayer.catalogo.api.ProductoDuplicadoException
     */
    Producto actualizar(Producto producto, int versionEsperada);

    Pagina<Producto> buscar(FiltroProductos filtro, int umbralStockBajo);

    IndicadoresProductos indicadores(int umbralStockBajo);
}

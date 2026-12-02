package cl.primerplayer.catalogo.application.port.out;

import java.util.List;
import java.util.Optional;

import cl.primerplayer.catalogo.api.ConsultarCategoriasUseCase.NodoCategoria;

/** Puerto de salida: categorías y franquicias (datos maestros de solo lectura). */
public interface MaestrosCatalogoRepositorio {

    /** {@code Optional.empty()} si el slug no existe; si existe, indica si es hoja. */
    Optional<Boolean> categoriaEsHoja(String slug);

    boolean existeFranquicia(String nombre);

    List<NodoCategoria> arbolCategorias();

    List<String> franquicias();

    /**
     * Productos publicados, no eliminados y con stock, contados por categoría y por combinación de franquicia, tipo,
     * plataforma y marca. Ordenado por el {@code orden} de la categoría. Los valores vacíos llegan como {@code null}.
     */
    List<FilaEnUso> productosEnUso();

    record FilaEnUso(String slug, String titulo, String franquicia, String tipo, String plataforma, String marca,
                     long cantidad) {}
}

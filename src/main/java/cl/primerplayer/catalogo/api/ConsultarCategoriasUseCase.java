package cl.primerplayer.catalogo.api;

import java.util.List;

/** Puerto de entrada: datos maestros públicos para filtros y formularios. */
public interface ConsultarCategoriasUseCase {

    /** Árbol ordenado por {@code orden}. */
    List<NodoCategoria> arbol();

    /** Nombres de franquicias en orden alfabético. */
    List<String> franquicias();

    /**
     * Categorías en uso para el menú y los filtros de la tienda: solo las que tienen productos publicados, no
     * eliminados y con stock, en el orden de la categoría. Cada una trae los valores de sus subdivisiones (franquicia,
     * tipo, plataforma, marca) que también tienen stock, de mayor a menor cantidad de productos.
     */
    List<CategoriaEnUso> menu();

    /** Tipos de producto por categoría (en su orden): para el formulario de productos y los nombres en la tienda. */
    List<TipoProducto> tipos();

    /** Nombres de editoriales en orden alfabético (marca de los juegos de mesa). */
    List<String> editoriales();

    /**
     * @param categoria  slug de la categoría
     * @param valor      lo que guarda el producto en {@code tipo} (y usa el filtro {@code ?tipo=})
     * @param nombre     lo que se muestra
     * @param franquicia {@code null} = toda la categoría
     * @param editorial  {@code null} = toda la categoría
     */
    record TipoProducto(String categoria, String valor, String nombre, String franquicia, String editorial,
                        int orden) {}

    record NodoCategoria(String slug, String titulo, boolean hoja, List<NodoCategoria> hijos) {}

    /** Valor de una subdivisión con la cantidad de productos con stock que lo usan. */
    record ValorEnUso(String valor, long cantidad) {}

    /** Franquicia de una categoría, con los tipos de producto con stock que tiene dentro de ella. */
    record FranquiciaEnUso(String valor, long cantidad, List<ValorEnUso> tipos) {}

    record CategoriaEnUso(String slug, String titulo, long cantidad, List<FranquiciaEnUso> franquicias,
                          List<ValorEnUso> tipos, List<ValorEnUso> plataformas, List<ValorEnUso> marcas) {}
}

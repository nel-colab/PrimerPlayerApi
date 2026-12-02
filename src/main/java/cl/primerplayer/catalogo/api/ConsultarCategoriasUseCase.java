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

    record NodoCategoria(String slug, String titulo, boolean hoja, List<NodoCategoria> hijos) {}

    /** Valor de una subdivisión con la cantidad de productos con stock que lo usan. */
    record ValorEnUso(String valor, long cantidad) {}

    /** Franquicia de una categoría, con los tipos de producto con stock que tiene dentro de ella. */
    record FranquiciaEnUso(String valor, long cantidad, List<ValorEnUso> tipos) {}

    record CategoriaEnUso(String slug, String titulo, long cantidad, List<FranquiciaEnUso> franquicias,
                          List<ValorEnUso> tipos, List<ValorEnUso> plataformas, List<ValorEnUso> marcas) {}
}

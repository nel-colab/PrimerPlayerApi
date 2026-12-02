package cl.primerplayer.catalogo.api;

import java.util.List;

/**
 * Puerto de entrada (solo ADMIN): tipos de producto y editoriales, en la configuración de inventario.
 * <ul>
 *   <li>Un tipo pertenece a una categoría y, opcionalmente, a una franquicia (ETB → Pokémon) o a una editorial (juegos
 *   de mesa). Sin ninguna de las dos vale para toda la categoría.</li>
 *   <li>El producto guarda el {@code valor} del tipo, que no cambia; el {@code nombre} es lo que se muestra y se puede
 *   renombrar sin tocar los productos.</li>
 *   <li>Un tipo o editorial que alguna vez se usó en un producto no se elimina.</li>
 * </ul>
 */
public interface AdministrarTiposProductoUseCase {

    /** Tipos por categoría (en su orden), luego por {@code orden} y nombre. */
    List<TipoAdmin> tipos();

    TipoAdmin crearTipo(long actorId, DatosTipo datos);

    /** La categoría no cambia; a quién aplica (franquicia o editorial) solo cambia si ningún producto lo usa. */
    TipoAdmin actualizarTipo(long actorId, int id, DatosTipo datos);

    void eliminarTipo(long actorId, int id);

    /** Editoriales en orden alfabético. */
    List<EditorialAdmin> editoriales();

    EditorialAdmin crearEditorial(long actorId, String nombre);

    /** Renombra la editorial y la marca de los productos (y revisiones pendientes) que la usan. */
    EditorialAdmin renombrarEditorial(long actorId, int id, String nombre);

    void eliminarEditorial(long actorId, int id);

    /**
     * @param categoriaId  obligatoria (se ignora al actualizar)
     * @param franquiciaId {@code null} = todas las franquicias
     * @param editorialId  {@code null} = todas las editoriales; no puede venir junto con {@code franquiciaId}
     * @param orden        {@code null} = al final de su categoría (al crear) o sin cambio (al actualizar)
     */
    record DatosTipo(Integer categoriaId, Integer franquiciaId, Integer editorialId, String nombre, Integer orden) {}

    record TipoAdmin(int id, int categoriaId, String categoria, String categoriaTitulo, Integer franquiciaId,
                     String franquicia, Integer editorialId, String editorial, String valor, String nombre, int orden,
                     long productos, boolean enUso) {}

    record EditorialAdmin(int id, String nombre, long productos, boolean enUso) {}
}

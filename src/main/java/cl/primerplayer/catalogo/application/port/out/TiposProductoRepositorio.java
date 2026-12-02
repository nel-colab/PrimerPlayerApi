package cl.primerplayer.catalogo.application.port.out;

import java.util.List;
import java.util.Optional;

/** Puerto de salida: mantenedor de tipos de producto y editoriales. */
public interface TiposProductoRepositorio {

    List<FilaTipo> tipos();

    Optional<FilaTipo> tipo(int id);

    /** ¿Otro tipo de la categoría ya tiene ese texto como valor o como nombre (sin importar mayúsculas)? */
    boolean existeTipo(int categoriaId, String texto, Integer exceptoId);

    int siguienteOrden(int categoriaId);

    int crearTipo(int categoriaId, Integer franquiciaId, Integer editorialId, String valor, String nombre, int orden);

    void actualizarTipo(int id, Integer franquiciaId, Integer editorialId, String nombre, int orden);

    void eliminarTipo(int id);

    /** Slug de la categoría si existe, es hoja y no es la agrupadora {@code todos}. */
    Optional<String> categoriaAsignable(int categoriaId);

    boolean existeFranquicia(int id);

    List<FilaEditorial> editoriales();

    Optional<FilaEditorial> editorial(int id);

    boolean existeEditorial(String nombre, Integer exceptoId);

    int crearEditorial(String nombre);

    void renombrarEditorial(int id, String nombre);

    /** Cambia la marca de los productos que tenían la editorial anterior. @return productos cambiados */
    int renombrarMarcaEnProductos(String anterior, String nuevo);

    int renombrarMarcaEnRevisionesPendientes(String anterior, String nuevo);

    void eliminarEditorial(int id);

    /**
     * @param productos  productos de la categoría con ese tipo (también los eliminados)
     * @param revisiones revisiones que lo mencionan en sus datos propuestos o aprobados
     */
    record FilaTipo(int id, int categoriaId, String categoria, String categoriaTitulo, Integer franquiciaId,
                    String franquicia, Integer editorialId, String editorial, String valor, String nombre, int orden,
                    long productos, long revisiones) {

        public boolean enUso() {
            return productos > 0 || revisiones > 0;
        }
    }

    /**
     * @param productos productos con esa marca (también los eliminados)
     * @param tipos     tipos de producto que aplican solo a esta editorial
     */
    record FilaEditorial(int id, String nombre, long productos, long tipos, long revisiones) {

        public boolean enUso() {
            return productos > 0 || tipos > 0 || revisiones > 0;
        }
    }
}

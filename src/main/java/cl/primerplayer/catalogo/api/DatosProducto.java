package cl.primerplayer.catalogo.api;

import java.util.List;

/**
 * Datos editables de un producto (crear o reemplazar). El stock no está aquí: lo escribe solo {@code inventario}.
 *
 * @param categoria          slug de una categoría hoja
 * @param franquicia         nombre de una franquicia existente, o {@code null}
 * @param limitePorCliente   {@code null} = ilimitado
 * @param etiquetaVariante   la palabra con que la tienda nombra la variedad ("Color", "Pokémon", "Edición"…);
 *                           {@code null} = producto sin variedad (una sola variante, sin nombre)
 * @param variantes          variantes en el orden en que se muestran; vacía = no cambiar las que tenga
 */
public record DatosProducto(
        String nombre,
        String descripcion,
        long precio,
        String categoria,
        String tipo,
        String idioma,
        String marca,
        String plataforma,
        String franquicia,
        String linea,
        String codigoBarras,
        Integer limitePorCliente,
        boolean publicado,
        List<ImagenProducto> imagenes,
        String etiquetaVariante,
        List<DatosVariante> variantes) {

    public DatosProducto {
        imagenes = imagenes == null ? List.of() : List.copyOf(imagenes);
        variantes = variantes == null ? List.of() : List.copyOf(variantes);
    }

    /** Sin variantes indicadas (se mantienen las que tenga el producto). */
    public DatosProducto(String nombre, String descripcion, long precio, String categoria, String tipo, String idioma,
                         String marca, String plataforma, String franquicia, String linea, String codigoBarras,
                         Integer limitePorCliente, boolean publicado, List<ImagenProducto> imagenes) {
        this(nombre, descripcion, precio, categoria, tipo, idioma, marca, plataforma, franquicia, linea, codigoBarras,
                limitePorCliente, publicado, imagenes, null, List.of());
    }

    /** Los mismos datos con otras imágenes, publicación o variantes (para no repetir los 16 campos). */
    public DatosProducto con(boolean publicado, List<ImagenProducto> imagenes) {
        return new DatosProducto(nombre, descripcion, precio, categoria, tipo, idioma, marca, plataforma, franquicia,
                linea, codigoBarras, limitePorCliente, publicado, imagenes, etiquetaVariante, variantes);
    }

    /**
     * Imagen del producto: una URL {@code https://} externa o un {@code archivoId} subido a media (al leer, {@code url}
     * viene resuelta en ambos casos).
     */
    public record ImagenProducto(String url, boolean portada, java.util.UUID archivoId) {

        public ImagenProducto(String url, boolean portada) {
            this(url, portada, null);
        }
    }

    /**
     * Una variante (color, modelo, edición…).
     *
     * @param id           {@code null} = variante nueva
     * @param nombre       {@code null} solo en la variante única de un producto sin variedad
     * @param codigoBarras opcional: código propio de la variante (si no, se usa el del producto)
     * @param stock        solo lectura (lo escribe {@code inventario}); se ignora al guardar
     * @param imagen       foto opcional de la variante (archivo subido o URL https; {@code portada} no aplica): se
     *                     muestra como imagen principal cuando el cliente elige esta variante
     */
    public record DatosVariante(Long id, String nombre, String codigoBarras, int stock, ImagenProducto imagen) {

        public DatosVariante(Long id, String nombre, String codigoBarras, int stock) {
            this(id, nombre, codigoBarras, stock, null);
        }

        public DatosVariante(Long id, String nombre, String codigoBarras) {
            this(id, nombre, codigoBarras, 0, null);
        }
    }
}

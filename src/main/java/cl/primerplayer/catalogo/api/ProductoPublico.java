package cl.primerplayer.catalogo.api;

import java.time.LocalDate;
import java.util.List;

import cl.primerplayer.catalogo.api.DatosProducto.ImagenProducto;

/**
 * Vista pública de un producto: solo publicados y no eliminados. No expone código de barras, versión ni auditoría.
 * {@code stock} se muestra para que la tienda indique "agotado" o "últimas unidades". Con descuento vigente,
 * {@code precio} es el precio rebajado y {@code oferta} trae el normal, el porcentaje y el término.
 */
public record ProductoPublico(
        long id,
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
        Integer limitePorCliente,
        int stock,
        int popularidad,
        LocalDate fechaIngreso,
        List<ImagenProducto> imagenes,
        Oferta oferta) {

    public ProductoPublico {
        imagenes = imagenes == null ? List.of() : List.copyOf(imagenes);
    }

    /** Sin descuento. */
    public ProductoPublico(long id, String nombre, String descripcion, long precio, String categoria, String tipo,
                           String idioma, String marca, String plataforma, String franquicia, String linea,
                           Integer limitePorCliente, int stock, int popularidad, LocalDate fechaIngreso,
                           List<ImagenProducto> imagenes) {
        this(id, nombre, descripcion, precio, categoria, tipo, idioma, marca, plataforma, franquicia, linea,
                limitePorCliente, stock, popularidad, fechaIngreso, imagenes, null);
    }

    /** Con el descuento vigente: {@code precio} pasa a ser el precio a pagar (el que cobran web y mostrador). */
    public ProductoPublico conOferta(Oferta o) {
        return new ProductoPublico(id, nombre, descripcion, o.precioOferta(), categoria, tipo, idioma, marca,
                plataforma, franquicia, linea, limitePorCliente, stock, popularidad, fechaIngreso, imagenes, o);
    }
}

package cl.primerplayer.catalogo.web.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import cl.primerplayer.catalogo.api.EstadoAprobacion;
import io.swagger.v3.oas.annotations.media.Schema;

/** Forma del {@code Product} del frontend + campos del mantenedor ({@code stock}, {@code version}). */
public record ProductoResponse(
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
        String codigoBarras,
        Integer limitePorUsuario,
        int stock,
        LocalDate fecha,
        boolean publicado,
        String imagen,
        List<ImagenDto> imagenes,
        @Schema(description = "PENDIENTE | APROBADO | RECHAZADO. Solo un producto APROBADO puede publicarse.")
        EstadoAprobacion aprobacion,
        @Schema(description = "Hay una edición de un vendedor esperando aprobación; estos datos son los aprobados.")
        boolean cambioPendiente,
        int version,
        Instant actualizadoEn,
        @Schema(description = "Descuento vigente (precio sigue siendo el normal); null si no hay") Oferta oferta,
        @Schema(description = "Qué distingue a las variantes; null = sin variedad") String etiquetaVariante,
        @Schema(description = "Variantes con su stock (sin variedad: una, sin nombre)") List<VarianteDto> variantes) {

    /** Descuento vigente: el POS cobra {@code oferta.precio}. */
    public record Oferta(int porcentaje, long precio, Instant hasta) {}

    /** Estático: MapStruct tomaría un método de instancia como "setter fluido". */
    public static ProductoResponse conOferta(ProductoResponse r, cl.primerplayer.catalogo.api.Oferta o) {
        return o == null ? r : new ProductoResponse(r.id, r.nombre, r.descripcion, r.precio, r.categoria, r.tipo,
                r.idioma, r.marca, r.plataforma, r.franquicia, r.linea, r.codigoBarras, r.limitePorUsuario, r.stock,
                r.fecha, r.publicado, r.imagen, r.imagenes, r.aprobacion, r.cambioPendiente, r.version, r.actualizadoEn,
                new Oferta(o.porcentaje(), o.precioOferta(), o.hasta()), r.etiquetaVariante, r.variantes);
    }
}

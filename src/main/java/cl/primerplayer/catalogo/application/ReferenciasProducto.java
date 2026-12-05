package cl.primerplayer.catalogo.application;

import org.springframework.stereotype.Component;

import cl.primerplayer.catalogo.api.ConsultarCategoriasUseCase.TipoProducto;
import cl.primerplayer.catalogo.api.DatosProducto;
import cl.primerplayer.catalogo.application.port.out.MaestrosCatalogoRepositorio;
import cl.primerplayer.media.api.ArchivosUseCase;
import cl.primerplayer.shared.api.ValidacionException;
import lombok.RequiredArgsConstructor;

/**
 * Reglas de un producto que necesitan la base: categoría hoja, franquicia existente, tipo de producto configurado
 * para la categoría (y su franquicia o editorial) e imágenes subidas públicas.
 */
@Component
@RequiredArgsConstructor
class ReferenciasProducto {

    private final MaestrosCatalogoRepositorio maestros;
    private final ArchivosUseCase media;

    /** Valida y devuelve los datos con el tipo escrito como su valor canónico ("Sobres" → {@code sobres}). */
    DatosProducto validar(DatosProducto datos) {
        String categoria = datos.categoria().strip();
        Boolean hoja = maestros.categoriaEsHoja(categoria)
                .orElseThrow(() -> new ValidacionException("categoria", "La categoría no existe."));
        if (!hoja) {
            throw new ValidacionException("categoria", "La categoría debe ser una hoja, no una agrupadora.");
        }
        if (!vacio(datos.franquicia()) && !maestros.existeFranquicia(datos.franquicia().strip())) {
            throw new ValidacionException("franquicia", "La franquicia no existe.");
        }
        // Una imagen subida debe existir y ser pública: un comprobante privado nunca puede quedar como foto.
        for (var img : datos.imagenes()) {
            if (img.archivoId() != null && !media.esImagenPublica(img.archivoId())) {
                throw new ValidacionException("imagenes", "La imagen subida no existe o no es una imagen pública.");
            }
        }
        for (var v : datos.variantes()) {
            if (v.imagen() != null && v.imagen().archivoId() != null && !media.esImagenPublica(v.imagen().archivoId())) {
                throw new ValidacionException("variantes", "La foto de una variante no existe o no es una imagen pública.");
            }
        }
        if (vacio(datos.tipo())) {
            return datos;
        }
        TipoProducto tipo = maestros.tipoProducto(categoria, datos.tipo())
                .orElseThrow(() -> new ValidacionException("tipo", "El tipo \"" + datos.tipo().strip()
                        + "\" no existe en esta categoría: agrégalo en Configuración de inventario."));
        if (tipo.franquicia() != null && !tipo.franquicia().equalsIgnoreCase(texto(datos.franquicia()))) {
            throw new ValidacionException("tipo",
                    "El tipo " + tipo.nombre() + " es solo para la franquicia " + tipo.franquicia() + ".");
        }
        if (tipo.editorial() != null && !tipo.editorial().equalsIgnoreCase(texto(datos.marca()))) {
            throw new ValidacionException("tipo",
                    "El tipo " + tipo.nombre() + " es solo para la editorial " + tipo.editorial() + ".");
        }
        return conTipo(datos, tipo.valor());
    }

    private static DatosProducto conTipo(DatosProducto d, String tipo) {
        return new DatosProducto(d.nombre(), d.descripcion(), d.precio(), d.categoria(), tipo, d.idioma(), d.marca(),
                d.plataforma(), d.franquicia(), d.linea(), d.codigoBarras(), d.limitePorCliente(), d.publicado(),
                d.imagenes(), d.etiquetaVariante(), d.variantes());
    }

    private static boolean vacio(String s) {
        return s == null || s.isBlank();
    }

    private static String texto(String s) {
        return s == null ? "" : s.strip();
    }
}

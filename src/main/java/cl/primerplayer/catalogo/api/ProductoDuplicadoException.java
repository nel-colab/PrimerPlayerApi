package cl.primerplayer.catalogo.api;

import org.springframework.http.HttpStatus;

import cl.primerplayer.shared.api.ExcepcionNegocio;

/**
 * 409 {@code barcode-name-taken}: ya hay un producto activo con el mismo código de barras (SKU) y el mismo nombre.
 * El SKU puede repetirse entre variantes (Battle Deck Sylveon y Battle Deck Umbreon) siempre que el nombre sea
 * distinto; el nombre se compara sin mayúsculas, tildes ni espacios de más.
 */
public class ProductoDuplicadoException extends ExcepcionNegocio {

    public ProductoDuplicadoException(String codigo, String nombre) {
        super("barcode-name-taken", HttpStatus.CONFLICT,
                "Ya existe «%s» con el código de barras %s. Si es otra variante o edición, usa un nombre distinto."
                        .formatted(nombre, codigo));
    }
}

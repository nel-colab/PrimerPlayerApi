package cl.primerplayer.catalogo.api;

import org.springframework.http.HttpStatus;

import cl.primerplayer.shared.api.ExcepcionNegocio;

/** 409 {@code barcode-ambiguous}: varios productos a la venta comparten ese código de barras; hay que elegir uno. */
public class CodigoBarrasAmbiguoException extends ExcepcionNegocio {

    public CodigoBarrasAmbiguoException(String codigo, int cantidad) {
        super("barcode-ambiguous", HttpStatus.CONFLICT,
                "Hay %d productos con el código de barras %s: elige cuál.".formatted(cantidad, codigo));
    }
}

package cl.primerplayer.catalogo.api;

import org.springframework.http.HttpStatus;

import cl.primerplayer.shared.api.ExcepcionNegocio;

/** 409 {@code discount-overlap}: el producto ya tiene un descuento que se cruza con esas fechas. */
public class DescuentoSolapadoException extends ExcepcionNegocio {

    public DescuentoSolapadoException(String detalle) {
        super("discount-overlap", HttpStatus.CONFLICT, detalle);
    }
}

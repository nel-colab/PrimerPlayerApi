package cl.primerplayer.catalogo.api;

import org.springframework.http.HttpStatus;

import cl.primerplayer.shared.api.ExcepcionNegocio;

public class TipoProductoDuplicadoException extends ExcepcionNegocio {
    public TipoProductoDuplicadoException() {
        super("product-type-exists", HttpStatus.CONFLICT, "Ya existe un tipo con ese nombre en la categoría.");
    }
}

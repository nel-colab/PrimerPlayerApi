package cl.primerplayer.catalogo.api;

import org.springframework.http.HttpStatus;

import cl.primerplayer.shared.api.ExcepcionNegocio;

public class TipoProductoEnUsoException extends ExcepcionNegocio {
    public TipoProductoEnUsoException() {
        super("product-type-in-use", HttpStatus.CONFLICT, "El tipo ya se usó en productos: no se puede eliminar ni cambiar a quién aplica.");
    }
}

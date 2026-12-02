package cl.primerplayer.catalogo.api;

import org.springframework.http.HttpStatus;

import cl.primerplayer.shared.api.ExcepcionNegocio;

public class EditorialEnUsoException extends ExcepcionNegocio {
    public EditorialEnUsoException() {
        super("publisher-in-use", HttpStatus.CONFLICT, "La editorial ya se usó en productos o tipos y no se puede eliminar.");
    }
}

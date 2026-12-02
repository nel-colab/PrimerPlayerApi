package cl.primerplayer.catalogo.api;

import org.springframework.http.HttpStatus;

import cl.primerplayer.shared.api.ExcepcionNegocio;

public class EditorialDuplicadaException extends ExcepcionNegocio {
    public EditorialDuplicadaException() {
        super("publisher-exists", HttpStatus.CONFLICT, "Ya existe una editorial con ese nombre.");
    }
}

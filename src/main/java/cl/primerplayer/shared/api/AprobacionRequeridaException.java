package cl.primerplayer.shared.api;

import org.springframework.http.HttpStatus;

/** Un DISENADOR intentó quitar o publicar directamente algo que solo un ADMIN puede (409 {@code approval-required}). */
public class AprobacionRequeridaException extends ExcepcionNegocio {
    public AprobacionRequeridaException(String mensaje) {
        super("approval-required", HttpStatus.CONFLICT, mensaje);
    }
}

package cl.primerplayer.shared.api;

import org.springframework.http.HttpStatus;

/** Aprobar o rechazar algo que no espera revisión (409 {@code nothing-to-review}): otro ADMIN ya lo resolvió. */
public class NadaQueRevisarException extends ExcepcionNegocio {
    public NadaQueRevisarException() {
        super("nothing-to-review", HttpStatus.CONFLICT, "No hay nada pendiente de aprobación: ya se revisó.");
    }
}

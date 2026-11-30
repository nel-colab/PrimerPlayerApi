package cl.primerplayer.inicio.api;

import org.springframework.http.HttpStatus;

import cl.primerplayer.shared.api.ExcepcionNegocio;

public class LimitePanelesException extends ExcepcionNegocio {
    public LimitePanelesException() {
        super("panel-limit", HttpStatus.CONFLICT,
                "Solo se pueden tener " + PanelesUseCase.MAX_PANELES + " paneles. Elimina uno para agregar otro.");
    }
}

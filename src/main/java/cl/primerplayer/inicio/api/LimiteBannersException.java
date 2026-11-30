package cl.primerplayer.inicio.api;

import org.springframework.http.HttpStatus;

import cl.primerplayer.shared.api.ExcepcionNegocio;

public class LimiteBannersException extends ExcepcionNegocio {
    public LimiteBannersException() {
        super("banner-limit", HttpStatus.CONFLICT,
                "Solo se pueden tener " + BannersUseCase.MAX_BANNERS + " banners. Elimina uno para agregar otro.");
    }
}

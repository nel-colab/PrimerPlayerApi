package cl.primerplayer.concursos.api;

import org.springframework.http.HttpStatus;

import cl.primerplayer.shared.api.ExcepcionNegocio;

/** Errores 409 de los concursos. */
public class ConcursoException extends ExcepcionNegocio {

    private ConcursoException(String code, String detalle) {
        super(code, HttpStatus.CONFLICT, detalle);
    }

    public static ConcursoException noEditable(String detalle) {
        return new ConcursoException("contest-not-editable", detalle);
    }

    public static ConcursoException productoOcupado() {
        return new ConcursoException("contest-product-busy", "Este producto ya participa en otro concurso abierto.");
    }

    public static ConcursoException yaIdentificado() {
        return new ConcursoException("contest-contact-exists",
                "El comprador de esta venta ya fue identificado y no se puede cambiar.");
    }
}

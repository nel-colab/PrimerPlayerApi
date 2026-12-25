package cl.primerplayer.inicio.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import cl.primerplayer.shared.api.RevisionesRepositorio;

/**
 * Puerto de salida común a los contenidos del inicio que pasan por aprobación (banners y paneles).
 *
 * @param <N> datos por guardar
 * @param <F> fila guardada
 */
public interface ContenidoInicioRepositorio<N extends ContenidoInicioRepositorio.Datos,
        F extends ContenidoInicioRepositorio.Fila> extends AltasContenido, RevisionesRepositorio {

    /** Todos, por orden e id. */
    List<F> todos();

    Optional<F> porId(long id);

    long crear(N datos);

    void actualizar(long id, N datos, Instant ahora);

    /** Lo que el flujo de aprobación necesita de los datos por guardar. */
    interface Datos {
        String titulo();

        UUID imagenId();
    }

    /** Lo que el flujo de aprobación necesita de una fila. */
    interface Fila {
        long id();

        UUID imagenId();

        int orden();
    }
}

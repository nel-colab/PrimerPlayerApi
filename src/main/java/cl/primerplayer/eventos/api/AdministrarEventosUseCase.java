package cl.primerplayer.eventos.api;

import cl.primerplayer.shared.api.Rol;
import cl.primerplayer.shared.api.UsuarioActual;

/**
 * Puerto de entrada: mantenedor de eventos (VENDEDOR, ADMIN o DISENADOR). Lo que crea o cambia un DISENADOR no se
 * publica hasta que un ADMIN lo aprueba: un alta queda PENDIENTE y sin publicar; un cambio sobre uno aprobado queda
 * como propuesta y sigue rigiendo lo aprobado.
 */
public interface AdministrarEventosUseCase {

    /** Como la tienda (sin aprobación). */
    default EventoVista crear(DatosEvento datos) {
        return crear(datos, null);
    }

    /**
     * @param actor quien lo crea; si es DISENADOR (sin ser VENDEDOR ni ADMIN) queda pendiente de aprobación
     * @throws BloqueOcupadoException si choca con un cumpleaños (o, si es cumpleaños, con cualquier evento)
     */
    EventoVista crear(DatosEvento datos, UsuarioActual actor);

    /** Como la tienda, con el rol que define si puede cambiar el límite por cliente. */
    default EventoVista actualizar(long id, int versionEsperada, DatosEvento datos, Rol rol) {
        return actualizar(id, versionEsperada, datos, new UsuarioActual(0, null, rol));
    }

    /**
     * @throws cl.primerplayer.shared.api.ConflictoVersionException  versión distinta a {@code versionEsperada}
     * @throws cl.primerplayer.shared.api.LimiteSoloAdminException   VENDEDOR cambia un límite ya configurado
     * @throws BloqueOcupadoException
     */
    EventoVista actualizar(long id, int versionEsperada, DatosEvento datos, UsuarioActual actor);

    /**
     * @throws cl.primerplayer.shared.api.AprobacionRequeridaException publicar uno que aún no se aprueba
     */
    EventoVista cambiarPublicacion(long id, boolean publicado);

    /** Como la tienda. */
    default void eliminar(long id) {
        eliminar(id, null);
    }

    /**
     * Borrado lógico. Libera el bloque si era un cumpleaños.
     *
     * @throws cl.primerplayer.shared.api.AprobacionRequeridaException un DISENADOR quiere quitar uno aprobado
     */
    void eliminar(long id, UsuarioActual actor);

    /**
     * Solo ADMIN: publica el alta o aplica los cambios propuestos.
     *
     * @throws cl.primerplayer.shared.api.NadaQueRevisarException si no espera aprobación
     */
    EventoVista aprobar(long id, long adminId);

    /** Solo ADMIN: rechaza el alta o descarta los cambios propuestos, con motivo. */
    EventoVista rechazar(long id, String motivo, long adminId);

    /** Eventos que esperan aprobación. */
    long porRevisar();
}

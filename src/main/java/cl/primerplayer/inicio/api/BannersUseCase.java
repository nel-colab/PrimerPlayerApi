package cl.primerplayer.inicio.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import cl.primerplayer.shared.api.Revision;
import cl.primerplayer.shared.api.UsuarioActual;

/**
 * Puerto de entrada: banners del carrusel del inicio. La lectura pública devuelve solo los vigentes y aprobados; el
 * mantenedor (ADMIN o DISENADOR) ve todos, incluidos los programados, los vencidos y los que esperan aprobación.
 * Lo que crea o cambia un DISENADOR no se publica hasta que un ADMIN lo aprueba.
 */
public interface BannersUseCase {

    int MAX_BANNERS = 7;

    /** Vigentes ahora ({@code inicio <= ahora < termino}) y aprobados, por orden. */
    List<Banner> vigentes();

    /** Todos, por orden, con su estado de aprobación y la edición propuesta (si hay). */
    List<Banner> todos();

    /** Banners que esperan aprobación (altas pendientes o ediciones propuestas). */
    long porRevisar();

    /** Como ADMIN (sin aprobación). */
    default Banner crear(DatosBanner datos) {
        return crear(datos, null);
    }

    /**
     * @param actor quien lo crea; si es DISENADOR (sin ser ADMIN) queda pendiente de aprobación
     * @throws LimiteBannersException si ya hay {@link #MAX_BANNERS}
     * @throws cl.primerplayer.shared.api.ValidacionException datos inválidos (campo en {@code errors[].field})
     */
    Banner crear(DatosBanner datos, UsuarioActual actor);

    /** Como ADMIN (sin aprobación). */
    default Banner actualizar(long id, DatosBanner datos) {
        return actualizar(id, datos, null);
    }

    /**
     * Un DISENADOR que cambia un banner aprobado deja una propuesta: sigue rigiendo lo aprobado hasta que un ADMIN la
     * apruebe. Si el banner aún no se aprobó (o se rechazó), lo cambia y vuelve a quedar pendiente.
     *
     * @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si no existe
     */
    Banner actualizar(long id, DatosBanner datos, UsuarioActual actor);

    /** Como ADMIN. */
    default void eliminar(long id) {
        eliminar(id, null);
    }

    /**
     * @throws cl.primerplayer.shared.api.AprobacionRequeridaException un DISENADOR quiere quitar uno aprobado
     * @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si no existe
     */
    void eliminar(long id, UsuarioActual actor);

    /**
     * Solo ADMIN: publica el alta o aplica la edición propuesta.
     *
     * @throws cl.primerplayer.shared.api.NadaQueRevisarException si no espera aprobación
     */
    Banner aprobar(long id, long adminId);

    /** Solo ADMIN: rechaza el alta o descarta la edición propuesta, con motivo. */
    Banner rechazar(long id, String motivo, long adminId);

    /**
     * @param url   ruta interna opcional que empieza por {@code /} (p. ej. {@code /catalogo/tcg})
     * @param orden opcional: al crear, al final; al editar, se mantiene
     */
    record DatosBanner(String titulo, UUID imagenId, String url, Instant inicio, Instant termino, Integer orden) {}

    /**
     * @param imagenUrl URL pública de la imagen ({@code null} si el archivo ya no existe)
     * @param propuesta edición propuesta por un DISENADOR ({@code null} si no hay); sin revisión propia
     */
    record Banner(long id, String titulo, UUID imagenId, String imagenUrl, String url, Instant inicio, Instant termino,
                  int orden, Revision revision, Banner propuesta) {

        public Banner(long id, String titulo, UUID imagenId, String imagenUrl, String url, Instant inicio,
                      Instant termino, int orden) {
            this(id, titulo, imagenId, imagenUrl, url, inicio, termino, orden, Revision.aprobada(), null);
        }
    }
}

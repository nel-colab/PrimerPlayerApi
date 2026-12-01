package cl.primerplayer.inicio.api;

import java.util.List;
import java.util.UUID;

import cl.primerplayer.shared.api.Revision;
import cl.primerplayer.shared.api.UsuarioActual;

/**
 * Puerto de entrada: paneles de categoría del inicio (accesos con imagen de un personaje u objeto). La lectura
 * pública devuelve solo los aprobados; crear, editar y eliminar es para ADMIN o DISENADOR. Lo que crea o cambia un
 * DISENADOR no se publica hasta que un ADMIN lo aprueba.
 */
public interface PanelesUseCase {

    int MAX_PANELES = 12;

    /** Aprobados, por orden (lo que muestra la web). */
    List<Panel> publicados();

    /** Todos, por orden, con su estado de aprobación y la edición propuesta (si hay). */
    List<Panel> todos();

    /** Paneles que esperan aprobación (altas pendientes o ediciones propuestas). */
    long porRevisar();

    /** Como ADMIN (sin aprobación). */
    default Panel crear(DatosPanel datos) {
        return crear(datos, null);
    }

    /**
     * @param actor quien lo crea; si es DISENADOR (sin ser ADMIN) queda pendiente de aprobación
     * @throws LimitePanelesException si ya hay {@link #MAX_PANELES}
     * @throws cl.primerplayer.shared.api.ValidacionException datos inválidos (campo en {@code errors[].field})
     */
    Panel crear(DatosPanel datos, UsuarioActual actor);

    /** Como ADMIN (sin aprobación). */
    default Panel actualizar(long id, DatosPanel datos) {
        return actualizar(id, datos, null);
    }

    /**
     * Un DISENADOR que cambia un panel aprobado deja una propuesta: sigue rigiendo lo aprobado hasta que un ADMIN la
     * apruebe. Si el panel aún no se aprobó (o se rechazó), lo cambia y vuelve a quedar pendiente.
     *
     * @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si no existe
     */
    Panel actualizar(long id, DatosPanel datos, UsuarioActual actor);

    /** Como ADMIN. */
    default void eliminar(long id) {
        eliminar(id, null);
    }

    /**
     * @throws cl.primerplayer.shared.api.AprobacionRequeridaException un DISENADOR quiere quitar uno aprobado
     * @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si no existe
     */
    void eliminar(long id, UsuarioActual actor);

    /** Solo ADMIN: publica el alta o aplica la edición propuesta. */
    Panel aprobar(long id, long adminId);

    /** Solo ADMIN: rechaza el alta o descarta la edición propuesta, con motivo. */
    Panel rechazar(long id, String motivo, long adminId);

    /** Lado del panel en que se muestra la imagen; el título va al lado contrario. */
    enum LadoImagen {
        IZQUIERDA, DERECHA;

        /** Valor del contrato REST y de la base: {@code izquierda} / {@code derecha}. */
        public String valor() {
            return name().toLowerCase();
        }

        /** @return {@code null} si no corresponde a ningún lado */
        public static LadoImagen de(String valor) {
            for (LadoImagen l : values()) {
                if (l.valor().equals(valor)) {
                    return l;
                }
            }
            return null;
        }
    }

    /**
     * @param url      ruta interna obligatoria que empieza por {@code /} (p. ej. {@code /catalogo/tcg})
     * @param imagenId opcional: sin imagen, el panel muestra solo el título
     * @param lado     opcional: derecha por defecto
     * @param orden    opcional: al crear, al final; al editar, se mantiene
     */
    record DatosPanel(String titulo, String url, UUID imagenId, LadoImagen lado, Integer orden) {}

    /**
     * @param imagenUrl URL pública de la imagen ({@code null} si no tiene o el archivo ya no existe)
     * @param propuesta edición propuesta por un DISENADOR ({@code null} si no hay); sin revisión propia
     */
    record Panel(long id, String titulo, String url, UUID imagenId, String imagenUrl, LadoImagen lado, int orden,
                 Revision revision, Panel propuesta) {

        public Panel(long id, String titulo, String url, UUID imagenId, String imagenUrl, LadoImagen lado, int orden) {
            this(id, titulo, url, imagenId, imagenUrl, lado, orden, Revision.aprobada(), null);
        }
    }
}

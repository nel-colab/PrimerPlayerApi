package cl.primerplayer.inicio.api;

import java.util.List;
import java.util.UUID;

/**
 * Puerto de entrada: paneles de categoría del inicio (accesos con imagen de un personaje u objeto). La lectura es
 * pública; crear, editar y eliminar es solo para ADMIN.
 */
public interface PanelesUseCase {

    int MAX_PANELES = 12;

    /** Todos, por orden. */
    List<Panel> todos();

    /**
     * @throws LimitePanelesException si ya hay {@link #MAX_PANELES}
     * @throws cl.primerplayer.shared.api.ValidacionException datos inválidos (campo en {@code errors[].field})
     */
    Panel crear(DatosPanel datos);

    /** @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si no existe */
    Panel actualizar(long id, DatosPanel datos);

    /** @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si no existe */
    void eliminar(long id);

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

    /** @param imagenUrl URL pública de la imagen ({@code null} si no tiene o el archivo ya no existe) */
    record Panel(long id, String titulo, String url, UUID imagenId, String imagenUrl, LadoImagen lado, int orden) {}
}

package cl.primerplayer.inicio.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Puerto de entrada: banners del carrusel del inicio. La lectura pública devuelve solo los vigentes; el mantenedor
 * (solo ADMIN) ve todos, incluidos los programados y los vencidos.
 */
public interface BannersUseCase {

    int MAX_BANNERS = 7;

    /** Vigentes ahora ({@code inicio <= ahora < termino}), por orden. */
    List<Banner> vigentes();

    /** Todos, por orden. */
    List<Banner> todos();

    /**
     * @throws LimiteBannersException si ya hay {@link #MAX_BANNERS}
     * @throws cl.primerplayer.shared.api.ValidacionException datos inválidos (campo en {@code errors[].field})
     */
    Banner crear(DatosBanner datos);

    /** @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si no existe */
    Banner actualizar(long id, DatosBanner datos);

    /** @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si no existe */
    void eliminar(long id);

    /**
     * @param url   ruta interna opcional que empieza por {@code /} (p. ej. {@code /catalogo/tcg})
     * @param orden opcional: al crear, al final; al editar, se mantiene
     */
    record DatosBanner(String titulo, UUID imagenId, String url, Instant inicio, Instant termino, Integer orden) {}

    /** @param imagenUrl URL pública de la imagen ({@code null} si el archivo ya no existe) */
    record Banner(long id, String titulo, UUID imagenId, String imagenUrl, String url, Instant inicio, Instant termino,
                  int orden) {}
}

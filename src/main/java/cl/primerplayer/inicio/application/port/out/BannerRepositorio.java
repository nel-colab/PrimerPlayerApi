package cl.primerplayer.inicio.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import cl.primerplayer.shared.api.RevisionesRepositorio;

/** Puerto de salida: persistencia de banners (incluye sus columnas de aprobación). */
public interface BannerRepositorio extends RevisionesRepositorio {

    /** Vigentes en {@code ahora} ({@code inicio <= ahora < termino}) y aprobados, por orden e id. */
    List<FilaBanner> vigentes(Instant ahora);

    /** Todos, por orden e id. */
    List<FilaBanner> todos();

    Optional<FilaBanner> porId(long id);

    /**
     * Serializa las altas (lock de la transacción actual) para que dos creaciones simultáneas no superen el máximo.
     * Llamar antes de {@link #contar()}.
     */
    void bloquearAltas();

    long contar();

    /** Orden para un banner nuevo: al final. */
    int siguienteOrden();

    long crear(NuevoBanner datos);

    void actualizar(long id, NuevoBanner datos, Instant ahora);

    /** @return filas borradas (0 si no existía) */
    int eliminar(long id);

    record NuevoBanner(String titulo, UUID imagenId, String url, Instant inicio, Instant termino, int orden) {}

    record FilaBanner(long id, String titulo, UUID imagenId, String url, Instant inicio, Instant termino, int orden) {}
}

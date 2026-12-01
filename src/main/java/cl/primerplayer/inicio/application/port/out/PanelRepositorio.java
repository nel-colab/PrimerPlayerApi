package cl.primerplayer.inicio.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import cl.primerplayer.inicio.api.PanelesUseCase.LadoImagen;
import cl.primerplayer.shared.api.RevisionesRepositorio;

/** Puerto de salida: persistencia de los paneles de categoría del inicio (incluye sus columnas de aprobación). */
public interface PanelRepositorio extends RevisionesRepositorio {

    /** Aprobados, por orden e id. */
    List<FilaPanel> publicados();

    /** Todos, por orden e id. */
    List<FilaPanel> todos();

    Optional<FilaPanel> porId(long id);

    /** Serializa las altas (lock de la transacción actual) para no superar el máximo. Llamar antes de {@link #contar()}. */
    void bloquearAltas();

    long contar();

    /** Orden para un panel nuevo: al final. */
    int siguienteOrden();

    long crear(NuevoPanel datos);

    void actualizar(long id, NuevoPanel datos, Instant ahora);

    /** @return filas borradas (0 si no existía) */
    int eliminar(long id);

    record NuevoPanel(String titulo, String url, UUID imagenId, LadoImagen lado, int orden) {}

    record FilaPanel(long id, String titulo, String url, UUID imagenId, LadoImagen lado, int orden) {}
}

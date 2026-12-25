package cl.primerplayer.inicio.application.port.out;

import java.util.List;
import java.util.UUID;

import cl.primerplayer.inicio.api.PanelesUseCase.LadoImagen;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio.FilaPanel;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio.NuevoPanel;

/** Puerto de salida: persistencia de los paneles de categoría del inicio (incluye sus columnas de aprobación). */
public interface PanelRepositorio extends ContenidoInicioRepositorio<NuevoPanel, FilaPanel> {

    /** Aprobados, por orden e id. */
    List<FilaPanel> publicados();

    record NuevoPanel(String titulo, String url, UUID imagenId, LadoImagen lado, int orden) implements Datos {}

    record FilaPanel(long id, String titulo, String url, UUID imagenId, LadoImagen lado, int orden) implements Fila {}
}

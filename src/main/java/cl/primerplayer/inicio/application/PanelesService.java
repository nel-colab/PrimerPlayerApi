package cl.primerplayer.inicio.application;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.inicio.api.LimitePanelesException;
import cl.primerplayer.inicio.api.PanelesUseCase;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio.FilaPanel;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio.NuevoPanel;
import cl.primerplayer.media.api.ArchivosUseCase;
import cl.primerplayer.shared.api.RecursoNoEncontradoException;
import cl.primerplayer.shared.api.ValidacionException;

/**
 * Paneles de categoría del inicio. Reglas: máximo {@value PanelesUseCase#MAX_PANELES}, título obligatorio, ruta
 * interna obligatoria, imagen opcional (pública, subida a media) y lado derecha por defecto.
 */
@Service
class PanelesService implements PanelesUseCase {

    static final int MAX_TITULO = 60;
    static final int MAX_ORDEN = 9999;

    private final PanelRepositorio repo;
    private final ArchivosUseCase media;
    private final Clock clock;

    PanelesService(PanelRepositorio repo, ArchivosUseCase media, Clock clock) {
        this.repo = repo;
        this.media = media;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Panel> todos() {
        return conImagenes(repo.todos());
    }

    @Override
    @Transactional
    public Panel crear(DatosPanel datos) {
        NuevoPanel validado = validar(datos, null);
        repo.bloquearAltas();
        if (repo.contar() >= MAX_PANELES) {
            throw new LimitePanelesException();
        }
        int orden = datos.orden() == null ? repo.siguienteOrden() : validado.orden();
        long id = repo.crear(new NuevoPanel(validado.titulo(), validado.url(), validado.imagenId(), validado.lado(),
                orden));
        return panel(id);
    }

    @Override
    @Transactional
    public Panel actualizar(long id, DatosPanel datos) {
        FilaPanel antes = fila(id);
        repo.actualizar(id, validar(datos, antes.orden()), clock.instant());
        return panel(id);
    }

    @Override
    @Transactional
    public void eliminar(long id) {
        if (repo.eliminar(id) == 0) {
            throw new RecursoNoEncontradoException("El panel no existe.");
        }
    }

    // ---------- reglas ----------

    /** @param ordenActual orden si no viene uno ({@code null} al crear: se calcula después del lock) */
    private NuevoPanel validar(DatosPanel d, Integer ordenActual) {
        String titulo = titulo(d.titulo());
        String url = RutasInternas.normalizar(d.url());
        if (url == null) {
            throw new ValidacionException("url", "Indica a qué página de la tienda lleva el panel, p. ej. /catalogo/tcg.");
        }
        if (d.imagenId() != null && !media.esImagenPublica(d.imagenId())) {
            throw new ValidacionException("imagenId", "La imagen no existe. Súbela de nuevo.");
        }
        int orden = d.orden() == null ? Objects.requireNonNullElse(ordenActual, 0) : orden(d.orden());
        LadoImagen lado = d.lado() == null ? LadoImagen.DERECHA : d.lado();
        return new NuevoPanel(titulo, url, d.imagenId(), lado, orden);
    }

    static String titulo(String titulo) {
        String t = titulo == null ? "" : titulo.strip().replaceAll("\\s+", " ");
        if (t.isEmpty() || t.length() > MAX_TITULO) {
            throw new ValidacionException("titulo", "El título es obligatorio (máx. " + MAX_TITULO + " caracteres).");
        }
        return t;
    }

    private static int orden(int orden) {
        if (orden < 0 || orden > MAX_ORDEN) {
            throw new ValidacionException("orden", "El orden debe estar entre 0 y " + MAX_ORDEN + ".");
        }
        return orden;
    }

    private FilaPanel fila(long id) {
        return repo.porId(id).orElseThrow(() -> new RecursoNoEncontradoException("El panel no existe."));
    }

    private Panel panel(long id) {
        return conImagenes(List.of(fila(id))).getFirst();
    }

    /** URLs públicas de todas las imágenes con una sola consulta a media. */
    private List<Panel> conImagenes(List<FilaPanel> filas) {
        List<UUID> ids = filas.stream().map(FilaPanel::imagenId).filter(Objects::nonNull).distinct().toList();
        Map<UUID, String> urls = media.urlsPublicas(ids);
        return filas.stream()
                .map(f -> new Panel(f.id(), f.titulo(), f.url(), f.imagenId(),
                        f.imagenId() == null ? null : urls.get(f.imagenId()), f.lado(), f.orden()))
                .toList();
    }
}

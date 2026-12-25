package cl.primerplayer.inicio.application;

import java.time.Clock;
import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.inicio.api.LimitePanelesException;
import cl.primerplayer.inicio.api.PanelesUseCase;
import cl.primerplayer.inicio.api.PanelesUseCase.DatosPanel;
import cl.primerplayer.inicio.api.PanelesUseCase.Panel;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio.FilaPanel;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio.NuevoPanel;
import cl.primerplayer.media.api.ArchivosUseCase;
import cl.primerplayer.shared.api.Revision;
import cl.primerplayer.shared.api.UsuarioActual;
import cl.primerplayer.shared.api.ValidacionException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Paneles de categoría del inicio. Reglas: máximo {@value PanelesUseCase#MAX_PANELES}, título obligatorio, ruta
 * interna obligatoria, imagen opcional (pública, subida a media) y lado derecha por defecto. El flujo de aprobación
 * está en {@link ContenidoInicioService}.
 */
@Service
class PanelesService extends ContenidoInicioService<DatosPanel, NuevoPanel, FilaPanel, Panel>
        implements PanelesUseCase {

    static final int MAX_TITULO = 60;

    private final PanelRepositorio repo;

    PanelesService(PanelRepositorio repo, ArchivosUseCase media, Clock clock, ApplicationEventPublisher eventos,
                   JsonMapper json) {
        super(repo, media, clock, eventos, json, NuevoPanel.class, "panel");
        this.repo = repo;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Panel> publicados() {
        return listarPublicos(repo.publicados());
    }

    @Override
    @Transactional(readOnly = true)
    public List<Panel> todos() {
        return listarTodos();
    }

    @Override
    @Transactional(readOnly = true)
    public long porRevisar() {
        return repo.porRevisar();
    }

    @Override
    @Transactional
    public Panel crear(DatosPanel datos, UsuarioActual actor) {
        return crearContenido(datos, actor);
    }

    @Override
    @Transactional
    public Panel actualizar(long id, DatosPanel datos, UsuarioActual actor) {
        return actualizarContenido(id, datos, actor);
    }

    @Override
    @Transactional
    public void eliminar(long id, UsuarioActual actor) {
        eliminarContenido(id, actor);
    }

    @Override
    @Transactional
    public Panel aprobar(long id, long adminId) {
        return aprobarContenido(id, adminId);
    }

    @Override
    @Transactional
    public Panel rechazar(long id, String motivo, long adminId) {
        return rechazarContenido(id, motivo, adminId);
    }

    // ---------- reglas ----------

    @Override
    NuevoPanel validar(DatosPanel d, int ordenPorDefecto) {
        String titulo = titulo(d.titulo(), MAX_TITULO, "El título");
        String url = RutasInternas.normalizar(d.url());
        if (url == null) {
            throw new ValidacionException("url", "Indica a qué página de la tienda lleva el panel, p. ej. /catalogo/tcg.");
        }
        if (d.imagenId() != null) {
            imagenPublica(d.imagenId(), "La imagen no existe. Súbela de nuevo.");
        }
        int orden = orden(d.orden(), ordenPorDefecto);
        LadoImagen lado = d.lado() == null ? LadoImagen.DERECHA : d.lado();
        return new NuevoPanel(titulo, url, d.imagenId(), lado, orden);
    }

    @Override
    void comprobarCupo(long usados) {
        if (usados >= MAX_PANELES) {
            throw new LimitePanelesException();
        }
    }

    // ---------- conversiones ----------

    @Override
    Integer ordenPedido(DatosPanel d) {
        return d.orden();
    }

    @Override
    DatosPanel datosDe(NuevoPanel p) {
        return new DatosPanel(p.titulo(), p.url(), p.imagenId(), p.lado(), p.orden());
    }

    @Override
    NuevoPanel conOrden(NuevoPanel p, int orden) {
        return new NuevoPanel(p.titulo(), p.url(), p.imagenId(), p.lado(), orden);
    }

    @Override
    Panel contenido(FilaPanel f, String imagenUrl, Revision revision, Panel propuesta) {
        return new Panel(f.id(), f.titulo(), f.url(), f.imagenId(), imagenUrl, f.lado(), f.orden(), revision, propuesta);
    }

    @Override
    Panel propuesta(long id, NuevoPanel p, String imagenUrl) {
        return new Panel(id, p.titulo(), p.url(), p.imagenId(), imagenUrl, p.lado(), p.orden(), null, null);
    }
}

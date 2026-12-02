package cl.primerplayer.catalogo.application;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.catalogo.api.AdministrarTiposProductoUseCase;
import cl.primerplayer.catalogo.api.EditorialDuplicadaException;
import cl.primerplayer.catalogo.api.EditorialEnUsoException;
import cl.primerplayer.catalogo.api.TipoProductoDuplicadoException;
import cl.primerplayer.catalogo.api.TipoProductoEnUsoException;
import cl.primerplayer.catalogo.application.port.out.TiposProductoRepositorio;
import cl.primerplayer.catalogo.application.port.out.TiposProductoRepositorio.FilaEditorial;
import cl.primerplayer.catalogo.application.port.out.TiposProductoRepositorio.FilaTipo;
import cl.primerplayer.catalogo.events.MaestroCatalogoCambiado;
import cl.primerplayer.shared.api.RecursoNoEncontradoException;
import cl.primerplayer.shared.api.ValidacionException;
import tools.jackson.databind.json.JsonMapper;

/** Mantenedor de tipos de producto y editoriales (solo ADMIN). */
@Service
class TiposProductoService implements AdministrarTiposProductoUseCase {

    static final int MAX_TIPO = 40;
    static final int MAX_EDITORIAL = 60;
    static final int MAX_ORDEN = 9999;

    private final TiposProductoRepositorio repo;
    private final ApplicationEventPublisher eventos;
    private final Clock clock;
    private final JsonMapper json;

    TiposProductoService(TiposProductoRepositorio repo, ApplicationEventPublisher eventos, Clock clock,
                         JsonMapper json) {
        this.repo = repo;
        this.eventos = eventos;
        this.clock = clock;
        this.json = json;
    }

    // ---------- tipos ----------

    @Override
    @Transactional(readOnly = true)
    public List<TipoAdmin> tipos() {
        return repo.tipos().stream().map(TiposProductoService::aTipo).toList();
    }

    @Override
    @Transactional
    public TipoAdmin crearTipo(long actorId, DatosTipo d) {
        if (d.categoriaId() == null || repo.categoriaAsignable(d.categoriaId()).isEmpty()) {
            throw new ValidacionException("categoriaId", "Elige una categoría.");
        }
        String nombre = nombre(d.nombre(), MAX_TIPO, "nombre");
        validarAmbito(d);
        if (repo.existeTipo(d.categoriaId(), nombre, null)) {
            throw new TipoProductoDuplicadoException();
        }
        int orden = d.orden() == null ? repo.siguienteOrden(d.categoriaId()) : orden(d.orden());
        int id;
        try {
            // El valor que guarda el producto es el nombre con que nace; después solo cambia el nombre visible.
            id = repo.crearTipo(d.categoriaId(), d.franquiciaId(), d.editorialId(), nombre, nombre, orden);
        } catch (DuplicateKeyException e) {   // otra solicitud creó el mismo tipo al mismo tiempo
            throw new TipoProductoDuplicadoException();
        }
        FilaTipo creado = tipo(id);
        auditar(actorId, "tipo_producto", id, "TIPO_PRODUCTO_CREADO", null, datos(creado));
        return aTipo(creado);
    }

    @Override
    @Transactional
    public TipoAdmin actualizarTipo(long actorId, int id, DatosTipo d) {
        FilaTipo antes = tipo(id);
        String nombre = nombre(d.nombre(), MAX_TIPO, "nombre");
        validarAmbito(d);
        boolean cambiaAmbito = !Objects.equals(antes.franquiciaId(), d.franquiciaId())
                || !Objects.equals(antes.editorialId(), d.editorialId());
        if (cambiaAmbito && antes.enUso()) {
            throw new TipoProductoEnUsoException();
        }
        if (repo.existeTipo(antes.categoriaId(), nombre, id)) {
            throw new TipoProductoDuplicadoException();
        }
        int orden = d.orden() == null ? antes.orden() : orden(d.orden());
        try {
            repo.actualizarTipo(id, d.franquiciaId(), d.editorialId(), nombre, orden);
        } catch (DuplicateKeyException e) {
            throw new TipoProductoDuplicadoException();
        }
        FilaTipo despues = tipo(id);
        auditar(actorId, "tipo_producto", id, "TIPO_PRODUCTO_EDITADO", datos(antes), datos(despues));
        return aTipo(despues);
    }

    @Override
    @Transactional
    public void eliminarTipo(long actorId, int id) {
        FilaTipo t = tipo(id);
        if (t.enUso()) {
            throw new TipoProductoEnUsoException();
        }
        repo.eliminarTipo(id);
        auditar(actorId, "tipo_producto", id, "TIPO_PRODUCTO_ELIMINADO", datos(t), null);
    }

    private void validarAmbito(DatosTipo d) {
        if (d.franquiciaId() != null && d.editorialId() != null) {
            throw new ValidacionException("editorialId", "Un tipo aplica a una franquicia o a una editorial, no a ambas.");
        }
        if (d.franquiciaId() != null && !repo.existeFranquicia(d.franquiciaId())) {
            throw new ValidacionException("franquiciaId", "La franquicia no existe.");
        }
        if (d.editorialId() != null && repo.editorial(d.editorialId()).isEmpty()) {
            throw new ValidacionException("editorialId", "La editorial no existe.");
        }
    }

    // ---------- editoriales ----------

    @Override
    @Transactional(readOnly = true)
    public List<EditorialAdmin> editoriales() {
        return repo.editoriales().stream().map(TiposProductoService::aEditorial).toList();
    }

    @Override
    @Transactional
    public EditorialAdmin crearEditorial(long actorId, String nombre) {
        String n = nombre(nombre, MAX_EDITORIAL, "nombre");
        if (repo.existeEditorial(n, null)) {
            throw new EditorialDuplicadaException();
        }
        int id;
        try {
            id = repo.crearEditorial(n);
        } catch (DuplicateKeyException e) {
            throw new EditorialDuplicadaException();
        }
        auditar(actorId, "editorial", id, "EDITORIAL_CREADA", null, Map.of("nombre", n));
        return aEditorial(editorial(id));
    }

    @Override
    @Transactional
    public EditorialAdmin renombrarEditorial(long actorId, int id, String nombre) {
        FilaEditorial antes = editorial(id);
        String n = nombre(nombre, MAX_EDITORIAL, "nombre");
        if (n.equals(antes.nombre())) {
            return aEditorial(antes);
        }
        if (repo.existeEditorial(n, id)) {
            throw new EditorialDuplicadaException();
        }
        try {
            repo.renombrarEditorial(id, n);
        } catch (DuplicateKeyException e) {
            throw new EditorialDuplicadaException();
        }
        repo.renombrarMarcaEnProductos(antes.nombre(), n);
        repo.renombrarMarcaEnRevisionesPendientes(antes.nombre(), n);
        auditar(actorId, "editorial", id, "EDITORIAL_EDITADA", Map.of("nombre", antes.nombre()), Map.of("nombre", n));
        return aEditorial(editorial(id));
    }

    @Override
    @Transactional
    public void eliminarEditorial(long actorId, int id) {
        FilaEditorial e = editorial(id);
        if (e.enUso()) {
            throw new EditorialEnUsoException();
        }
        try {
            repo.eliminarEditorial(id);
        } catch (DataIntegrityViolationException ex) {   // un tipo la tomó entre la revisión y el borrado
            throw new EditorialEnUsoException();
        }
        auditar(actorId, "editorial", id, "EDITORIAL_ELIMINADA", Map.of("nombre", e.nombre()), null);
    }

    // ---------- reglas ----------

    private static String nombre(String texto, int max, String campo) {
        String n = texto == null ? "" : texto.strip().replaceAll("\\s+", " ");
        if (n.isEmpty() || n.length() > max) {
            throw new ValidacionException(campo, "El nombre es obligatorio (máx. " + max + " caracteres).");
        }
        return n;
    }

    private static int orden(int orden) {
        if (orden < 0 || orden > MAX_ORDEN) {
            throw new ValidacionException("orden", "El orden debe estar entre 0 y " + MAX_ORDEN + ".");
        }
        return orden;
    }

    private FilaTipo tipo(int id) {
        return repo.tipo(id).orElseThrow(() -> new RecursoNoEncontradoException("El tipo de producto no existe."));
    }

    private FilaEditorial editorial(int id) {
        return repo.editorial(id).orElseThrow(() -> new RecursoNoEncontradoException("La editorial no existe."));
    }

    private static Map<String, Object> datos(FilaTipo t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("categoria", t.categoria());
        m.put("franquicia", t.franquicia());
        m.put("editorial", t.editorial());
        m.put("valor", t.valor());
        m.put("nombre", t.nombre());
        m.put("orden", t.orden());
        return m;
    }

    private void auditar(long actorId, String entidad, int id, String accion, Map<String, ?> antes,
                         Map<String, ?> despues) {
        eventos.publishEvent(new MaestroCatalogoCambiado(actorId, entidad, id, accion,
                antes == null ? null : json.writeValueAsString(antes),
                despues == null ? null : json.writeValueAsString(despues), clock.instant()));
    }

    private static TipoAdmin aTipo(FilaTipo t) {
        return new TipoAdmin(t.id(), t.categoriaId(), t.categoria(), t.categoriaTitulo(), t.franquiciaId(),
                t.franquicia(), t.editorialId(), t.editorial(), t.valor(), t.nombre(), t.orden(), t.productos(),
                t.enUso());
    }

    private static EditorialAdmin aEditorial(FilaEditorial e) {
        return new EditorialAdmin(e.id(), e.nombre(), e.productos(), e.enUso());
    }
}

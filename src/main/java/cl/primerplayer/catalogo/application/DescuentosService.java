package cl.primerplayer.catalogo.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.catalogo.api.AdministrarProductosUseCase.Actor;
import cl.primerplayer.catalogo.api.DescuentoSolapadoException;
import cl.primerplayer.catalogo.api.DescuentosUseCase;
import cl.primerplayer.catalogo.api.Oferta;
import cl.primerplayer.catalogo.api.ProductoPublico;
import cl.primerplayer.catalogo.api.RevisionNoPendienteException;
import cl.primerplayer.catalogo.application.port.out.CatalogoPublicoRepositorio;
import cl.primerplayer.catalogo.application.port.out.DescuentoRepositorio;
import cl.primerplayer.catalogo.application.port.out.DescuentoRepositorio.Fila;
import cl.primerplayer.catalogo.events.DescuentoEnRevision;
import cl.primerplayer.catalogo.events.MaestroCatalogoCambiado;
import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.shared.api.RecursoNoEncontradoException;
import cl.primerplayer.shared.api.ValidacionException;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
class DescuentosService implements DescuentosUseCase {

    /** Los terminados se listan hasta 30 días después. */
    static final Duration HISTORIAL = Duration.ofDays(30);
    /** Los rechazados se listan 7 días (para que el vendedor vea el motivo). */
    static final Duration RECHAZADOS = Duration.ofDays(7);

    private final DescuentoRepositorio descuentos;
    private final CatalogoPublicoRepositorio catalogo;
    private final ApplicationEventPublisher eventos;
    private final JsonMapper json;
    private final Clock clock;

    // ---------- crear y cambiar ----------

    @Override
    @Transactional
    public Resultado crear(long productoId, int porcentaje, Instant inicio, Instant termino, Actor actor) {
        Instant ahora = ahora();
        Instant desde = inicio == null || inicio.isBefore(ahora) ? ahora : inicio;
        validarPorcentaje(porcentaje);
        if (termino == null || !termino.isAfter(desde)) {
            throw new ValidacionException("termino", "El término debe ser posterior al inicio y a este momento.");
        }
        var producto = descuentos.bloquearProducto(productoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("El producto no existe o fue eliminado."));
        if (descuentos.seCruza(productoId, desde, termino, false, null)) {
            throw new DescuentoSolapadoException(
                    "«%s» ya tiene un descuento en esas fechas: quítalo o elige otras.".formatted(producto.nombre()));
        }
        boolean propuesta = !actor.esAdmin();
        long id = descuentos.insertar(productoId, porcentaje, desde, termino, actor.usuarioId(), ahora, propuesta);
        DescuentoVista vista = vista(id, ahora);
        auditar(actor.usuarioId(), id, propuesta ? "DESCUENTO_PROPUESTO" : "DESCUENTO_CREADO", null, vista, ahora);
        if (propuesta) {
            avisar(vista, null, porcentaje, actor.usuarioId(), ahora);
        }
        return new Resultado(vista, propuesta);
    }

    @Override
    @Transactional
    public Resultado cambiarPorcentaje(long id, int porcentaje, Actor actor) {
        validarPorcentaje(porcentaje);
        Instant ahora = ahora();
        DescuentoVista antes = vista(id, ahora);
        boolean propuesta = !actor.esAdmin();
        boolean nuevoPendiente = antes.aprobacion() == Aprobacion.PENDIENTE;
        // Admin: rige ya. Vendedor sobre un nuevo aún pendiente: cambia su propuesta. Vendedor sobre uno aprobado:
        // queda como cambio propuesto y sigue rigiendo el % aprobado.
        boolean ok = !propuesta || nuevoPendiente
                ? descuentos.cambiarPorcentaje(id, porcentaje, ahora)
                : descuentos.proponerPorcentaje(id, porcentaje, actor.usuarioId(), ahora);
        if (!ok) {
            throw new RecursoNoEncontradoException("El descuento ya terminó o fue rechazado.");
        }
        DescuentoVista despues = vista(id, ahora);
        auditar(actor.usuarioId(), id, propuesta ? "DESCUENTO_CAMBIO_PROPUESTO" : "DESCUENTO_MODIFICADO", antes,
                despues, ahora);
        if (propuesta) {
            avisar(despues, nuevoPendiente ? null : antes.porcentaje(), porcentaje, actor.usuarioId(), ahora);
        }
        return new Resultado(despues, propuesta);
    }

    // ---------- aprobación ----------

    @Override
    @Transactional
    public DescuentoVista aprobar(long id, long adminId) {
        Instant ahora = ahora();
        DescuentoVista antes = vista(id, ahora);
        if (!antes.pendiente()) {
            throw new RevisionNoPendienteException(antes.aprobacion().name());
        }
        if (antes.aprobacion() == Aprobacion.PENDIENTE) {
            // Mientras esperaba, pudo aprobarse otro descuento del producto en las mismas fechas.
            descuentos.bloquearProducto(antes.productoId());
            if (descuentos.seCruza(antes.productoId(), antes.inicio(), antes.termino(), true, id)) {
                throw new DescuentoSolapadoException("«%s» ya tiene un descuento aprobado en esas fechas."
                        .formatted(antes.producto()));
            }
        }
        if (!descuentos.aprobar(id, adminId, ahora)) {
            throw new RecursoNoEncontradoException("El descuento ya terminó.");
        }
        DescuentoVista despues = vista(id, ahora);
        auditar(adminId, id, "DESCUENTO_APROBADO", antes, despues, ahora);
        return despues;
    }

    @Override
    @Transactional
    public DescuentoVista rechazar(long id, String motivo, long adminId) {
        String m = motivo == null ? "" : motivo.strip();
        if (m.length() < 3 || m.length() > MAX_MOTIVO) {
            throw new ValidacionException("motivo", "Indica el motivo del rechazo (3 a " + MAX_MOTIVO + " caracteres).");
        }
        Instant ahora = ahora();
        DescuentoVista antes = vista(id, ahora);
        if (!antes.pendiente() || !descuentos.rechazar(id, m, adminId, ahora)) {
            throw new RevisionNoPendienteException(antes.aprobacion().name());
        }
        DescuentoVista despues = vista(id, ahora);
        auditar(adminId, id, "DESCUENTO_RECHAZADO", antes, despues, ahora);
        return despues;
    }

    @Override
    @Transactional
    public DescuentoVista quitar(long id, long adminId) {
        Instant ahora = ahora();
        DescuentoVista antes = vista(id, ahora);
        if (!descuentos.quitar(id, ahora)) {
            throw new RecursoNoEncontradoException("El descuento ya terminó.");
        }
        DescuentoVista despues = descuentos.porId(id).map(f -> vista(f, ahora)).orElse(null);   // null = se eliminó
        auditar(adminId, id, "DESCUENTO_QUITADO", antes, despues, ahora);
        return despues != null ? despues : new DescuentoVista(antes.id(), antes.productoId(), antes.producto(),
                antes.precioNormal(), antes.porcentaje(), antes.precioOferta(), antes.inicio(), ahora,
                EstadoDescuento.TERMINADO, antes.aprobacion(), null, null, antes.motivoRechazo());
    }

    // ---------- lectura ----------

    @Override
    @Transactional(readOnly = true)
    public List<DescuentoVista> listar(boolean incluirTerminados) {
        Instant ahora = ahora();
        return descuentos.desde(incluirTerminados ? ahora.minus(HISTORIAL) : ahora, ahora.minus(RECHAZADOS)).stream()
                .map(f -> vista(f, ahora))
                // pendientes primero (bandeja del admin), luego vigentes, programados, terminados y rechazados
                .sorted(Comparator.comparingInt(DescuentosService::orden).thenComparing(DescuentoVista::inicio))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Oferta> vigentes(Collection<Long> productoIds) {
        return descuentos.vigentes(productoIds, ahora()).stream()
                .collect(Collectors.toMap(Fila::productoId, DescuentosService::oferta, (a, b) -> a));
    }

    @Override
    @Transactional(readOnly = true)
    public OfertasVigentes ofertas() {
        List<Fila> filas = descuentos.vigentesPublicados(ahora());
        if (filas.isEmpty()) {
            return new OfertasVigentes(null, List.of());
        }
        Map<Long, ProductoPublico> productos = catalogo.visibles(filas.stream().map(Fila::productoId).toList()).stream()
                .collect(Collectors.toMap(ProductoPublico::id, Function.identity()));
        Map<Long, ProductoPublico> enOrden = new LinkedHashMap<>();
        for (Fila f : filas) {   // ya vienen del que termina antes al que termina después
            ProductoPublico p = productos.get(f.productoId());
            if (p != null) {
                enOrden.putIfAbsent(p.id(), p.conOferta(Oferta.de(p.precio(), f.porcentaje(), f.termino())));
            }
        }
        return new OfertasVigentes(filas.getFirst().termino(), List.copyOf(enOrden.values()));
    }

    // ---------- apoyo ----------

    /** PostgreSQL guarda microsegundos (y redondea): sin truncar, "desde ahora" podría quedar en el futuro. */
    private Instant ahora() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private DescuentoVista vista(long id, Instant ahora) {
        return descuentos.porId(id).map(f -> vista(f, ahora))
                .orElseThrow(() -> new RecursoNoEncontradoException("El descuento no existe."));
    }

    private static int orden(DescuentoVista d) {
        if (d.aprobacion() == Aprobacion.RECHAZADO) {
            return 4;
        }
        if (d.pendiente()) {
            return 0;
        }
        return switch (d.estado()) {
            case VIGENTE -> 1;
            case PROGRAMADO -> 2;
            case TERMINADO -> 3;
        };
    }

    private static void validarPorcentaje(int porcentaje) {
        if (porcentaje < PORCENTAJE_MIN || porcentaje > PORCENTAJE_MAX) {
            throw new ValidacionException("porcentaje",
                    "El descuento debe estar entre " + PORCENTAJE_MIN + " % y " + PORCENTAJE_MAX + " %.");
        }
    }

    static Oferta oferta(Fila f) {
        return Oferta.de(f.precioNormal(), f.porcentaje(), f.termino());
    }

    static DescuentoVista vista(Fila f, Instant ahora) {
        EstadoDescuento estado = f.inicio().isAfter(ahora) ? EstadoDescuento.PROGRAMADO
                : f.termino().isAfter(ahora) ? EstadoDescuento.VIGENTE : EstadoDescuento.TERMINADO;
        Integer propuesto = f.porcentajePropuesto();
        return new DescuentoVista(f.id(), f.productoId(), f.producto(), f.precioNormal(), f.porcentaje(),
                Oferta.precioConDescuento(f.precioNormal(), f.porcentaje()), f.inicio(), f.termino(), estado,
                Aprobacion.valueOf(f.aprobacion()), propuesto,
                propuesto == null ? null : Oferta.precioConDescuento(f.precioNormal(), propuesto), f.motivoRechazo());
    }

    /** Correo a los administradores (después del commit, en notificaciones). */
    private void avisar(DescuentoVista d, Integer actual, int propuesto, long solicitante, Instant ahora) {
        eventos.publishEvent(new DescuentoEnRevision(d.id(), d.productoId(), d.producto(), d.precioNormal(), actual,
                propuesto, Oferta.precioConDescuento(d.precioNormal(), propuesto), d.inicio(), d.termino(), solicitante,
                ahora));
    }

    private void auditar(long actorId, long id, String accion, DescuentoVista antes, DescuentoVista despues,
                         Instant ahora) {
        eventos.publishEvent(new MaestroCatalogoCambiado(actorId, "descuento", Math.toIntExact(id), accion,
                antes == null ? null : json.writeValueAsString(datos(antes)),
                despues == null ? null : json.writeValueAsString(datos(despues)), ahora));
    }

    private static Map<String, Object> datos(DescuentoVista d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("productoId", d.productoId());
        m.put("producto", d.producto());
        m.put("porcentaje", d.porcentaje());
        m.put("precioNormal", d.precioNormal());
        m.put("precioOferta", d.precioOferta());
        m.put("inicio", FechasTienda.enZona(d.inicio()).toString());
        m.put("termino", FechasTienda.enZona(d.termino()).toString());
        m.put("aprobacion", d.aprobacion().name());
        if (d.porcentajePropuesto() != null) {
            m.put("porcentajePropuesto", d.porcentajePropuesto());
        }
        if (d.motivoRechazo() != null) {
            m.put("motivoRechazo", d.motivoRechazo());
        }
        return m;
    }
}

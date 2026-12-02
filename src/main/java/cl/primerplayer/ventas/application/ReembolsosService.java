package cl.primerplayer.ventas.application;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.eventos.api.ArriendosOperaciones;
import cl.primerplayer.eventos.api.CuposInsuficientesException;
import cl.primerplayer.eventos.api.InscripcionesOperaciones;
import cl.primerplayer.identidad.api.ConsultarUsuarioUseCase;
import cl.primerplayer.identidad.api.UsuarioResumen;
import cl.primerplayer.inventario.api.InventarioOperaciones;
import cl.primerplayer.inventario.api.InventarioOperaciones.LineaStock;
import cl.primerplayer.inventario.api.TipoMovimiento;
import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.shared.api.RecursoNoEncontradoException;
import cl.primerplayer.shared.api.ValidacionException;
import cl.primerplayer.ventas.api.ConsultarPedidosUseCase;
import cl.primerplayer.ventas.api.IdempotenciaConflictoException;
import cl.primerplayer.ventas.api.ReembolsoInvalidoException;
import cl.primerplayer.ventas.api.ReembolsosUseCase;
import cl.primerplayer.ventas.api.VentaMostradorUseCase;
import cl.primerplayer.ventas.api.VentaWebUseCase.PedidoCreado;
import cl.primerplayer.ventas.application.port.out.PedidoRepositorio;
import cl.primerplayer.ventas.application.port.out.ReembolsoRepositorio;
import cl.primerplayer.ventas.application.port.out.ReembolsoRepositorio.ItemNuevo;
import cl.primerplayer.ventas.application.port.out.ReembolsoRepositorio.ItemVenta;
import cl.primerplayer.ventas.application.port.out.ReembolsoRepositorio.NuevaFila;
import cl.primerplayer.ventas.domain.Pedido;
import cl.primerplayer.ventas.domain.ReglasReembolso;
import cl.primerplayer.ventas.events.ReembolsoRegistrado;
import tools.jackson.databind.json.JsonMapper;

@Service
class ReembolsosService implements ReembolsosUseCase {

    static final int MAX_LINEAS = 50;

    private final ReembolsoRepositorio reembolsos;
    private final PedidoRepositorio pedidos;
    private final ConsultarPedidosUseCase consultas;
    private final InventarioOperaciones inventario;
    private final InscripcionesOperaciones inscripciones;
    private final ArriendosOperaciones arriendos;
    private final VentaMostradorUseCase ventaMostrador;
    private final ConsultarUsuarioUseCase usuarios;
    private final ApplicationEventPublisher eventos;
    private final JsonMapper json;
    private final Clock clock;
    private final int plazoDias;

    ReembolsosService(ReembolsoRepositorio reembolsos, PedidoRepositorio pedidos, ConsultarPedidosUseCase consultas,
                      InventarioOperaciones inventario, InscripcionesOperaciones inscripciones,
                      ArriendosOperaciones arriendos, VentaMostradorUseCase ventaMostrador,
                      ConsultarUsuarioUseCase usuarios, ApplicationEventPublisher eventos, JsonMapper json, Clock clock,
                      @Value("${pp.reembolsos.plazo-dias:30}") int plazoDias) {
        this.reembolsos = reembolsos;
        this.pedidos = pedidos;
        this.consultas = consultas;
        this.inventario = inventario;
        this.inscripciones = inscripciones;
        this.arriendos = arriendos;
        this.ventaMostrador = ventaMostrador;
        this.usuarios = usuarios;
        this.eventos = eventos;
        this.json = json;
        this.clock = clock;
        this.plazoDias = plazoDias;
    }

    // ---------- consultas ----------

    @Override
    @Transactional(readOnly = true)
    public VentaReembolsable reembolsable(String codigoVenta) {
        Pedido p = venta(codigoVenta);
        Instant limite = ReglasReembolso.plazoHasta(p.pagadoEn(), p.creadoEn(), plazoDias);
        String detalle = ReglasReembolso.motivoNoElegible(p.canal(), p.estado());
        String motivo = detalle == null ? null : "refund-not-eligible";
        if (motivo == null && !ReglasReembolso.dentroDelPlazo(limite, clock.instant())) {
            motivo = "refund-window-expired";
            detalle = mensajePlazo(limite);
        }
        List<ItemReembolsable> items = reembolsos.itemsDe(p.id()).stream()
                .map(i -> new ItemReembolsable(i.tipo(), i.itemId(), i.nombre(), i.cantidad(), i.reembolsada(),
                        i.disponible(), i.precioUnitario(), i.varianteId()))
                .toList();
        return new VentaReembolsable(consultas.porCodigo(p.codigo()), limite, motivo, detalle, items,
                conNombres(reembolsos.delPedido(p.id())));
    }

    @Override
    @Transactional(readOnly = true)
    public ReembolsoVista porCodigo(String codigo) {
        return reembolsos.porCodigo(codigo).map(this::conNombre)
                .orElseThrow(() -> new RecursoNoEncontradoException("El reembolso no existe."));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReembolsoVista> entre(Instant desde, Instant hasta) {
        return conNombres(reembolsos.entre(desde, hasta));
    }

    // ---------- registro ----------

    @Override
    @Transactional(propagation = Propagation.MANDATORY)   // la abre el POS
    public Optional<ReembolsoVista> previo(UUID idempotencyKey, String hash) {
        reembolsos.bloquearClave(idempotencyKey);
        return reembolsos.porIdempotencia(idempotencyKey).map(p -> {
            if (!p.hash().equals(hash)) {
                throw new IdempotenciaConflictoException();
            }
            return conNombre(reembolsos.porId(p.id()).orElseThrow());
        });
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)   // la abre el POS, junto con la venta de cambio y sus pagos
    public ReembolsoVista registrar(NuevoReembolso c) {
        String motivo = validarForma(c);
        Pedido p = venta(c.codigoVenta());
        String noElegible = ReglasReembolso.motivoNoElegible(p.canal(), p.estado());
        if (noElegible != null) {
            throw ReembolsoInvalidoException.noElegible(noElegible);
        }
        Instant ahora = clock.instant();
        Instant limite = ReglasReembolso.plazoHasta(p.pagadoEn(), p.creadoEn(), plazoDias);
        if (!ReglasReembolso.dentroDelPlazo(limite, ahora)) {
            throw ReembolsoInvalidoException.plazoVencido(mensajePlazo(limite));
        }

        Map<String, ItemVenta> items = reembolsos.itemsDe(p.id()).stream()
                .collect(Collectors.toMap(i -> clave(i.tipo(), i.itemId(), i.varianteId()), Function.identity(), (a, b) -> a));
        long montoItems = 0;
        List<ItemNuevo> nuevos = new ArrayList<>();
        List<LineaStock> aReponer = new ArrayList<>();
        for (int n = 0; n < c.lineas().size(); n++) {
            LineaReembolso l = c.lineas().get(n);
            ItemVenta item = buscarItem(items, l);
            // Condicional y atómico: dos reembolsos simultáneos no devuelven más de lo vendido.
            if (item == null || l.cantidad() > item.disponible() || !reembolsos.sumarReembolsada(item.pedidoItemId(), l.cantidad())) {
                throw ReembolsoInvalidoException.cantidadExcedida(n, l.tipo(), l.itemId(),
                        item == null ? 0 : Math.max(0, item.disponible()));
            }
            long monto = item.precioUnitario() * l.cantidad();
            montoItems += monto;
            String estado = null;
            if (item.esProducto()) {
                estado = l.danado() ? "DANADO" : "BUENO";
                if (!l.danado()) {
                    aReponer.add(new LineaStock(item.itemId(), item.varianteId(), l.cantidad()));
                }
            } else if (item.esArriendo()) {
                // La hora devuelta queda libre (si ya empezó o se canceló, no se puede devolver).
                arriendos.devolver(p.id(), item.consolaId(), item.inicio());
            } else {
                devolverCupos(p.id(), n, l);
            }
            nuevos.add(new ItemNuevo(item.pedidoItemId(), l.cantidad(), monto, estado));
        }

        int anio = ahora.atZone(FechasTienda.ZONA).getYear();
        String codigo = reembolsos.siguienteCodigo(anio);
        // Primero vuelve al stock lo devuelto: así se puede cambiar por el mismo producto aunque no quede otro.
        if (!aReponer.isEmpty()) {
            inventario.reponer(aReponer, TipoMovimiento.DEVOLUCION, codigo);
        }
        PedidoCreado ventaCambio = c.cambio().isEmpty() ? null : ventaMostrador.crear(c.usuarioId(), c.cambio(),
                UUID.nameUUIDFromBytes(("cambio:" + c.idempotencyKey()).getBytes(StandardCharsets.UTF_8)), c.hash());

        var reparto = ReglasReembolso.repartir(montoItems, ventaCambio == null ? 0 : ventaCambio.total());
        String medio = reparto.reembolsado() > 0 ? c.medio() : null;
        if (reparto.reembolsado() > 0 && medio == null) {
            throw ReembolsoInvalidoException.medioRequerido();
        }
        String nota = "nota-credito".equals(medio) ? reembolsos.siguienteNotaCredito(anio) : null;
        String referencia = medio == null || c.referencia() == null || c.referencia().isBlank() ? null : c.referencia().strip();

        long id = reembolsos.insertar(new NuevaFila(codigo, p.id(), ventaCambio != null ? "CAMBIO" : "DEVOLUCION",
                motivo, montoItems, reparto.cambio(), reparto.reembolsado(), medio, referencia, nota,
                ventaCambio == null ? null : ventaCambio.id(), c.usuarioId(), c.idempotencyKey(), c.hash(), ahora,
                nuevos));

        ReembolsoVista vista = conNombre(reembolsos.porId(id).orElseThrow());
        eventos.publishEvent(new ReembolsoRegistrado(c.usuarioId(), id, codigo, p.codigo(), vista.tipo(),
                json.writeValueAsString(vista), ahora));
        return vista;
    }

    /** El evento ya ocurrió: el error apunta a la línea del reembolso. */
    private void devolverCupos(long pedidoId, int linea, LineaReembolso l) {
        try {
            inscripciones.devolverCupos(pedidoId, l.itemId(), l.cantidad());
        } catch (CuposInsuficientesException e) {
            throw CuposInsuficientesException.pasado(linea, l.itemId());
        }
    }

    // ---------- validación ----------

    /** @return el motivo normalizado */
    private static String validarForma(NuevoReembolso c) {
        if (c.lineas().isEmpty()) {
            throw new ValidacionException("items", "Elige al menos un ítem a devolver.");
        }
        if (c.lineas().size() > MAX_LINEAS) {
            throw new ValidacionException("items", "Máximo " + MAX_LINEAS + " ítems por reembolso.");
        }
        Set<String> vistos = new HashSet<>();
        for (LineaReembolso l : c.lineas()) {
            if (!"product".equals(l.tipo()) && !"event".equals(l.tipo()) && !"rental".equals(l.tipo())) {
                throw new ValidacionException("items", "type debe ser product, event o rental.");
            }
            if (l.cantidad() < 1) {
                throw new ValidacionException("items", "Las cantidades deben ser 1 o más.");
            }
            if (!vistos.add(clave(l.tipo(), l.itemId(), l.varianteId()))) {
                throw new ValidacionException("items", "Hay ítems repetidos: agrúpalos en una sola línea.");
            }
        }
        String motivo = c.motivo() == null ? "" : c.motivo().strip();
        if (motivo.length() < 3) {
            throw new ValidacionException("motivo", "El motivo del reembolso es obligatorio.");
        }
        if (motivo.length() > MAX_MOTIVO) {
            throw new ValidacionException("motivo", "Máximo " + MAX_MOTIVO + " caracteres.");
        }
        if (c.medio() != null && !MEDIOS.contains(c.medio())) {
            throw new ValidacionException("devolucion.medio",
                    "Medio no aceptado. Use: " + String.join(", ", MEDIOS.stream().sorted().toList()) + ".");
        }
        if (c.referencia() != null && c.referencia().strip().length() > MAX_REFERENCIA) {
            throw new ValidacionException("devolucion.referencia", "Máximo " + MAX_REFERENCIA + " caracteres.");
        }
        return motivo;
    }

    // ---------- apoyo ----------

    private Pedido venta(String codigo) {
        return pedidos.porCodigo(codigo == null ? "" : codigo.strip())
                .orElseThrow(() -> new RecursoNoEncontradoException("La venta no existe."));
    }

    private static String clave(String tipo, long itemId, Long varianteId) {
        return tipo + ":" + itemId + ":" + varianteId;
    }

    /**
     * El ítem vendido que se devuelve: por producto y variante; si la línea no dice la variante y el producto se
     * vendió en una sola, esa.
     */
    private static ItemVenta buscarItem(Map<String, ItemVenta> items, LineaReembolso l) {
        ItemVenta exacto = items.get(clave(l.tipo(), l.itemId(), l.varianteId()));
        if (exacto != null || l.varianteId() != null) {
            return exacto;
        }
        List<ItemVenta> delProducto = items.values().stream()
                .filter(i -> i.tipo().equals(l.tipo()) && i.itemId() == l.itemId()).toList();
        return delProducto.size() == 1 ? delProducto.getFirst() : null;
    }

    private String mensajePlazo(Instant limite) {
        return "El plazo para reembolsar esta venta (%d días) venció el %s.".formatted(plazoDias,
                limite.atZone(FechasTienda.ZONA).toLocalDate());
    }

    private ReembolsoVista conNombre(ReembolsoVista r) {
        return conNombres(List.of(r)).getFirst();
    }

    private List<ReembolsoVista> conNombres(List<ReembolsoVista> lista) {
        if (lista.isEmpty()) {
            return lista;
        }
        Map<Long, UsuarioResumen> personas = new LinkedHashMap<>(
                usuarios.buscarPorIds(lista.stream().map(ReembolsoVista::usuarioId).distinct().toList()));
        return lista.stream().map(r -> {
            UsuarioResumen u = personas.get(r.usuarioId());
            return new ReembolsoVista(r.id(), r.codigo(), r.codigoVenta(), r.tipo(), r.motivo(), r.montoItems(),
                    r.montoCambio(), r.montoReembolsado(), r.medio(), r.referencia(), r.notaCreditoCodigo(),
                    r.ventaCambioId(), r.codigoVentaCambio(), r.totalCambio(), r.usuarioId(), u == null ? null : u.nombre(), r.creadoEn(),
                    r.items());
        }).toList();
    }
}

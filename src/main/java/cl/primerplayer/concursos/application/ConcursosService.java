package cl.primerplayer.concursos.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.catalogo.api.ConsultarCatalogoPublicoUseCase;
import cl.primerplayer.catalogo.api.ProductoPublico;
import cl.primerplayer.concursos.api.AdministrarConcursosUseCase;
import cl.primerplayer.concursos.api.ConcursoException;
import cl.primerplayer.concursos.api.ConcursoVista;
import cl.primerplayer.concursos.api.ConcursoVista.EstadoConcurso;
import cl.primerplayer.concursos.api.ConsultarConcursosUseCase;
import cl.primerplayer.concursos.api.DatosConcurso;
import cl.primerplayer.concursos.application.port.out.ConcursoRepositorio;
import cl.primerplayer.concursos.application.port.out.ConcursoRepositorio.BoletosDe;
import cl.primerplayer.concursos.application.port.out.ConcursoRepositorio.Dueno;
import cl.primerplayer.concursos.domain.Huellas;
import cl.primerplayer.concursos.domain.RedDrand;
import cl.primerplayer.concursos.domain.Reglas;
import cl.primerplayer.concursos.domain.Sorteo;
import cl.primerplayer.concursos.events.BoletosEmitidos;
import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.shared.api.RecursoNoEncontradoException;
import cl.primerplayer.shared.api.ValidacionException;
import cl.primerplayer.ventas.api.UnidadesVendidasUseCase;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class ConcursosService implements AdministrarConcursosUseCase, ConsultarConcursosUseCase {

    /** Entre el cierre y el sorteo debe alcanzar a publicarse la lista. */
    static final Duration ESPERA_MINIMA = Duration.ofMinutes(30);
    static final int BASES_MINIMO = 200;

    private final ConcursoRepositorio concursos;
    private final BoletosService boletos;
    private final Contactos contactos;
    private final ConsultarCatalogoPublicoUseCase catalogo;
    private final UnidadesVendidasUseCase ventas;
    private final ApplicationEventPublisher eventos;
    private final Clock clock;

    // ---------- tienda ----------

    @Override
    @Transactional(readOnly = true)
    public List<ConcursoVista> listar() {
        return concursos.todos();
    }

    @Override
    @Transactional(readOnly = true)
    public ConcursoVista obtener(long id) {
        return concursos.porId(id).orElseThrow(ConcursosService::noExiste);
    }

    @Override
    @Transactional
    public ConcursoVista crear(DatosConcurso d, long adminId) {
        ProductoPublico p = validar(d);
        Instant ahora = clock.instant();
        String codigo = concursos.siguienteCodigo(ahora.atZone(FechasTienda.ZONA).getYear());
        return obtener(concursos.insertar(codigo, d, p.nombre(), p.precio(), adminId, ahora));
    }

    @Override
    @Transactional
    public ConcursoVista editar(long id, DatosConcurso d) {
        obtener(id);
        ProductoPublico p = validar(d);
        if (!concursos.actualizar(id, d, p.nombre(), p.precio(), clock.instant())) {
            throw ConcursoException.noEditable("El concurso ya se publicó: sus reglas no cambian.");
        }
        return obtener(id);
    }

    @Override
    @Transactional
    public void eliminar(long id) {
        obtener(id);
        if (!concursos.eliminarBorrador(id)) {
            throw ConcursoException.noEditable("Solo se puede eliminar un borrador.");
        }
    }

    @Override
    @Transactional
    public ConcursoVista publicar(long id, long adminId) {
        ConcursoVista c = concursos.bloquear(id).orElseThrow(ConcursosService::noExiste);
        if (c.estado() != EstadoConcurso.BORRADOR) {
            throw ConcursoException.noEditable("El concurso ya se publicó.");
        }
        DatosConcurso d = c.datos();
        Instant ahora = clock.instant();
        ProductoPublico p = validar(d);
        validarParaPublicar(d, p, ahora);
        if (concursos.productoEnConcurso(d.productoId())) {
            throw ConcursoException.productoOcupado();
        }
        concursos.actualizar(id, d, p.nombre(), p.precio(), ahora);   // precio vigente al publicar
        long ronda = RedDrand.rondaDesde(d.sorteoEn());
        String reglas = Reglas.texto(c.codigo(), d.titulo(), d.premio(), d.premioValor(), d.ganadores(), d.productoId(),
                p.precio(), d.iniciaEn(), d.cierraEn(), d.sorteoEn(), ronda, d.tematica().name(), d.bases());
        concursos.publicar(id, ronda, reglas, Huellas.sha256(reglas), adminId, ahora);
        return obtener(id);
    }

    @Override
    @Transactional
    public ConcursoVista cancelar(long id) {
        ConcursoVista c = concursos.bloquear(id).orElseThrow(ConcursosService::noExiste);
        if (c.estado() == EstadoConcurso.PUBLICADO) {
            boletos.sincronizar(id);   // una venta recién pagada también cuenta
        }
        if (!concursos.cancelar(id, clock.instant())) {
            throw ConcursoException.noEditable("Solo se puede cancelar un concurso publicado y sin boletos.");
        }
        return obtener(id);
    }

    @Override
    @Transactional(readOnly = true)
    public List<LugarContacto> resultado(long id) {
        ConcursoVista c = obtener(id);
        Map<String, Contacto> personas = contactos.de(id);
        Map<String, Dueno> duenos = concursos.duenos(id);
        return c.lugares().stream().map(l -> new LugarContacto(l.puesto(), l.ganador(), l.boleto(), l.participante(),
                duenos.get(l.participante()).codigoVenta(), personas.get(l.participante()), c.sorteadoEn())).toList();
    }

    // ---------- mostrador ----------

    @Override
    @Transactional
    public List<BoletosMostrador> boletosDeVenta(String codigoVenta) {
        long pedidoId = venta(codigoVenta);
        concursos.idsEn(EstadoConcurso.PUBLICADO).forEach(boletos::sincronizar);
        return deVenta(pedidoId);
    }

    @Override
    @Transactional
    public List<BoletosMostrador> identificar(String codigoVenta, Contacto contacto, long vendedorId) {
        long pedidoId = venta(codigoVenta);
        concursos.idsEn(EstadoConcurso.PUBLICADO).forEach(boletos::sincronizar);
        Map<Long, ConcursoVista> abiertos = porId();
        List<BoletosDe> propios = concursos.dePedido(pedidoId).stream()
                .filter(b -> abiertos.get(b.concursoId()).estado() == EstadoConcurso.PUBLICADO).toList();
        if (propios.isEmpty()) {
            throw new RecursoNoEncontradoException("La venta no tiene boletos en un concurso abierto.");
        }
        List<BoletosDe> pendientes = propios.stream().filter(b -> !b.identificado()).toList();
        if (pendientes.isEmpty()) {
            throw ConcursoException.yaIdentificado();
        }
        for (BoletosDe b : pendientes) {
            ConcursoVista c = abiertos.get(b.concursoId());
            concursos.contacto(b.participante().id(), contacto, vendedorId, clock.instant());
            eventos.publishEvent(new BoletosEmitidos(contacto.correo(), contacto.nombre(), c.codigo(), c.datos().titulo(),
                    codigoVenta, b.participante().codigo(), b.boletos(), c.conteo().cabeza(),
                    c.datos().tematica().getAnimacion()));
        }
        return deVenta(pedidoId);
    }

    private long venta(String codigo) {
        return ventas.ventaMostrador(codigo.strip())
                .orElseThrow(() -> new RecursoNoEncontradoException("La venta de mostrador no existe."));
    }

    private List<BoletosMostrador> deVenta(long pedidoId) {
        Map<Long, ConcursoVista> todos = porId();
        return concursos.dePedido(pedidoId).stream().map(b -> {
            ConcursoVista c = todos.get(b.concursoId());
            return new BoletosMostrador(c.codigo(), c.datos().titulo(), b.participante().codigo(), b.boletos(), b.identificado());
        }).toList();
    }

    // ---------- público ----------

    @Override
    @Transactional(readOnly = true)
    public List<ConcursoVista> publicos() {
        return concursos.todos().stream().filter(ConcursosService::visible).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ConcursoVista publico(String codigo) {
        return concursos.porCodigo(codigo).filter(ConcursosService::visible).orElseThrow(ConcursosService::noExiste);
    }

    @Override
    @Transactional(readOnly = true)
    public String lista(String codigo) {
        return Sorteo.lista(concursos.vigentes(publico(codigo).id()));
    }

    @Override
    @Transactional(readOnly = true)
    public String registro(String codigo) {
        return concursos.registro(publico(codigo).id()).stream()
                .map(e -> String.join(";", String.valueOf(e.secuencia()), e.dato().tipo().name(),
                        String.valueOf(e.dato().boleto()), e.dato().participante(), String.valueOf(e.momentoMs()), e.huella()))
                .collect(Collectors.joining("\n"));
    }

    @Override
    @Transactional(readOnly = true)
    public List<MisBoletos> deCliente(long clienteId) {
        Map<Long, ConcursoVista> todos = porId();
        return concursos.deCliente(clienteId).stream()
                .map(b -> new MisBoletos(todos.get(b.concursoId()), b.participante().codigo(), b.boletos())).toList();
    }

    private Map<Long, ConcursoVista> porId() {
        return concursos.todos().stream().collect(Collectors.toMap(ConcursoVista::id, Function.identity()));
    }

    private static boolean visible(ConcursoVista c) {
        return c.estado() != EstadoConcurso.BORRADOR && c.estado() != EstadoConcurso.CANCELADO;
    }

    // ---------- validación ----------

    private ProductoPublico validar(DatosConcurso d) {
        if (!d.iniciaEn().isBefore(d.cierraEn())) {
            throw new ValidacionException("cierraEn", "El cierre debe ser posterior al inicio.");
        }
        if (d.sorteoEn().isBefore(d.cierraEn().plus(ESPERA_MINIMA))) {
            throw new ValidacionException("sorteoEn",
                    "El sorteo debe ser al menos " + ESPERA_MINIMA.toMinutes() + " minutos después del cierre.");
        }
        ProductoPublico p = catalogo.visibles(List.of(d.productoId())).get(d.productoId());
        if (p == null) {
            throw new ValidacionException("productoId", "Elige un producto publicado en la tienda.");
        }
        return p;
    }

    private static void validarParaPublicar(DatosConcurso d, ProductoPublico p, Instant ahora) {
        if (d.iniciaEn().isBefore(ahora)) {
            throw new ValidacionException("iniciaEn", "El inicio ya pasó: las reglas se publican antes de vender.");
        }
        if (p.limitePorCliente() != null) {
            throw new ValidacionException("productoId", "Quita el límite por cliente del sticker antes de publicar.");
        }
        if (d.bases().strip().length() < BASES_MINIMO) {
            throw new ValidacionException("bases", "Faltan las bases legales completas.");
        }
        if (d.bases().contains("___")) {
            throw new ValidacionException("bases", "Las bases todavía tienen espacios en blanco por completar.");
        }
    }

    private static RecursoNoEncontradoException noExiste() {
        return new RecursoNoEncontradoException("El concurso no existe.");
    }
}

package cl.primerplayer.concursos.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.concursos.api.ConcursoVista;
import cl.primerplayer.concursos.api.ConcursoVista.EstadoConcurso;
import cl.primerplayer.concursos.application.port.out.ConcursoRepositorio;
import cl.primerplayer.concursos.application.port.out.ConcursoRepositorio.BoletoItem;
import cl.primerplayer.concursos.application.port.out.ConcursoRepositorio.Participante;
import cl.primerplayer.concursos.domain.Cadena;
import cl.primerplayer.concursos.domain.Cadena.Cabeza;
import cl.primerplayer.concursos.domain.Cadena.Eslabon;
import cl.primerplayer.concursos.domain.Cadena.Nuevo;
import cl.primerplayer.concursos.domain.Cadena.Tipo;
import cl.primerplayer.concursos.domain.RedDrand;
import cl.primerplayer.concursos.domain.Sorteo;
import cl.primerplayer.concursos.domain.Sorteo.Boleto;
import cl.primerplayer.concursos.events.BoletosEmitidos;
import cl.primerplayer.identidad.api.ConsultarUsuarioUseCase;
import cl.primerplayer.identidad.api.UsuarioResumen;
import cl.primerplayer.shared.api.Rol;
import cl.primerplayer.ventas.api.CanalPedido;
import cl.primerplayer.ventas.api.UnidadesVendidasUseCase;
import cl.primerplayer.ventas.api.UnidadesVendidasUseCase.UnidadesVendidas;
import lombok.RequiredArgsConstructor;

/**
 * Boletos de un concurso abierto. No reacciona a una venta puntual: compara siempre TODAS las ventas pagadas del
 * producto con los boletos ya emitidos y agrega lo que falte. Así un reinicio o un evento perdido no deja a nadie sin
 * sus boletos, y al cerrar la lista queda completa.
 */
@Service
@RequiredArgsConstructor
class BoletosService {

    /** Espera tras la hora de cierre: deja terminar los pagos confirmados justo antes. */
    static final Duration GRACIA = Duration.ofMinutes(5);
    /** Si la lista se congela tarde, la ronda se corre para que siga siendo futura y desconocida. */
    static final Duration MARGEN = Duration.ofMinutes(1);
    static final Duration ESPERA_TARDIA = Duration.ofMinutes(30);

    private final ConcursoRepositorio concursos;
    private final UnidadesVendidasUseCase ventas;
    private final ConsultarUsuarioUseCase usuarios;
    private final ApplicationEventPublisher eventos;
    private final Clock clock;

    @Transactional
    public void sincronizar(long concursoId) {
        concursos.bloquear(concursoId).filter(c -> c.estado() == EstadoConcurso.PUBLICADO)
                .ifPresent(this::emitirPendientes);
    }

    /** Congela la lista si ya pasó la hora. */
    @Transactional
    public void cerrar(long concursoId) {
        Instant ahora = clock.instant();
        ConcursoVista c = concursos.bloquear(concursoId).orElseThrow();
        if (c.estado() != EstadoConcurso.PUBLICADO || ahora.isBefore(c.datos().cierraEn().plus(GRACIA))) {
            return;
        }
        emitirPendientes(c);
        List<Boleto> lista = concursos.vigentes(c.id());
        boolean aTiempo = ahora.plus(MARGEN).isBefore(c.datos().sorteoEn());
        long ronda = aTiempo ? c.ronda() : RedDrand.rondaDesde(ahora.plus(ESPERA_TARDIA));
        concursos.cerrar(c.id(), ronda, lista.size(), Sorteo.huella(lista), ahora);
    }

    private void emitirPendientes(ConcursoVista c) {
        List<UnidadesVendidas> vendidas = ventas.delProducto(c.datos().productoId(), c.datos().iniciaEn(), c.datos().cierraEn());
        Map<Long, List<BoletoItem>> porItem = concursos.porItem(c.id());
        Set<Long> excluidos = personal(vendidas, porItem);
        Instant ahora = clock.instant();
        int boleto = concursos.ultimoBoleto(c.id());
        List<Nuevo> nuevos = new ArrayList<>();
        Map<UnidadesVendidas, List<Integer>> emitidos = new LinkedHashMap<>();
        Map<UnidadesVendidas, Participante> duenos = new LinkedHashMap<>();

        for (UnidadesVendidas v : vendidas) {
            List<BoletoItem> previos = porItem.get(v.pedidoItemId());
            if (previos != null) {
                anularDevueltos(v, previos, nuevos);
            } else if (v.vigentes() > 0 && !excluidos.contains(v.clienteId())) {
                boolean web = v.canal() == CanalPedido.WEB;
                Participante p = concursos.participante(c.id(), web ? v.clienteId() : null, web ? null : v.pedidoId(), ahora);
                List<Integer> numeros = new ArrayList<>();
                for (int unidad = 1; unidad <= v.vigentes(); unidad++) {
                    nuevos.add(new Nuevo(Tipo.EMISION, ++boleto, p.id(), p.codigo(), v.pedidoItemId(), unidad));
                    numeros.add(boleto);
                }
                emitidos.put(v, numeros);
                duenos.put(v, p);
            }
        }
        if (nuevos.isEmpty()) {
            return;
        }
        Cabeza cabeza = concursos.cabeza(c.id(), c.huellaReglas());
        List<Eslabon> eslabones = Cadena.continuar(c.codigo(), cabeza, nuevos, ahora.toEpochMilli());
        concursos.agregar(c.id(), eslabones);
        avisar(c, emitidos, duenos, eslabones.getLast().huella());
    }

    /** Las devoluciones anulan los últimos boletos de esa línea; nunca se emiten de nuevo. */
    private static void anularDevueltos(UnidadesVendidas v, List<BoletoItem> previos, List<Nuevo> nuevos) {
        List<BoletoItem> vigentes = previos.stream().filter(b -> !b.anulado())
                .sorted(Comparator.comparingInt(BoletoItem::unidad).reversed()).toList();
        for (int i = 0; i < vigentes.size() - v.vigentes(); i++) {
            BoletoItem b = vigentes.get(i);
            nuevos.add(new Nuevo(Tipo.ANULACION, b.boleto(), b.participante().id(), b.participante().codigo(),
                    v.pedidoItemId(), b.unidad()));
        }
    }

    /** Quien trabaja en la tienda no participa (bases, punto 4). El cliente anónimo de mostrador es CLIENTE. */
    private Set<Long> personal(List<UnidadesVendidas> vendidas, Map<Long, List<BoletoItem>> porItem) {
        List<Long> nuevos = vendidas.stream().filter(v -> !porItem.containsKey(v.pedidoItemId()))
                .map(UnidadesVendidas::clienteId).distinct().toList();
        return usuarios.buscarPorIds(nuevos).values().stream()
                .filter(u -> u.roles().stream().anyMatch(r -> r != Rol.CLIENTE))
                .map(UsuarioResumen::id).collect(Collectors.toSet());
    }

    private void avisar(ConcursoVista c, Map<UnidadesVendidas, List<Integer>> emitidos,
                        Map<UnidadesVendidas, Participante> duenos, String huella) {
        List<UnidadesVendidas> web = emitidos.keySet().stream().filter(v -> v.canal() == CanalPedido.WEB).toList();
        Map<Long, UsuarioResumen> clientes = usuarios.buscarPorIds(web.stream().map(UnidadesVendidas::clienteId).distinct().toList());
        web.stream().collect(Collectors.groupingBy(UnidadesVendidas::pedidoId, LinkedHashMap::new, Collectors.toList()))
                .values().forEach(lineas -> {
                    UnidadesVendidas primera = lineas.getFirst();
                    UsuarioResumen u = clientes.get(primera.clienteId());
                    if (u != null) {
                        eventos.publishEvent(new BoletosEmitidos(u.email(), u.nombre(), c.codigo(), c.datos().titulo(),
                                primera.codigoPedido(), duenos.get(primera).codigo(),
                                lineas.stream().flatMap(l -> emitidos.get(l).stream()).toList(), huella,
                                c.datos().tematica().getAnimacion()));
                    }
                });
    }
}

package cl.primerplayer.inventario.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.inventario.api.AjustarStockUseCase;
import cl.primerplayer.inventario.api.InventarioOperaciones;
import cl.primerplayer.inventario.api.StockInsuficienteException;
import cl.primerplayer.inventario.api.TipoMovimiento;
import cl.primerplayer.inventario.api.VarianteRequeridaException;
import cl.primerplayer.inventario.application.port.out.MovimientoStockRepositorio;
import cl.primerplayer.inventario.application.port.out.StockRepositorio;
import cl.primerplayer.inventario.application.port.out.StockRepositorio.CambioStock;
import cl.primerplayer.inventario.domain.MovimientoStock;
import cl.primerplayer.inventario.events.StockRepuesto;
import cl.primerplayer.shared.api.RecursoNoEncontradoException;
import cl.primerplayer.shared.api.ValidacionException;
import lombok.RequiredArgsConstructor;

/**
 * Stock por variante. Cada operación resuelve la variante (la indicada o, si el producto tiene una sola, esa) y
 * aplica un UPDATE atómico sobre ella; la base mantiene el total del producto.
 */
@Service
@RequiredArgsConstructor
class StockService implements InventarioOperaciones, AjustarStockUseCase {

    private final StockRepositorio stock;
    private final MovimientoStockRepositorio kardex;
    private final ApplicationEventPublisher eventos;
    private final Clock clock;

    @Override
    @Transactional
    public StockActual ajustar(AjusteStock a) {
        MovimientoStock.validarAjuste(a.delta(), a.motivo());
        long variante = varianteActiva(0, a.productoId(), a.varianteId());
        int resultante = stock.ajustar(variante, a.delta())
                .orElseThrow(() -> errorDeStock(0, a.productoId(), variante));
        registrar(MovimientoStock.ajuste(a.productoId(), variante, a.delta(), a.motivo(), a.usuarioId(), resultante,
                clock.instant()));
        return actual(a.productoId(), variante, resultante);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public StockActual reemplazar(ReemplazoStock r) {
        if (r.stock() < 0) {
            throw new ValidacionException("stock", "El stock no puede ser negativo.");
        }
        if (r.motivo() == null || r.motivo().isBlank() || r.motivo().length() > 200) {
            throw new ValidacionException("motivo", "El motivo es obligatorio y no debe exceder 200 caracteres.");
        }
        long variante = varianteActiva(0, r.productoId(), r.varianteId());
        CambioStock cambio = stock.reemplazar(variante, r.stock())
                .orElseThrow(() -> noExiste(r.productoId()));
        int delta = cambio.actual() - cambio.anterior();
        if (delta != 0) {
            registrar(MovimientoStock.ajuste(r.productoId(), variante, delta, r.motivo(), r.usuarioId(),
                    cambio.actual(), clock.instant()));
        }
        return actual(r.productoId(), variante, cambio.actual());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)   // la transacción la abre checkout o pos
    public void descontar(List<LineaStock> lineas, TipoMovimiento tipo, String referencia) {
        Instant ahora = clock.instant();
        long[] variantes = new long[lineas.size()];
        for (int i = 0; i < lineas.size(); i++) {
            variantes[i] = varianteActiva(i, lineas.get(i).productoId(), lineas.get(i).varianteId());
        }
        enOrden(lineas, variantes).forEach(i -> {
            LineaStock l = lineas.get(i);
            int resultante = stock.descontar(variantes[i], l.cantidad())
                    .orElseThrow(() -> errorDeStock(i, l.productoId(), variantes[i]));
            registrar(MovimientoStock.salida(l.productoId(), variantes[i], l.cantidad(), tipo, referencia, resultante,
                    ahora));
        });
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void reponer(List<LineaStock> lineas, TipoMovimiento tipo, String referencia) {
        Instant ahora = clock.instant();
        long[] variantes = new long[lineas.size()];
        for (int i = 0; i < lineas.size(); i++) {
            variantes[i] = varianteParaReponer(lineas.get(i).productoId(), lineas.get(i).varianteId());
        }
        enOrden(lineas, variantes).forEach(i -> {
            LineaStock l = lineas.get(i);
            int resultante = stock.reponer(variantes[i], l.cantidad())
                    .orElseThrow(() -> noExiste(l.productoId()));
            registrar(MovimientoStock.entrada(l.productoId(), variantes[i], l.cantidad(), tipo, referencia,
                    resultante, ahora));
        });
    }

    // ---------- variantes ----------

    /** La variante indicada (debe ser del producto y estar activa) o la única del producto. */
    private long varianteActiva(int linea, long productoId, Long varianteId) {
        List<Long> activas = stock.variantesActivas(productoId);
        if (activas.isEmpty()) {
            throw noExiste(productoId);
        }
        if (varianteId != null) {
            if (!activas.contains(varianteId)) {
                throw new RecursoNoEncontradoException("La variante " + varianteId + " no es del producto "
                        + productoId + " o ya no está disponible.");
            }
            return varianteId;
        }
        if (activas.size() > 1) {
            throw new VarianteRequeridaException(linea, productoId);
        }
        return activas.getFirst();
    }

    /** Devoluciones: la variante vendida (aunque se haya eliminado) o, en ventas antiguas, la principal. */
    private long varianteParaReponer(long productoId, Long varianteId) {
        List<Long> todas = stock.variantesTodas(productoId);
        if (varianteId != null && todas.contains(varianteId)) {
            return varianteId;
        }
        if (todas.isEmpty()) {
            throw noExiste(productoId);
        }
        return todas.getFirst();
    }

    private StockActual actual(long productoId, long variante, int stockVariante) {
        return new StockActual(productoId, stock.totalProducto(productoId).orElse(stockVariante), variante,
                stockVariante);
    }

    /** Índices ordenados por producto y variante: todas las transacciones bloquean filas en el mismo orden. */
    private static IntStream enOrden(List<LineaStock> lineas, long[] variantes) {
        return IntStream.range(0, lineas.size()).boxed()
                .sorted(Comparator.<Integer>comparingLong(i -> lineas.get(i).productoId())
                        .thenComparingLong(i -> variantes[i]))
                .mapToInt(Integer::intValue);
    }

    private void registrar(MovimientoStock m) {
        kardex.guardar(m);
        if (m.repuso()) {
            eventos.publishEvent(new StockRepuesto(m.productoId(), m.stockResultante()));
        }
    }

    /** El UPDATE no afectó filas: o la variante no está disponible o no alcanza el stock. */
    private RuntimeException errorDeStock(int linea, long productoId, long variante) {
        return stock.stockVariante(variante)
                .<RuntimeException>map(disponible -> new StockInsuficienteException(linea, productoId, disponible))
                .orElseGet(() -> noExiste(productoId));
    }

    private static RecursoNoEncontradoException noExiste(long productoId) {
        return new RecursoNoEncontradoException("El producto " + productoId + " no existe o fue eliminado.");
    }
}

package cl.primerplayer.ventas.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import cl.primerplayer.ventas.api.ReembolsosUseCase.ItemReembolsado;
import cl.primerplayer.ventas.api.ReembolsosUseCase.ReembolsoVista;
import cl.primerplayer.ventas.application.port.out.ReembolsoRepositorio;
import lombok.RequiredArgsConstructor;

/** Adaptador JDBC de reembolsos: UPDATE condicional de unidades devueltas, secuencias de códigos y lecturas. */
@Component
@RequiredArgsConstructor
class ReembolsoJdbcAdapter implements ReembolsoRepositorio {

    /** Espacio de nombres del advisory lock por clave de idempotencia (distinto del lock por cliente). */
    private static final int LOCK_CLAVE = 0x5050_5242;   // "PPRB"

    private static final String VISTA = """
            SELECT r.id, r.codigo, p.codigo AS codigo_venta, r.tipo, r.motivo, r.monto_items, r.monto_cambio,
                   r.monto_reembolsado, r.medio, r.referencia, r.nota_credito_codigo, r.venta_cambio_id, c.codigo AS codigo_cambio,
                   coalesce(c.total, 0) AS total_cambio, r.usuario_id, r.creado_en
            FROM reembolso r
            JOIN pedido p ON p.id = r.pedido_id
            LEFT JOIN pedido c ON c.id = r.venta_cambio_id
            """;

    private final JdbcTemplate jdbc;

    @Override
    public void bloquearClave(UUID key) {
        jdbc.query("SELECT pg_advisory_xact_lock(?, ?)", rs -> null, LOCK_CLAVE, key.hashCode());
    }

    @Override
    public Optional<ReembolsoIdempotente> porIdempotencia(UUID key) {
        return jdbc.query("SELECT id, codigo, idempotency_hash FROM reembolso WHERE idempotency_key = ?",
                (rs, n) -> new ReembolsoIdempotente(rs.getLong("id"), rs.getString("codigo"),
                        rs.getString("idempotency_hash")), key).stream().findFirst();
    }

    @Override
    public List<ItemVenta> itemsDe(long pedidoId) {
        return jdbc.query("""
                SELECT id, tipo, CASE WHEN tipo = 'rental' THEN id ELSE coalesce(producto_id, evento_id) END AS item_id,
                       nombre, cantidad, cantidad_reembolsada, variante_id, precio_unitario, consola_id, reserva_inicio
                FROM pedido_item WHERE pedido_id = ? ORDER BY id
                """, (rs, n) -> new ItemVenta(rs.getLong("id"), rs.getString("tipo"), rs.getLong("item_id"),
                        rs.getString("nombre"), rs.getInt("cantidad"), rs.getInt("cantidad_reembolsada"),
                        rs.getLong("precio_unitario"), rs.getObject("variante_id", Long.class),
                        rs.getObject("consola_id", Long.class), instante(rs, "reserva_inicio")), pedidoId);
    }

    @Override
    public boolean sumarReembolsada(long pedidoItemId, int cantidad) {
        return jdbc.update("""
                UPDATE pedido_item SET cantidad_reembolsada = cantidad_reembolsada + ?
                WHERE id = ? AND cantidad_reembolsada + ? <= cantidad
                """, cantidad, pedidoItemId, cantidad) == 1;
    }

    @Override
    public String siguienteCodigo(int anio) {
        return "RB-%d-%06d".formatted(anio, jdbc.queryForObject("SELECT nextval('reembolso_codigo_seq')", Long.class));
    }

    @Override
    public String siguienteNotaCredito(int anio) {
        return "NC-%d-%06d".formatted(anio, jdbc.queryForObject("SELECT nextval('nota_credito_codigo_seq')", Long.class));
    }

    @Override
    public long insertar(NuevaFila f) {
        Long id = jdbc.queryForObject("""
                INSERT INTO reembolso (codigo, pedido_id, tipo, motivo, monto_items, monto_cambio, monto_reembolsado,
                                       medio, referencia, nota_credito_codigo, venta_cambio_id, usuario_id,
                                       idempotency_key, idempotency_hash, creado_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """, Long.class, f.codigo(), f.pedidoId(), f.tipo(), f.motivo(), f.montoItems(), f.montoCambio(),
                f.montoReembolsado(), f.medio(), f.referencia(), f.notaCreditoCodigo(), f.ventaCambioId(),
                f.usuarioId(), f.idempotencyKey(), f.hash(), utc(f.creadoEn()));
        for (ItemNuevo i : f.items()) {
            jdbc.update("""
                    INSERT INTO reembolso_item (reembolso_id, pedido_item_id, cantidad, monto, estado)
                    VALUES (?, ?, ?, ?, ?)
                    """, id, i.pedidoItemId(), i.cantidad(), i.monto(), i.estado());
        }
        return id;
    }

    @Override
    public Optional<ReembolsoVista> porCodigo(String codigo) {
        return leer(VISTA + " WHERE r.codigo = ?", codigo).stream().findFirst();
    }

    @Override
    public Optional<ReembolsoVista> porId(long id) {
        return leer(VISTA + " WHERE r.id = ?", id).stream().findFirst();
    }

    @Override
    public List<ReembolsoVista> delPedido(long pedidoId) {
        return leer(VISTA + " WHERE r.pedido_id = ? ORDER BY r.creado_en, r.id", pedidoId);
    }

    @Override
    public List<ReembolsoVista> entre(Instant desde, Instant hasta) {
        return leer(VISTA + " WHERE r.creado_en >= ? AND r.creado_en < ? ORDER BY r.creado_en, r.id",
                utc(desde), utc(hasta));
    }

    @Override
    public boolean participaEnReembolso(long pedidoId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM pedido_item WHERE pedido_id = ? AND cantidad_reembolsada > 0)
                    OR EXISTS (SELECT 1 FROM reembolso WHERE venta_cambio_id = ?)
                """, Boolean.class, pedidoId, pedidoId));
    }

    // ---------- lectura ----------

    /** Cabeceras + ítems en dos consultas (sin N+1). */
    private List<ReembolsoVista> leer(String sql, Object... args) {
        Map<Long, Cabecera> cabeceras = new LinkedHashMap<>();
        jdbc.query(sql, rs -> {
            cabeceras.put(rs.getLong("id"), cabecera(rs));
        }, args);
        if (cabeceras.isEmpty()) {
            return List.of();
        }
        Map<Long, List<ItemReembolsado>> items = new LinkedHashMap<>();
        jdbc.query("""
                SELECT ri.reembolso_id, i.tipo, CASE WHEN i.tipo = 'rental' THEN i.id ELSE coalesce(i.producto_id, i.evento_id) END AS item_id, i.nombre, ri.cantidad,
                       i.precio_unitario, ri.monto, ri.estado
                FROM reembolso_item ri JOIN pedido_item i ON i.id = ri.pedido_item_id
                WHERE ri.reembolso_id = ANY (?) ORDER BY ri.id
                """, rs -> {
            items.computeIfAbsent(rs.getLong("reembolso_id"), k -> new ArrayList<>()).add(new ItemReembolsado(
                    rs.getString("tipo"), rs.getLong("item_id"), rs.getString("nombre"), rs.getInt("cantidad"),
                    rs.getLong("precio_unitario"), rs.getLong("monto"), rs.getString("estado")));
        }, (Object) cabeceras.keySet().toArray(Long[]::new));
        return cabeceras.values().stream().map(c -> c.vista(items.getOrDefault(c.id(), List.of()))).toList();
    }

    private static Cabecera cabecera(ResultSet rs) throws SQLException {
        return new Cabecera(rs.getLong("id"), rs.getString("codigo"), rs.getString("codigo_venta"), rs.getString("tipo"),
                rs.getString("motivo"), rs.getLong("monto_items"), rs.getLong("monto_cambio"),
                rs.getLong("monto_reembolsado"), rs.getString("medio"), rs.getString("referencia"),
                rs.getString("nota_credito_codigo"), (Long) rs.getObject("venta_cambio_id"), rs.getString("codigo_cambio"), rs.getLong("total_cambio"),
                rs.getLong("usuario_id"), rs.getObject("creado_en", OffsetDateTime.class).toInstant());
    }

    private record Cabecera(long id, String codigo, String codigoVenta, String tipo, String motivo, long montoItems,
                            long montoCambio, long montoReembolsado, String medio, String referencia,
                            String notaCreditoCodigo, Long ventaCambioId, String codigoCambio, long totalCambio,
                            long usuarioId, Instant creadoEn) {

        ReembolsoVista vista(List<ItemReembolsado> items) {
            return new ReembolsoVista(id, codigo, codigoVenta, tipo, motivo, montoItems, montoCambio, montoReembolsado,
                    medio, referencia, notaCreditoCodigo, ventaCambioId, codigoCambio, totalCambio, usuarioId, null, creadoEn, items);
        }
    }

    private static Instant instante(ResultSet rs, String columna) throws SQLException {
        OffsetDateTime o = rs.getObject(columna, OffsetDateTime.class);
        return o == null ? null : o.toInstant();
    }

    private static OffsetDateTime utc(Instant i) {
        return i.atOffset(ZoneOffset.UTC);
    }
}

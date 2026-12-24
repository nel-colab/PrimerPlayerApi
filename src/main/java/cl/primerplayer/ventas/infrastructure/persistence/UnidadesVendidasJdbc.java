package cl.primerplayer.ventas.infrastructure.persistence;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.ventas.api.CanalPedido;
import cl.primerplayer.ventas.api.UnidadesVendidasUseCase;
import lombok.RequiredArgsConstructor;

/** Consulta de solo lectura: no tiene reglas propias, por eso implementa el puerto directamente. */
@Component
@RequiredArgsConstructor
class UnidadesVendidasJdbc implements UnidadesVendidasUseCase {

    private final JdbcTemplate jdbc;

    @Override
    @Transactional(readOnly = true)
    public List<UnidadesVendidas> delProducto(long productoId, Instant desde, Instant hasta) {
        return jdbc.query("""
                SELECT i.id, i.pedido_id, p.codigo, p.canal, p.cliente_id, p.pagado_en, i.cantidad,
                       CASE WHEN p.estado IN ('PAGADO','LISTO_RETIRO','ENTREGADO')
                            THEN i.cantidad - i.cantidad_reembolsada ELSE 0 END AS vigentes
                FROM pedido_item i JOIN pedido p ON p.id = i.pedido_id
                WHERE i.producto_id = ? AND p.pagado_en >= ? AND p.pagado_en < ?
                ORDER BY p.pagado_en, i.id
                """, (rs, n) -> new UnidadesVendidas(rs.getLong("id"), rs.getLong("pedido_id"), rs.getString("codigo"),
                        CanalPedido.de(rs.getString("canal")), rs.getLong("cliente_id"),
                        rs.getObject("pagado_en", OffsetDateTime.class).toInstant(), rs.getInt("cantidad"),
                        rs.getInt("vigentes")),
                productoId, desde.atOffset(ZoneOffset.UTC), hasta.atOffset(ZoneOffset.UTC));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> ventaMostrador(String codigo) {
        return jdbc.queryForList("SELECT id FROM pedido WHERE codigo = ? AND canal = 'tienda'", Long.class, codigo)
                .stream().findFirst();
    }
}

package cl.primerplayer.catalogo.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import cl.primerplayer.catalogo.application.port.out.DescuentoRepositorio;
import lombok.RequiredArgsConstructor;

/** Adaptador JDBC de {@code descuento_producto}. Cada cambio de estado es un UPDATE condicional (0 filas = no aplica). */
@Component
@RequiredArgsConstructor
class DescuentoJdbcAdapter implements DescuentoRepositorio {

    private static final String FILA = """
            SELECT d.id, d.producto_id, p.nombre, p.precio, d.porcentaje, d.inicio, d.termino, d.aprobacion,
                   d.porcentaje_propuesto, d.motivo_rechazo
            FROM descuento_producto d JOIN producto p ON p.id = d.producto_id
            """;

    /** Hay algo esperando a un ADMIN: un descuento nuevo o un cambio de %. */
    private static final String PENDIENTE = "(aprobacion = 'PENDIENTE' OR porcentaje_propuesto IS NOT NULL)";

    private final JdbcTemplate jdbc;

    @Override
    public Optional<ProductoBase> bloquearProducto(long productoId) {
        return jdbc.query("SELECT id, nombre, precio FROM producto WHERE id = ? AND eliminado_en IS NULL FOR UPDATE",
                (rs, n) -> new ProductoBase(rs.getLong("id"), rs.getString("nombre"), rs.getLong("precio")),
                productoId).stream().findFirst();
    }

    @Override
    public boolean seCruza(long productoId, Instant inicio, Instant termino, boolean soloAprobados, Long excepto) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM descuento_producto
                               WHERE producto_id = ? AND eliminado_en IS NULL AND inicio < ? AND termino > ?
                                 AND aprobacion <> 'RECHAZADO' AND (NOT ? OR aprobacion = 'APROBADO')
                                 AND id <> coalesce(?, -1))
                """, Boolean.class, productoId, utc(termino), utc(inicio), soloAprobados, excepto));
    }

    @Override
    public long insertar(long productoId, int porcentaje, Instant inicio, Instant termino, long creadoPor, Instant ahora,
                         boolean pendiente) {
        Long id = jdbc.queryForObject("""
                INSERT INTO descuento_producto (producto_id, porcentaje, inicio, termino, creado_por, creado_en,
                                                aprobacion, solicitado_por, solicitado_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, productoId, porcentaje, utc(inicio), utc(termino), creadoPor, utc(ahora),
                pendiente ? "PENDIENTE" : "APROBADO", pendiente ? creadoPor : null, pendiente ? utc(ahora) : null);
        return id == null ? 0 : id;
    }

    @Override
    public Optional<Fila> porId(long id) {
        return jdbc.query(FILA + " WHERE d.id = ? AND d.eliminado_en IS NULL", (rs, n) -> fila(rs), id)
                .stream().findFirst();
    }

    @Override
    public boolean cambiarPorcentaje(long id, int porcentaje, Instant ahora) {
        return jdbc.update("""
                UPDATE descuento_producto SET porcentaje = ?, porcentaje_propuesto = NULL
                WHERE id = ? AND eliminado_en IS NULL AND termino > ? AND aprobacion <> 'RECHAZADO'
                """, porcentaje, id, utc(ahora)) == 1;
    }

    @Override
    public boolean proponerPorcentaje(long id, int porcentaje, long solicitante, Instant ahora) {
        return jdbc.update("""
                UPDATE descuento_producto SET porcentaje_propuesto = ?, solicitado_por = ?, solicitado_en = ?
                WHERE id = ? AND eliminado_en IS NULL AND termino > ? AND aprobacion = 'APROBADO'
                """, porcentaje, solicitante, utc(ahora), id, utc(ahora)) == 1;
    }

    @Override
    public boolean aprobar(long id, long revisor, Instant ahora) {
        return jdbc.update("""
                UPDATE descuento_producto
                SET aprobacion = 'APROBADO', porcentaje = coalesce(porcentaje_propuesto, porcentaje),
                    porcentaje_propuesto = NULL, revisado_por = ?, revisado_en = ?
                WHERE id = ? AND eliminado_en IS NULL AND termino > ? AND
                """ + PENDIENTE, revisor, utc(ahora), id, utc(ahora)) == 1;
    }

    @Override
    public boolean rechazar(long id, String motivo, long revisor, Instant ahora) {
        return jdbc.update("""
                UPDATE descuento_producto
                SET aprobacion = CASE WHEN aprobacion = 'PENDIENTE' THEN 'RECHAZADO' ELSE aprobacion END,
                    porcentaje_propuesto = NULL, motivo_rechazo = ?, revisado_por = ?, revisado_en = ?
                WHERE id = ? AND eliminado_en IS NULL AND
                """ + PENDIENTE, motivo, revisor, utc(ahora), id) == 1;
    }

    @Override
    public boolean quitar(long id, Instant ahora) {
        int eliminados = jdbc.update("""
                UPDATE descuento_producto SET eliminado_en = ?
                WHERE id = ? AND eliminado_en IS NULL AND termino > ? AND (inicio > ? OR aprobacion <> 'APROBADO')
                """, utc(ahora), id, utc(ahora), utc(ahora));
        return eliminados == 1 || jdbc.update("""
                UPDATE descuento_producto SET termino = ?, porcentaje_propuesto = NULL
                WHERE id = ? AND eliminado_en IS NULL AND aprobacion = 'APROBADO' AND inicio <= ? AND termino > ?
                """, utc(ahora), id, utc(ahora), utc(ahora)) == 1;
    }

    @Override
    public List<Fila> desde(Instant desde, Instant rechazadosDesde) {
        return jdbc.query(FILA + """
                 WHERE d.eliminado_en IS NULL
                   AND ((d.aprobacion <> 'RECHAZADO' AND d.termino > ?)
                        OR (d.aprobacion = 'RECHAZADO' AND d.revisado_en > ?))
                 ORDER BY d.inicio, d.id
                """, (rs, n) -> fila(rs), utc(desde), utc(rechazadosDesde));
    }

    @Override
    public List<Fila> vigentes(Collection<Long> productoIds, Instant ahora) {
        if (productoIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query(FILA + """
                 WHERE d.producto_id = ANY (?) AND d.eliminado_en IS NULL AND d.aprobacion = 'APROBADO'
                   AND d.inicio <= ? AND d.termino > ?
                """, (rs, n) -> fila(rs), productoIds.toArray(Long[]::new), utc(ahora), utc(ahora));
    }

    @Override
    public List<Fila> vigentesPublicados(Instant ahora) {
        return jdbc.query(FILA + """
                 WHERE d.eliminado_en IS NULL AND d.aprobacion = 'APROBADO' AND d.inicio <= ? AND d.termino > ?
                   AND p.publicado AND p.eliminado_en IS NULL
                 ORDER BY d.termino, d.id
                """, (rs, n) -> fila(rs), utc(ahora), utc(ahora));
    }

    private static Fila fila(ResultSet rs) throws SQLException {
        return new Fila(rs.getLong("id"), rs.getLong("producto_id"), rs.getString("nombre"), rs.getLong("precio"),
                rs.getInt("porcentaje"), rs.getObject("inicio", OffsetDateTime.class).toInstant(),
                rs.getObject("termino", OffsetDateTime.class).toInstant(), rs.getString("aprobacion"),
                (Integer) rs.getObject("porcentaje_propuesto", Integer.class), rs.getString("motivo_rechazo"));
    }

    private static OffsetDateTime utc(Instant i) {
        return i.atOffset(ZoneOffset.UTC);
    }
}

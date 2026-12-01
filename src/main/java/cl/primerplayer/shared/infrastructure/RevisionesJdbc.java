package cl.primerplayer.shared.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.JdbcTemplate;

import cl.primerplayer.shared.api.Revision;
import cl.primerplayer.shared.api.RevisionesRepositorio;
import cl.primerplayer.shared.api.RevisionesRepositorio.FilaRevision;

/**
 * Implementación JDBC de {@link RevisionesRepositorio} sobre una tabla con las columnas de aprobación (V24). Cada
 * adaptador de módulo crea la suya con el nombre de su tabla (constante, nunca un dato del usuario).
 */
public final class RevisionesJdbc implements RevisionesRepositorio {

    private static final Pattern NOMBRE = Pattern.compile("[a-z_]+");
    private static final String COLUMNAS = "id, aprobacion, propuesta::text AS propuesta_json, solicitado_por, "
            + "solicitado_en, revisado_por, revisado_en, motivo_rechazo";

    private final JdbcTemplate jdbc;
    private final String tabla;
    private final String vigentes;

    /** @param vigentes condición SQL fija de filas vivas (p. ej. {@code eliminado_en IS NULL}) o {@code TRUE} */
    public RevisionesJdbc(JdbcTemplate jdbc, String tabla, String vigentes) {
        if (!NOMBRE.matcher(tabla).matches()) {
            throw new IllegalArgumentException("Tabla inválida: " + tabla);
        }
        this.jdbc = jdbc;
        this.tabla = tabla;
        this.vigentes = vigentes;
    }

    // S2077: el SQL solo concatena el nombre de tabla (constante validada) y condiciones fijas; los valores van como "?".
    @SuppressWarnings("java:S2077")
    @Override
    public Optional<FilaRevision> bloquearRevision(long id) {
        return jdbc.query("SELECT " + COLUMNAS + " FROM " + tabla + " WHERE id = ? AND " + vigentes + " FOR UPDATE",
                (rs, n) -> fila(rs), id).stream().findFirst();
    }

    @SuppressWarnings("java:S2077")
    @Override
    public Map<Long, FilaRevision> revisiones(Collection<Long> ids) {
        Map<Long, FilaRevision> r = new LinkedHashMap<>();
        if (ids.isEmpty()) {
            return r;
        }
        jdbc.query("SELECT " + COLUMNAS + " FROM " + tabla + " WHERE id = ANY(?)",
                (ResultSet rs) -> {
                    r.put(rs.getLong("id"), fila(rs));
                }, (Object) ids.toArray(Long[]::new));
        return r;
    }

    @SuppressWarnings("java:S2077")
    @Override
    public void marcarPendiente(long id, long solicitante, Instant ahora) {
        jdbc.update("UPDATE " + tabla + " SET aprobacion = 'PENDIENTE', propuesta = NULL, solicitado_por = ?, "
                + "solicitado_en = ?, revisado_por = NULL, revisado_en = NULL, motivo_rechazo = NULL, "
                + "actualizado_en = ? WHERE id = ?", solicitante, utc(ahora), utc(ahora), id);
    }

    @SuppressWarnings("java:S2077")
    @Override
    public void proponer(long id, String propuestaJson, long solicitante, Instant ahora) {
        jdbc.update("UPDATE " + tabla + " SET propuesta = ?::jsonb, solicitado_por = ?, solicitado_en = ?, "
                + "motivo_rechazo = NULL, actualizado_en = ? WHERE id = ?", propuestaJson, solicitante, utc(ahora),
                utc(ahora), id);
    }

    @SuppressWarnings("java:S2077")
    @Override
    public void aprobar(long id, long revisor, Instant ahora) {
        jdbc.update("UPDATE " + tabla + " SET aprobacion = 'APROBADO', propuesta = NULL, revisado_por = ?, "
                + "revisado_en = ?, motivo_rechazo = NULL, actualizado_en = ? WHERE id = ?", revisor, utc(ahora),
                utc(ahora), id);
    }

    @SuppressWarnings("java:S2077")
    @Override
    public void rechazar(long id, String motivo, long revisor, Instant ahora) {
        jdbc.update("UPDATE " + tabla + " SET aprobacion = CASE WHEN aprobacion = 'PENDIENTE' THEN 'RECHAZADO' "
                + "ELSE aprobacion END, propuesta = NULL, motivo_rechazo = ?, revisado_por = ?, revisado_en = ?, "
                + "actualizado_en = ? WHERE id = ?", motivo, revisor, utc(ahora), utc(ahora), id);
    }

    @SuppressWarnings("java:S2077")
    @Override
    public long porRevisar() {
        Long n = jdbc.queryForObject("SELECT count(*) FROM " + tabla + " WHERE " + vigentes
                + " AND (aprobacion = 'PENDIENTE' OR propuesta IS NOT NULL)", Long.class);
        return n == null ? 0 : n;
    }

    private static FilaRevision fila(ResultSet rs) throws SQLException {
        String json = rs.getString("propuesta_json");
        Revision r = new Revision(Revision.Estado.valueOf(rs.getString("aprobacion")), json != null,
                rs.getObject("solicitado_por", Long.class), instante(rs, "solicitado_en"),
                rs.getObject("revisado_por", Long.class), instante(rs, "revisado_en"), rs.getString("motivo_rechazo"));
        return new FilaRevision(r, json);
    }

    private static Instant instante(ResultSet rs, String col) throws SQLException {
        OffsetDateTime o = rs.getObject(col, OffsetDateTime.class);
        return o == null ? null : o.toInstant();
    }

    private static OffsetDateTime utc(Instant i) {
        return i.atOffset(ZoneOffset.UTC);
    }
}

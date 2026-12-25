package cl.primerplayer.inicio.infrastructure;

import java.util.regex.Pattern;

import org.springframework.jdbc.core.JdbcTemplate;

import cl.primerplayer.inicio.application.port.out.AltasContenido;

/**
 * Implementación JDBC de {@link AltasContenido} sobre una tabla con {@code id} y {@code orden}. Cada adaptador crea la
 * suya con el nombre de su tabla (constante, nunca un dato del usuario).
 */
final class AltasContenidoJdbc implements AltasContenido {

    private static final Pattern NOMBRE = Pattern.compile("[a-z_]+");
    private static final int MAX_ORDEN = 9999;
    private static final int PASO_ORDEN = 10;

    private final JdbcTemplate jdbc;
    private final String tabla;
    private final long claveLock;

    /** @param claveLock clave del advisory lock que serializa las altas: un número fijo y propio de cada tabla */
    AltasContenidoJdbc(JdbcTemplate jdbc, String tabla, long claveLock) {
        if (!NOMBRE.matcher(tabla).matches()) {
            throw new IllegalArgumentException("Tabla inválida: " + tabla);
        }
        this.jdbc = jdbc;
        this.tabla = tabla;
        this.claveLock = claveLock;
    }

    @Override
    public void bloquearAltas() {
        jdbc.query("SELECT pg_advisory_xact_lock(?)", rs -> null, claveLock);
    }

    // S2077: el SQL solo concatena el nombre de tabla (constante validada); los valores van como "?".
    @SuppressWarnings("java:S2077")
    @Override
    public long contar() {
        Long n = jdbc.queryForObject("SELECT count(*) FROM " + tabla, Long.class);
        return n == null ? 0 : n;
    }

    @SuppressWarnings("java:S2077")
    @Override
    public int siguienteOrden() {
        Integer max = jdbc.queryForObject("SELECT max(orden) FROM " + tabla, Integer.class);
        return max == null ? PASO_ORDEN : Math.min(max + PASO_ORDEN, MAX_ORDEN);
    }

    @SuppressWarnings("java:S2077")
    @Override
    public int eliminar(long id) {
        return jdbc.update("DELETE FROM " + tabla + " WHERE id = ?", id);
    }
}

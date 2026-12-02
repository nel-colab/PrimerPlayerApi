package cl.primerplayer.catalogo.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import cl.primerplayer.catalogo.application.port.out.TiposProductoRepositorio;
import lombok.RequiredArgsConstructor;

/** Tipos de producto y editoriales con JdbcTemplate. El uso se cuenta en la misma consulta. */
@Component
@RequiredArgsConstructor
class TiposProductoJdbcAdapter implements TiposProductoRepositorio {

    private static final String SELECT_TIPO = """
            SELECT t.id, t.categoria_id, c.slug, c.titulo, t.franquicia_id, f.nombre AS franquicia,
                   t.editorial_id, e.nombre AS editorial, t.valor, t.nombre, t.orden,
                   (SELECT count(*) FROM producto p
                     WHERE p.categoria_id = t.categoria_id AND lower(btrim(p.tipo)) = lower(t.valor)) AS productos,
                   (SELECT count(*) FROM producto_revision r
                     WHERE (r.datos_propuestos ->> 'categoria' = c.slug
                            AND lower(btrim(r.datos_propuestos ->> 'tipo')) = lower(t.valor))
                        OR (r.datos_aprobados ->> 'categoria' = c.slug
                            AND lower(btrim(r.datos_aprobados ->> 'tipo')) = lower(t.valor))) AS revisiones
            FROM tipo_producto t
            JOIN categoria c ON c.id = t.categoria_id
            LEFT JOIN franquicia f ON f.id = t.franquicia_id
            LEFT JOIN editorial e ON e.id = t.editorial_id
            """;

    private static final String SELECT_EDITORIAL = """
            SELECT e.id, e.nombre,
                   (SELECT count(*) FROM producto p WHERE lower(btrim(p.marca)) = lower(e.nombre)) AS productos,
                   (SELECT count(*) FROM tipo_producto t WHERE t.editorial_id = e.id) AS tipos,
                   (SELECT count(*) FROM producto_revision r
                     WHERE lower(btrim(r.datos_propuestos ->> 'marca')) = lower(e.nombre)
                        OR lower(btrim(r.datos_aprobados ->> 'marca')) = lower(e.nombre)) AS revisiones
            FROM editorial e
            """;

    private final JdbcTemplate jdbc;

    // ---------- tipos ----------

    @Override
    public List<FilaTipo> tipos() {
        return jdbc.query(SELECT_TIPO + " ORDER BY c.orden, c.id, t.orden, lower(t.nombre), t.id",
                (rs, n) -> tipo(rs));
    }

    @Override
    public Optional<FilaTipo> tipo(int id) {
        return jdbc.query(SELECT_TIPO + " WHERE t.id = ?", (rs, n) -> tipo(rs), id).stream().findFirst();
    }

    @Override
    public boolean existeTipo(int categoriaId, String texto, Integer exceptoId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM tipo_producto
                               WHERE categoria_id = ? AND (lower(valor) = lower(?) OR lower(nombre) = lower(?))
                                 AND (CAST(? AS integer) IS NULL OR id <> CAST(? AS integer)))
                """, Boolean.class, categoriaId, texto, texto, exceptoId, exceptoId));
    }

    @Override
    public int siguienteOrden(int categoriaId) {
        Integer max = jdbc.queryForObject("SELECT max(orden) FROM tipo_producto WHERE categoria_id = ?",
                Integer.class, categoriaId);
        return max == null ? 10 : Math.min(max + 10, 9999);
    }

    @Override
    public int crearTipo(int categoriaId, Integer franquiciaId, Integer editorialId, String valor, String nombre,
                         int orden) {
        Integer id = jdbc.queryForObject("""
                INSERT INTO tipo_producto (categoria_id, franquicia_id, editorial_id, valor, nombre, orden)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id
                """, Integer.class, categoriaId, franquiciaId, editorialId, valor, nombre, orden);
        return Objects.requireNonNull(id);
    }

    @Override
    public void actualizarTipo(int id, Integer franquiciaId, Integer editorialId, String nombre, int orden) {
        jdbc.update("""
                UPDATE tipo_producto SET franquicia_id = ?, editorial_id = ?, nombre = ?, orden = ? WHERE id = ?
                """, franquiciaId, editorialId, nombre, orden, id);
    }

    @Override
    public void eliminarTipo(int id) {
        jdbc.update("DELETE FROM tipo_producto WHERE id = ?", id);
    }

    @Override
    public Optional<String> categoriaAsignable(int categoriaId) {
        return jdbc.query("SELECT slug FROM categoria WHERE id = ? AND es_hoja AND slug <> 'todos'",
                (rs, n) -> rs.getString("slug"), categoriaId).stream().findFirst();
    }

    @Override
    public boolean existeFranquicia(int id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM franquicia WHERE id = ?)",
                Boolean.class, id));
    }

    private static FilaTipo tipo(ResultSet rs) throws SQLException {
        return new FilaTipo(rs.getInt("id"), rs.getInt("categoria_id"), rs.getString("slug"), rs.getString("titulo"),
                rs.getObject("franquicia_id", Integer.class), rs.getString("franquicia"),
                rs.getObject("editorial_id", Integer.class), rs.getString("editorial"), rs.getString("valor"),
                rs.getString("nombre"), rs.getInt("orden"), rs.getLong("productos"), rs.getLong("revisiones"));
    }

    // ---------- editoriales ----------

    @Override
    public List<FilaEditorial> editoriales() {
        return jdbc.query(SELECT_EDITORIAL + " ORDER BY lower(e.nombre), e.id", (rs, n) -> editorial(rs));
    }

    @Override
    public Optional<FilaEditorial> editorial(int id) {
        return jdbc.query(SELECT_EDITORIAL + " WHERE e.id = ?", (rs, n) -> editorial(rs), id).stream().findFirst();
    }

    @Override
    public boolean existeEditorial(String nombre, Integer exceptoId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM editorial
                               WHERE lower(nombre) = lower(?)
                                 AND (CAST(? AS integer) IS NULL OR id <> CAST(? AS integer)))
                """, Boolean.class, nombre, exceptoId, exceptoId));
    }

    @Override
    public int crearEditorial(String nombre) {
        Integer id = jdbc.queryForObject("INSERT INTO editorial (nombre) VALUES (?) RETURNING id", Integer.class,
                nombre);
        return Objects.requireNonNull(id);
    }

    @Override
    public void renombrarEditorial(int id, String nombre) {
        jdbc.update("UPDATE editorial SET nombre = ? WHERE id = ?", nombre, id);
    }

    @Override
    public int renombrarMarcaEnProductos(String anterior, String nuevo) {
        // Sube la versión: quien tenga el producto abierto en el mantenedor verá el cambio antes de pisarlo.
        return jdbc.update("""
                UPDATE producto SET marca = ?, version = version + 1, actualizado_en = now()
                WHERE lower(btrim(marca)) = lower(?)
                """, nuevo, anterior);
    }

    @Override
    public int renombrarMarcaEnRevisionesPendientes(String anterior, String nuevo) {
        return jdbc.update("""
                UPDATE producto_revision
                SET datos_propuestos = jsonb_set(datos_propuestos, '{marca}', to_jsonb(CAST(? AS text)))
                WHERE estado = 'PENDIENTE' AND lower(btrim(datos_propuestos ->> 'marca')) = lower(?)
                """, nuevo, anterior);
    }

    @Override
    public void eliminarEditorial(int id) {
        jdbc.update("DELETE FROM editorial WHERE id = ?", id);
    }

    private static FilaEditorial editorial(ResultSet rs) throws SQLException {
        return new FilaEditorial(rs.getInt("id"), rs.getString("nombre"), rs.getLong("productos"),
                rs.getLong("tipos"), rs.getLong("revisiones"));
    }
}

package cl.primerplayer.inicio.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import cl.primerplayer.inicio.application.port.out.AltasContenido;
import cl.primerplayer.inicio.application.port.out.BannerRepositorio;
import cl.primerplayer.shared.api.RevisionesRepositorio;
import cl.primerplayer.shared.infrastructure.RevisionesJdbc;
import lombok.experimental.Delegate;

/** Banners con JdbcTemplate: tabla pequeña (máx. 7 filas) sin relaciones que justifiquen JPA. */
@Component
class BannerJdbcAdapter implements BannerRepositorio {

    private static final String SELECT = "SELECT id, titulo, imagen_archivo_id, url, inicio, termino, orden FROM banner";
    private static final String ORDEN = " ORDER BY orden, id";
    /** Clave del advisory lock que serializa las altas (cualquier número fijo y propio de este uso). */
    private static final long LOCK_ALTAS = 0x42414E4E4552L;   // "BANNER"

    private final JdbcTemplate jdbc;
    @Delegate(types = RevisionesRepositorio.class)
    private final RevisionesJdbc revisiones;
    @Delegate(types = AltasContenido.class)
    private final AltasContenidoJdbc altas;

    BannerJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.revisiones = new RevisionesJdbc(jdbc, "banner", "TRUE");
        this.altas = new AltasContenidoJdbc(jdbc, "banner", LOCK_ALTAS);
    }

    @Override
    public List<FilaBanner> vigentes(Instant ahora) {
        Timestamp t = Timestamp.from(ahora);
        return jdbc.query(SELECT + " WHERE inicio <= ? AND termino > ? AND aprobacion = 'APROBADO'" + ORDEN, (rs, n) -> fila(rs), t, t);
    }

    @Override
    public List<FilaBanner> todos() {
        return jdbc.query(SELECT + ORDEN, (rs, n) -> fila(rs));
    }

    @Override
    public Optional<FilaBanner> porId(long id) {
        return jdbc.query(SELECT + " WHERE id = ?", (rs, n) -> fila(rs), id).stream().findFirst();
    }

    @Override
    public long crear(NuevoBanner d) {
        Long id = jdbc.queryForObject("""
                INSERT INTO banner (titulo, imagen_archivo_id, url, inicio, termino, orden)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, d.titulo(), d.imagenId(), d.url(), Timestamp.from(d.inicio()),
                Timestamp.from(d.termino()), d.orden());
        return id == null ? 0 : id;
    }

    @Override
    public void actualizar(long id, NuevoBanner d, Instant ahora) {
        jdbc.update("""
                UPDATE banner SET titulo = ?, imagen_archivo_id = ?, url = ?, inicio = ?, termino = ?, orden = ?,
                                  actualizado_en = ?
                WHERE id = ?
                """, d.titulo(), d.imagenId(), d.url(), Timestamp.from(d.inicio()), Timestamp.from(d.termino()),
                d.orden(), Timestamp.from(ahora), id);
    }

    private static FilaBanner fila(ResultSet rs) throws SQLException {
        return new FilaBanner(rs.getLong("id"), rs.getString("titulo"), rs.getObject("imagen_archivo_id", UUID.class),
                rs.getString("url"), rs.getTimestamp("inicio").toInstant(), rs.getTimestamp("termino").toInstant(),
                rs.getInt("orden"));
    }
}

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

import cl.primerplayer.inicio.api.PanelesUseCase.LadoImagen;
import cl.primerplayer.inicio.application.port.out.AltasContenido;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio;
import cl.primerplayer.shared.api.RevisionesRepositorio;
import cl.primerplayer.shared.infrastructure.RevisionesJdbc;
import lombok.experimental.Delegate;

/** Paneles del inicio con JdbcTemplate (tabla pequeña, máx. 12 filas). */
@Component
class PanelJdbcAdapter implements PanelRepositorio {

    private static final String SELECT =
            "SELECT id, titulo, url, imagen_archivo_id, imagen_lado, orden FROM panel_inicio";
    /** Clave del advisory lock que serializa las altas (distinta de la de banners). */
    private static final long LOCK_ALTAS = 0x50414E454CL;   // "PANEL"

    private final JdbcTemplate jdbc;
    @Delegate(types = RevisionesRepositorio.class)
    private final RevisionesJdbc revisiones;
    @Delegate(types = AltasContenido.class)
    private final AltasContenidoJdbc altas;

    PanelJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.revisiones = new RevisionesJdbc(jdbc, "panel_inicio", "TRUE");
        this.altas = new AltasContenidoJdbc(jdbc, "panel_inicio", LOCK_ALTAS);
    }

    @Override
    public List<FilaPanel> publicados() {
        return jdbc.query(SELECT + " WHERE aprobacion = 'APROBADO' ORDER BY orden, id", (rs, n) -> fila(rs));
    }

    @Override
    public List<FilaPanel> todos() {
        return jdbc.query(SELECT + " ORDER BY orden, id", (rs, n) -> fila(rs));
    }

    @Override
    public Optional<FilaPanel> porId(long id) {
        return jdbc.query(SELECT + " WHERE id = ?", (rs, n) -> fila(rs), id).stream().findFirst();
    }

    @Override
    public long crear(NuevoPanel d) {
        Long id = jdbc.queryForObject("""
                INSERT INTO panel_inicio (titulo, url, imagen_archivo_id, imagen_lado, orden)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """, Long.class, d.titulo(), d.url(), d.imagenId(), d.lado().valor(), d.orden());
        return id == null ? 0 : id;
    }

    @Override
    public void actualizar(long id, NuevoPanel d, Instant ahora) {
        jdbc.update("""
                UPDATE panel_inicio SET titulo = ?, url = ?, imagen_archivo_id = ?, imagen_lado = ?, orden = ?,
                                        actualizado_en = ?
                WHERE id = ?
                """, d.titulo(), d.url(), d.imagenId(), d.lado().valor(), d.orden(), Timestamp.from(ahora), id);
    }

    private static FilaPanel fila(ResultSet rs) throws SQLException {
        return new FilaPanel(rs.getLong("id"), rs.getString("titulo"), rs.getString("url"),
                rs.getObject("imagen_archivo_id", UUID.class), LadoImagen.de(rs.getString("imagen_lado")),
                rs.getInt("orden"));
    }
}

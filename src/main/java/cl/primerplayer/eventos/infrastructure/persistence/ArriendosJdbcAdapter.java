package cl.primerplayer.eventos.infrastructure.persistence;

import static cl.primerplayer.eventos.infrastructure.persistence.AgendaYCuposJdbcAdapter.instante;
import static cl.primerplayer.eventos.infrastructure.persistence.AgendaYCuposJdbcAdapter.utc;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import cl.primerplayer.eventos.api.ArriendoExceptions;
import cl.primerplayer.eventos.api.ArriendosUseCase.Aprobacion;
import cl.primerplayer.eventos.api.ArriendosUseCase.BloqueoVista;
import cl.primerplayer.eventos.api.ArriendosUseCase.ConsolaVista;
import cl.primerplayer.eventos.api.ArriendosUseCase.DatosConsola;
import cl.primerplayer.eventos.api.ArriendosUseCase.EstadoReserva;
import cl.primerplayer.eventos.api.ArriendosUseCase.EventoAgendado;
import cl.primerplayer.eventos.api.ArriendosUseCase.NuevoBloqueo;
import cl.primerplayer.eventos.api.ArriendosUseCase.ReservaVista;
import cl.primerplayer.eventos.api.TipoEvento;
import cl.primerplayer.eventos.application.port.out.ArriendosRepositorio;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class ArriendosJdbcAdapter implements ArriendosRepositorio {

    private static final String CONSOLA = """
            SELECT id, nombre, descripcion, precio_media_hora, precio_hora, hora_desde, hora_hasta, activa,
                   aprobacion, motivo_rechazo
            FROM consola_arriendo WHERE eliminado_en IS NULL
            """;

    /** Consultas fijas (sin armar SQL en tiempo de ejecución): todas las consolas o solo las que ve el público. */
    private static final String CONSOLAS_TODAS = CONSOLA + " ORDER BY nombre";
    private static final String CONSOLAS_PUBLICAS = CONSOLA + " AND activa AND aprobacion = 'APROBADO' ORDER BY nombre";

    private static final String RESERVA = """
            SELECT r.id, r.consola_id, c.nombre AS consola, r.cliente_id, r.nombre, r.telefono, r.inicio, r.fin,
                   r.precio, r.estado, r.pedido_id
            FROM reserva_consola r JOIN consola_arriendo c ON c.id = r.consola_id
            """;

    private final JdbcTemplate jdbc;

    // ---------- consolas ----------

    @Override
    public List<ConsolaVista> consolas(boolean soloPublicas) {
        return jdbc.query(soloPublicas ? CONSOLAS_PUBLICAS : CONSOLAS_TODAS, ArriendosJdbcAdapter::consola);
    }

    @Override
    public Optional<ConsolaVista> consola(long id) {
        return jdbc.query(CONSOLA + " AND id = ?", ArriendosJdbcAdapter::consola, id).stream().findFirst();
    }

    @Override
    public long crearConsola(DatosConsola d, Aprobacion aprobacion, Long solicitadoPor, Instant ahora) {
        return conNombreUnico(() -> jdbc.queryForObject("""
                INSERT INTO consola_arriendo (nombre, descripcion, precio_media_hora, precio_hora, hora_desde,
                       hora_hasta, activa, aprobacion, solicitado_por, solicitado_en, creado_en, actualizado_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, d.nombre(), d.descripcion(), d.precioMediaHora(), d.precioHora(), d.horaDesde(),
                d.horaHasta(), d.activa(), aprobacion.name(), solicitadoPor, solicitadoPor == null ? null : utc(ahora),
                utc(ahora), utc(ahora)));
    }

    @Override
    public boolean editarConsola(long id, DatosConsola d, Aprobacion aprobacion, Long solicitadoPor, Instant ahora) {
        return conNombreUnico(() -> jdbc.update("""
                UPDATE consola_arriendo SET nombre = ?, descripcion = ?, precio_media_hora = ?, precio_hora = ?,
                       hora_desde = ?, hora_hasta = ?, activa = ?, aprobacion = ?, motivo_rechazo = NULL,
                       solicitado_por = ?, solicitado_en = ?, actualizado_en = ?
                WHERE id = ? AND eliminado_en IS NULL
                """, d.nombre(), d.descripcion(), d.precioMediaHora(), d.precioHora(), d.horaDesde(), d.horaHasta(),
                d.activa(), aprobacion.name(), solicitadoPor, solicitadoPor == null ? null : utc(ahora), utc(ahora),
                id)) == 1;
    }

    @Override
    public boolean eliminarConsola(long id, Instant ahora) {
        return jdbc.update("UPDATE consola_arriendo SET eliminado_en = ? WHERE id = ? AND eliminado_en IS NULL",
                utc(ahora), id) == 1;
    }

    @Override
    public boolean revisarConsola(long id, Aprobacion resultado, String motivo, long adminId, Instant ahora) {
        return jdbc.update("""
                UPDATE consola_arriendo SET aprobacion = ?, motivo_rechazo = ?, revisado_por = ?, revisado_en = ?
                WHERE id = ? AND eliminado_en IS NULL AND aprobacion = 'PENDIENTE'
                """, resultado.name(), motivo, adminId, utc(ahora), id) == 1;
    }

    @Override
    public boolean existeNombre(String nombre, Long excluirId) {
        Boolean existe = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM consola_arriendo
                               WHERE eliminado_en IS NULL AND lower(nombre) = lower(?) AND id <> ?)
                """, Boolean.class, nombre, excluirId == null ? -1L : excluirId);
        return Boolean.TRUE.equals(existe);
    }

    // ---------- reservas ----------

    @Override
    public List<ReservaVista> reservas(Instant desde, Instant hasta, Long consolaId) {
        return jdbc.query(RESERVA + """
                WHERE r.estado <> 'CANCELADA' AND r.inicio < ? AND r.fin > ? AND (?::bigint IS NULL OR r.consola_id = ?)
                ORDER BY r.inicio, c.nombre
                """, ArriendosJdbcAdapter::reserva, utc(hasta), utc(desde), consolaId, consolaId);
    }

    @Override
    public List<ReservaVista> deCliente(long clienteId) {
        return jdbc.query(RESERVA + " WHERE r.cliente_id = ? ORDER BY r.inicio DESC LIMIT 50",
                ArriendosJdbcAdapter::reserva, clienteId);
    }

    @Override
    public Optional<ReservaVista> reserva(long id) {
        return jdbc.query(RESERVA + " WHERE r.id = ?", ArriendosJdbcAdapter::reserva, id).stream().findFirst();
    }

    @Override
    public long guardarReserva(long consolaId, Long clienteId, String nombre, String telefono, Instant inicio,
                               Instant fin, long precio, long creadoPor, EstadoReserva estado, long pedidoId) {
        try {
            return jdbc.queryForObject("""
                    INSERT INTO reserva_consola (consola_id, cliente_id, nombre, telefono, inicio, fin, precio, creado_por,
                                                 estado, pedido_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                    """, Long.class, consolaId, clienteId, nombre, telefono, utc(inicio), utc(fin), precio, creadoPor,
                    estado.name(), pedidoId);
        } catch (DataIntegrityViolationException e) {
            throw new ArriendoExceptions.HorarioOcupado();   // EXCLUDE: red final contra dos reservas a la vez
        }
    }

    @Override
    public void confirmarDePedido(long pedidoId) {
        jdbc.update("UPDATE reserva_consola SET estado = 'RESERVADA' WHERE pedido_id = ? AND estado = 'PENDIENTE_PAGO'",
                pedidoId);
    }

    @Override
    public void cancelarDePedido(long pedidoId, Instant ahora) {
        jdbc.update("""
                UPDATE reserva_consola SET estado = 'CANCELADA', cancelada_en = ?
                WHERE pedido_id = ? AND estado <> 'CANCELADA'
                """, utc(ahora), pedidoId);
    }

    @Override
    public boolean cancelarDePedido(long pedidoId, long consolaId, Instant inicio, Instant ahora) {
        return jdbc.update("""
                UPDATE reserva_consola SET estado = 'CANCELADA', cancelada_en = ?
                WHERE pedido_id = ? AND consola_id = ? AND inicio = ? AND estado = 'RESERVADA'
                """, utc(ahora), pedidoId, consolaId, utc(inicio)) == 1;
    }

    @Override
    public boolean cancelarReserva(long id, long usuarioId, Instant ahora) {
        return jdbc.update("""
                UPDATE reserva_consola SET estado = 'CANCELADA', cancelada_por = ?, cancelada_en = ?
                WHERE id = ? AND estado = 'RESERVADA'
                """, usuarioId, utc(ahora), id) == 1;
    }

    // ---------- bloqueos ----------

    @Override
    public List<BloqueoVista> bloqueos(Instant desde, Instant hasta, Long consolaId) {
        return jdbc.query("""
                SELECT id, consola_id, inicio, fin, motivo FROM bloqueo_arriendo
                WHERE inicio < ? AND fin > ? AND (?::bigint IS NULL OR consola_id IS NULL OR consola_id = ?)
                ORDER BY inicio
                """, (rs, n) -> new BloqueoVista(rs.getLong("id"), rs.getObject("consola_id", Long.class),
                        instante(rs, "inicio"), instante(rs, "fin"), rs.getString("motivo")),
                utc(hasta), utc(desde), consolaId, consolaId);
    }

    @Override
    public long guardarBloqueo(NuevoBloqueo n, long usuarioId) {
        return jdbc.queryForObject("""
                INSERT INTO bloqueo_arriendo (consola_id, inicio, fin, motivo, creado_por)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """, Long.class, n.consolaId(), utc(n.inicio()), utc(n.fin()), n.motivo(), usuarioId);
    }

    @Override
    public boolean quitarBloqueo(long id) {
        return jdbc.update("DELETE FROM bloqueo_arriendo WHERE id = ?", id) == 1;
    }

    // ---------- calendario ----------

    @Override
    public List<EventoAgendado> eventos(Instant desde, Instant hasta, Duration duracionEstimada) {
        double segundos = duracionEstimada.toSeconds();
        return jdbc.query("""
                SELECT id, titulo, tipo, publicado, fecha_hora AS inicio,
                       COALESCE(fecha_hora_fin, fecha_hora + make_interval(secs => ?)) AS fin
                FROM evento
                WHERE eliminado_en IS NULL
                  AND tstzrange(fecha_hora, COALESCE(fecha_hora_fin, fecha_hora + make_interval(secs => ?)))
                      && tstzrange(?, ?)
                ORDER BY fecha_hora, id
                """, (rs, n) -> new EventoAgendado(rs.getLong("id"), rs.getString("titulo"),
                        TipoEvento.desdeSlug(rs.getString("tipo")), instante(rs, "inicio"), instante(rs, "fin"),
                        rs.getBoolean("publicado")),
                segundos, segundos, utc(desde), utc(hasta));
    }

    // ---------- mapeo ----------

    private static <T> T conNombreUnico(java.util.function.Supplier<T> accion) {
        try {
            return accion.get();
        } catch (DataIntegrityViolationException e) {
            throw new ArriendoExceptions.NombreRepetido();   // uq_consola_nombre: carrera entre dos altas
        }
    }

    private static ConsolaVista consola(ResultSet rs, int n) throws SQLException {
        return new ConsolaVista(rs.getLong("id"), rs.getString("nombre"), rs.getString("descripcion"),
                rs.getLong("precio_media_hora"), rs.getLong("precio_hora"),
                rs.getObject("hora_desde", LocalTime.class), rs.getObject("hora_hasta", LocalTime.class),
                rs.getBoolean("activa"), Aprobacion.valueOf(rs.getString("aprobacion")), rs.getString("motivo_rechazo"));
    }

    private static ReservaVista reserva(ResultSet rs, int n) throws SQLException {
        return new ReservaVista(rs.getLong("id"), rs.getLong("consola_id"), rs.getString("consola"),
                rs.getObject("cliente_id", Long.class), rs.getString("nombre"), rs.getString("telefono"),
                instante(rs, "inicio"), instante(rs, "fin"), rs.getLong("precio"),
                EstadoReserva.valueOf(rs.getString("estado")), rs.getObject("pedido_id", Long.class));
    }
}

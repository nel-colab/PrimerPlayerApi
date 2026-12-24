package cl.primerplayer.concursos.infrastructure;

import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import cl.primerplayer.concursos.api.AdministrarConcursosUseCase.Contacto;
import cl.primerplayer.concursos.api.ConcursoVista;
import cl.primerplayer.concursos.api.ConcursoVista.Conteo;
import cl.primerplayer.concursos.api.ConcursoVista.EstadoConcurso;
import cl.primerplayer.concursos.api.ConcursoVista.LugarVista;
import cl.primerplayer.concursos.api.DatosConcurso;
import cl.primerplayer.concursos.api.Tematica;
import cl.primerplayer.concursos.application.port.out.ConcursoRepositorio;
import cl.primerplayer.concursos.domain.Cadena.Cabeza;
import cl.primerplayer.concursos.domain.Cadena.Eslabon;
import cl.primerplayer.concursos.domain.Cadena.Nuevo;
import cl.primerplayer.concursos.domain.Cadena.Tipo;
import cl.primerplayer.concursos.domain.Sorteo.Boleto;
import cl.primerplayer.concursos.domain.Sorteo.Lugar;
import lombok.RequiredArgsConstructor;

/** Adaptador JDBC de concursos. Los movimientos y resultados solo se insertan (V32 rechaza lo demás). */
@Component
@RequiredArgsConstructor
class ConcursoJdbcAdapter implements ConcursoRepositorio {

    private static final int LOTE = 500;
    /** Sin 0/O ni 1/I/L: el código se dicta en el mostrador. */
    private static final String ALFABETO = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final SecureRandom ALEATORIO = new SecureRandom();

    /** Boletos vigentes: emitidos y no anulados. */
    private static final String VIGENTES = """
            concurso_movimiento m JOIN concurso_participante p ON p.id = m.participante_id
            WHERE m.tipo = 'EMISION' AND NOT EXISTS (SELECT 1 FROM concurso_movimiento a
              WHERE a.concurso_id = m.concurso_id AND a.boleto = m.boleto AND a.tipo = 'ANULACION')
            """;

    // Consultas completas y constantes: los datos entran siempre como parámetros.
    private static final String CONCURSO = "SELECT * FROM concurso ";
    private static final String BOLETOS_DE = """
            SELECT m.concurso_id, m.boleto, p.id, p.codigo,
                   (p.cliente_id IS NOT NULL OR EXISTS (SELECT 1 FROM concurso_contacto k
                     WHERE k.participante_id = p.id)) AS identificado
            FROM\s""" + VIGENTES;
    private static final String EN_ORDEN = " ORDER BY m.concurso_id DESC, m.boleto";
    private static final String BOLETOS_DE_CLIENTE = BOLETOS_DE + " AND p.cliente_id = ?" + EN_ORDEN;
    private static final String BOLETOS_DE_PEDIDO = BOLETOS_DE + " AND p.pedido_id = ?" + EN_ORDEN;

    private final JdbcTemplate jdbc;

    // ---------- concurso ----------

    @Override
    public String siguienteCodigo(int anio) {
        return "PPC-%d-%03d".formatted(anio, jdbc.queryForObject("SELECT nextval('concurso_codigo_seq')", Long.class));
    }

    @Override
    public long insertar(String codigo, DatosConcurso d, String productoNombre, long productoPrecio, long adminId,
                         Instant ahora) {
        return jdbc.queryForObject("""
                INSERT INTO concurso (codigo, titulo, descripcion, premio, premio_valor, premio_imagen_url, producto_id,
                  producto_nombre, producto_precio, bases, ganadores, inicia_en, cierra_en, sorteo_en, tematica,
                  creado_por, creado_en, actualizado_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, codigo, d.titulo(), d.descripcion(), d.premio(), d.premioValor(), d.premioImagenUrl(),
                d.productoId(), productoNombre, productoPrecio, d.bases(), d.ganadores(), ts(d.iniciaEn()),
                ts(d.cierraEn()), ts(d.sorteoEn()), d.tematica().name(), adminId, ts(ahora), ts(ahora));
    }

    @Override
    public boolean actualizar(long id, DatosConcurso d, String productoNombre, long productoPrecio, Instant ahora) {
        return jdbc.update("""
                UPDATE concurso SET titulo = ?, descripcion = ?, premio = ?, premio_valor = ?, premio_imagen_url = ?,
                  producto_id = ?, producto_nombre = ?, producto_precio = ?, bases = ?, ganadores = ?, inicia_en = ?,
                  cierra_en = ?, sorteo_en = ?, tematica = ?, actualizado_en = ?
                WHERE id = ? AND estado = 'BORRADOR'
                """, d.titulo(), d.descripcion(), d.premio(), d.premioValor(), d.premioImagenUrl(), d.productoId(),
                productoNombre, productoPrecio, d.bases(), d.ganadores(), ts(d.iniciaEn()), ts(d.cierraEn()),
                ts(d.sorteoEn()), d.tematica().name(), ts(ahora), id) == 1;
    }

    @Override
    public boolean eliminarBorrador(long id) {
        return jdbc.update("DELETE FROM concurso WHERE id = ? AND estado = 'BORRADOR'", id) == 1;
    }

    @Override
    public boolean publicar(long id, long ronda, String reglas, String huellaReglas, long adminId, Instant ahora) {
        return jdbc.update("""
                UPDATE concurso SET estado = 'PUBLICADO', ronda = ?, reglas = ?, huella_reglas = ?, publicado_por = ?,
                  publicado_en = ?, actualizado_en = ?
                WHERE id = ? AND estado = 'BORRADOR'
                """, ronda, reglas, huellaReglas, adminId, ts(ahora), ts(ahora), id) == 1;
    }

    @Override
    public boolean cancelar(long id, Instant ahora) {
        return jdbc.update("""
                UPDATE concurso SET estado = 'CANCELADO', cancelado_en = ?, actualizado_en = ?
                WHERE id = ? AND estado = 'PUBLICADO'
                  AND NOT EXISTS (SELECT 1 FROM concurso_movimiento m WHERE m.concurso_id = concurso.id)
                """, ts(ahora), ts(ahora), id) == 1;
    }

    @Override
    public boolean productoEnConcurso(long productoId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM concurso WHERE producto_id = ? AND estado = 'PUBLICADO')", Boolean.class, productoId));
    }

    @Override
    public Optional<ConcursoVista> porId(long id) {
        return cargar(CONCURSO + "WHERE id = ?", id).stream().findFirst();
    }

    @Override
    public Optional<ConcursoVista> porCodigo(String codigo) {
        return cargar(CONCURSO + "WHERE codigo = ?", codigo).stream().findFirst();
    }

    @Override
    public Optional<ConcursoVista> bloquear(long id) {
        return cargar(CONCURSO + "WHERE id = ? FOR UPDATE", id).stream().findFirst();
    }

    @Override
    public List<ConcursoVista> todos() {
        return cargar(CONCURSO + """
                ORDER BY CASE estado WHEN 'PUBLICADO' THEN 0 WHEN 'CERRADO' THEN 1 WHEN 'BORRADOR' THEN 2
                  WHEN 'SORTEADO' THEN 3 ELSE 4 END, sorteo_en DESC, id DESC
                """);
    }

    @Override
    public List<Long> idsEn(EstadoConcurso estado) {
        return jdbc.queryForList("SELECT id FROM concurso WHERE estado = ? ORDER BY id", Long.class, estado.name());
    }

    private List<ConcursoVista> cargar(String sql, Object... args) {
        List<ConcursoVista> base = jdbc.query(sql, (rs, n) -> vista(rs, Conteo.VACIO, List.of()), args);
        if (base.isEmpty()) {
            return base;
        }
        Long[] ids = base.stream().map(ConcursoVista::id).toArray(Long[]::new);
        Map<Long, Conteo> conteos = conteos(ids);
        Map<Long, List<LugarVista>> lugares = lugares(ids);
        return base.stream().map(c -> new ConcursoVista(c.id(), c.codigo(), c.datos(), c.productoNombre(),
                c.productoPrecio(), c.estado(), c.publicadoEn(), c.ronda(), c.reglas(), c.huellaReglas(), c.cerradoEn(),
                c.rondaFinal(), c.totalBoletos(), c.huellaLista(), c.sorteadoEn(), c.numeroPublico(), c.firmaPublica(),
                conteos.getOrDefault(c.id(), Conteo.VACIO), lugares.getOrDefault(c.id(), List.of()))).toList();
    }

    private Map<Long, Conteo> conteos(Long[] ids) {
        Map<Long, Conteo> r = new HashMap<>();
        jdbc.query("""
                WITH por_participante AS (
                  SELECT m.concurso_id, p.id, (p.cliente_id IS NOT NULL) AS web, count(*) AS n
                  FROM %s AND m.concurso_id = ANY (?) GROUP BY m.concurso_id, p.id
                )
                SELECT c.id, coalesce(sum(t.n), 0) AS boletos, coalesce(sum(t.n) FILTER (WHERE t.web), 0) AS web,
                       count(t.id) AS participantes, coalesce(max(t.n), 0) AS mayor,
                       (SELECT huella FROM concurso_movimiento h WHERE h.concurso_id = c.id
                         ORDER BY secuencia DESC LIMIT 1) AS cabeza
                FROM concurso c LEFT JOIN por_participante t ON t.concurso_id = c.id
                WHERE c.id = ANY (?) GROUP BY c.id
                """.formatted(VIGENTES), rs -> {
                    int boletos = rs.getInt("boletos");
                    int web = rs.getInt("web");
                    r.put(rs.getLong("id"), new Conteo(boletos, web, boletos - web, rs.getInt("participantes"),
                            rs.getInt("mayor"), rs.getString("cabeza")));
                }, ids, ids);
        return r;
    }

    private Map<Long, List<LugarVista>> lugares(Long[] ids) {
        Map<Long, List<LugarVista>> r = new HashMap<>();
        jdbc.query("""
                SELECT r.concurso_id, r.puesto, r.tipo, r.boleto, p.codigo, r.puntaje
                FROM concurso_resultado r JOIN concurso_participante p ON p.id = r.participante_id
                WHERE r.concurso_id = ANY (?) ORDER BY r.concurso_id, r.puesto
                """, rs -> {
                    r.computeIfAbsent(rs.getLong("concurso_id"), k -> new ArrayList<>()).add(new LugarVista(
                            rs.getInt("puesto"), "GANADOR".equals(rs.getString("tipo")), rs.getInt("boleto"),
                            rs.getString("codigo"), rs.getString("puntaje")));
                }, (Object) ids);
        return r;
    }

    // ---------- boletos ----------

    @Override
    public Cabeza cabeza(long concursoId, String huellaReglas) {
        return jdbc.query("""
                SELECT secuencia, huella FROM concurso_movimiento WHERE concurso_id = ? ORDER BY secuencia DESC LIMIT 1
                """, (rs, n) -> new Cabeza(rs.getInt("secuencia"), rs.getString("huella")), concursoId)
                .stream().findFirst().orElse(new Cabeza(0, huellaReglas));
    }

    @Override
    public int ultimoBoleto(long concursoId) {
        return jdbc.queryForObject("SELECT coalesce(max(boleto), 0) FROM concurso_movimiento WHERE concurso_id = ?",
                Integer.class, concursoId);
    }

    @Override
    public Map<Long, List<BoletoItem>> porItem(long concursoId) {
        Map<Long, List<BoletoItem>> r = new HashMap<>();
        jdbc.query("""
                SELECT m.pedido_item_id, m.boleto, m.unidad, p.id, p.codigo, EXISTS (
                  SELECT 1 FROM concurso_movimiento a WHERE a.concurso_id = m.concurso_id AND a.boleto = m.boleto
                    AND a.tipo = 'ANULACION') AS anulado
                FROM concurso_movimiento m JOIN concurso_participante p ON p.id = m.participante_id
                WHERE m.concurso_id = ? AND m.tipo = 'EMISION'
                """, rs -> {
                    r.computeIfAbsent(rs.getLong("pedido_item_id"), k -> new ArrayList<>()).add(new BoletoItem(
                            rs.getInt("boleto"), rs.getInt("unidad"),
                            new Participante(rs.getLong("id"), rs.getString("codigo")), rs.getBoolean("anulado")));
                }, concursoId);
        return r;
    }

    @Override
    public void agregar(long concursoId, List<Eslabon> eslabones) {
        jdbc.batchUpdate("""
                INSERT INTO concurso_movimiento (concurso_id, secuencia, tipo, boleto, participante_id, pedido_item_id,
                  unidad, momento_ms, huella_anterior, huella)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, eslabones, LOTE, (ps, e) -> {
                    Nuevo d = e.dato();
                    ps.setLong(1, concursoId);
                    ps.setInt(2, e.secuencia());
                    ps.setString(3, d.tipo().name());
                    ps.setInt(4, d.boleto());
                    ps.setLong(5, d.participanteId());
                    ps.setLong(6, d.pedidoItemId());
                    ps.setInt(7, d.unidad());
                    ps.setLong(8, e.momentoMs());
                    ps.setString(9, e.anterior());
                    ps.setString(10, e.huella());
                });
    }

    /** Se llama con el concurso bloqueado: no hay dos altas a la vez. */
    @Override
    public Participante participante(long concursoId, Long clienteId, Long pedidoId, Instant ahora) {
        Optional<Participante> existente = jdbc.query("""
                SELECT id, codigo FROM concurso_participante
                WHERE concurso_id = ? AND (cliente_id = ?::bigint OR pedido_id = ?::bigint)
                """, (rs, n) -> new Participante(rs.getLong("id"), rs.getString("codigo")), concursoId, clienteId, pedidoId)
                .stream().findFirst();
        if (existente.isPresent()) {
            return existente.get();
        }
        while (true) {
            String codigo = codigoPublico();
            List<Long> id = jdbc.queryForList("""
                    INSERT INTO concurso_participante (concurso_id, codigo, cliente_id, pedido_id, creado_en)
                    VALUES (?, ?, ?, ?, ?) ON CONFLICT (concurso_id, codigo) DO NOTHING RETURNING id
                    """, Long.class, concursoId, codigo, clienteId, pedidoId, ts(ahora));
            if (!id.isEmpty()) {
                return new Participante(id.getFirst(), codigo);
            }
        }
    }

    /** Al azar: no revela quién es ni en qué orden compró. No interviene en el sorteo. */
    private static String codigoPublico() {
        StringBuilder s = new StringBuilder("P-");
        ALEATORIO.ints(6, 0, ALFABETO.length()).forEach(i -> s.append(ALFABETO.charAt(i)));
        return s.toString();
    }

    @Override
    public List<Boleto> vigentes(long concursoId) {
        return jdbc.query("SELECT m.boleto, p.codigo FROM " + VIGENTES + " AND m.concurso_id = ? ORDER BY m.boleto",
                (rs, n) -> new Boleto(rs.getInt("boleto"), rs.getString("codigo")), concursoId);
    }

    @Override
    public List<Eslabon> registro(long concursoId) {
        return jdbc.query("""
                SELECT m.*, p.codigo FROM concurso_movimiento m JOIN concurso_participante p ON p.id = m.participante_id
                WHERE m.concurso_id = ? ORDER BY m.secuencia
                """, (rs, n) -> new Eslabon(rs.getInt("secuencia"), new Nuevo(Tipo.valueOf(rs.getString("tipo")),
                        rs.getInt("boleto"), rs.getLong("participante_id"), rs.getString("codigo"),
                        rs.getLong("pedido_item_id"), rs.getInt("unidad")), rs.getLong("momento_ms"),
                        rs.getString("huella_anterior"), rs.getString("huella")), concursoId);
    }

    @Override
    public void cerrar(long id, long rondaFinal, int total, String huellaLista, Instant ahora) {
        jdbc.update("""
                UPDATE concurso SET estado = 'CERRADO', cerrado_en = ?, ronda_final = ?, total_boletos = ?,
                  huella_lista = ?, actualizado_en = ? WHERE id = ?
                """, ts(ahora), rondaFinal, total, huellaLista, ts(ahora), id);
    }

    @Override
    public void guardarResultado(long id, List<Lugar> lugares, String numero, String firma, Instant ahora) {
        for (Lugar l : lugares) {
            jdbc.update("""
                    INSERT INTO concurso_resultado (concurso_id, puesto, tipo, boleto, participante_id, puntaje)
                    SELECT ?, ?, ?, ?, id, ? FROM concurso_participante WHERE concurso_id = ? AND codigo = ?
                    """, id, l.puesto(), l.ganador() ? "GANADOR" : "SUPLENTE", l.boleto().numero(), l.puntaje(), id,
                    l.boleto().participante());
        }
        jdbc.update("""
                UPDATE concurso SET estado = 'SORTEADO', sorteado_en = ?, numero_publico = ?, firma_publica = ?,
                  actualizado_en = ? WHERE id = ?
                """, ts(ahora), numero, firma, ts(ahora), id);
    }

    // ---------- personas ----------

    @Override
    public List<BoletosDe> deCliente(long clienteId) {
        return boletosDe(BOLETOS_DE_CLIENTE, clienteId);
    }

    @Override
    public List<BoletosDe> dePedido(long pedidoId) {
        return boletosDe(BOLETOS_DE_PEDIDO, pedidoId);
    }

    private List<BoletosDe> boletosDe(String sql, long valor) {
        Map<Long, BoletosDe> r = new LinkedHashMap<>();
        jdbc.query(sql, rs -> {
            r.computeIfAbsent(rs.getLong("id"), k -> leerBoletosDe(rs)).boletos().add(rs.getInt("boleto"));
        }, valor);
        return List.copyOf(r.values());
    }

    private static BoletosDe leerBoletosDe(ResultSet rs) {
        try {
            return new BoletosDe(rs.getLong("concurso_id"), new Participante(rs.getLong("id"), rs.getString("codigo")),
                    new ArrayList<>(), rs.getBoolean("identificado"));
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void contacto(long participanteId, Contacto c, long vendedorId, Instant ahora) {
        jdbc.update("""
                INSERT INTO concurso_contacto (participante_id, nombre, correo, telefono, rut, registrado_por, creado_en)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, participanteId, c.nombre(), c.correo(), c.telefono(), c.rut(), vendedorId, ts(ahora));
    }

    @Override
    public Map<String, Dueno> duenos(long concursoId) {
        Map<String, Dueno> r = new HashMap<>();
        jdbc.query("""
                SELECT p.codigo, p.cliente_id, v.codigo AS venta, k.nombre, k.correo, k.telefono, k.rut
                FROM concurso_resultado r JOIN concurso_participante p ON p.id = r.participante_id
                LEFT JOIN pedido v ON v.id = p.pedido_id LEFT JOIN concurso_contacto k ON k.participante_id = p.id
                WHERE r.concurso_id = ?
                """, rs -> {
                    String nombre = rs.getString("nombre");
                    r.put(rs.getString("codigo"), new Dueno(rs.getObject("cliente_id", Long.class), rs.getString("venta"),
                            nombre == null ? null : new Contacto(nombre, rs.getString("correo"),
                                    rs.getString("telefono"), rs.getString("rut"))));
                }, concursoId);
        return r;
    }

    // ---------- mapeo ----------

    private static ConcursoVista vista(ResultSet rs, Conteo conteo, List<LugarVista> lugares) throws SQLException {
        DatosConcurso d = new DatosConcurso(rs.getString("titulo"), rs.getString("descripcion"), rs.getString("premio"),
                rs.getLong("premio_valor"), rs.getString("premio_imagen_url"), rs.getLong("producto_id"),
                rs.getString("bases"), rs.getInt("ganadores"), instante(rs, "inicia_en"), instante(rs, "cierra_en"),
                instante(rs, "sorteo_en"), Tematica.valueOf(rs.getString("tematica")));
        return new ConcursoVista(rs.getLong("id"), rs.getString("codigo"), d, rs.getString("producto_nombre"),
                rs.getLong("producto_precio"), EstadoConcurso.valueOf(rs.getString("estado")),
                instante(rs, "publicado_en"), rs.getObject("ronda", Long.class), rs.getString("reglas"),
                rs.getString("huella_reglas"), instante(rs, "cerrado_en"), rs.getObject("ronda_final", Long.class),
                rs.getObject("total_boletos", Integer.class), rs.getString("huella_lista"), instante(rs, "sorteado_en"),
                rs.getString("numero_publico"), rs.getString("firma_publica"), conteo, lugares);
    }

    private static OffsetDateTime ts(Instant i) {
        return i.atOffset(ZoneOffset.UTC);
    }

    private static Instant instante(ResultSet rs, String columna) throws SQLException {
        OffsetDateTime o = rs.getObject(columna, OffsetDateTime.class);
        return o == null ? null : o.toInstant();
    }
}

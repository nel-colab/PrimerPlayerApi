package cl.primerplayer.demo.application;

import java.nio.charset.StandardCharsets;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import cl.primerplayer.media.api.ArchivosUseCase;
import cl.primerplayer.shared.api.ModoDemo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Solo con {@code pp.demo.activo=true}: al arrancar con la base vacía, la llena con datos ficticios, imágenes grises
 * con su resolución recomendada y una cuenta de prueba por rol. Cada paso es idempotente: si la app se reinicia a
 * medias, el siguiente arranque completa lo que falte y nunca duplica.
 *
 * <p>Corre al final de los ApplicationRunner: las imágenes necesitan los buckets que crea S3Almacen al arrancar
 * (sin orden, en una instalación nueva fallaba la primera vez con "The specified bucket does not exist").
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
@ConditionalOnProperty(name = "pp.demo.activo", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
class DemoInicializador implements ApplicationRunner {

    /** Resoluciones recomendadas por lugar (las mismas que indica el panel al subir cada imagen). */
    static final int[] PRODUCTO = {800, 800};
    static final int[] BANNER = {1600, 500};
    static final int[] PANEL = {600, 800};
    static final int[] EVENTO = {1200, 600};

    private static final String DATASET = "demo/02-poblar-base.sql";

    private final JdbcTemplate jdbc;
    private final ArchivosUseCase archivos;
    private final ModoDemo demo;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Value("${pp.webpay.ambiente:integracion}")
    private String ambienteWebpay;

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if ("produccion".equalsIgnoreCase(ambienteWebpay)) {
            // Una demo nunca puede cobrar de verdad: las cuentas y contraseñas son públicas
            throw new IllegalStateException(
                    "pp.demo.activo=true exige Webpay en integración (PP_WEBPAY_AMBIENTE=integracion), no produccion");
        }
        log.warn("MODO DEMO activo: la tienda muestra datos ficticios (pp.demo.activo=true)");
        poblarSiEstaVacia();
        cuentasDePrueba();
        imagenesGrises();
    }

    void poblarSiEstaVacia() throws Exception {
        Integer productos = jdbc.queryForObject("SELECT count(*) FROM producto", Integer.class);
        if (productos != null && productos > 0) {
            return;
        }
        String script = StreamUtils.copyToString(new ClassPathResource(DATASET).getInputStream(),
                StandardCharsets.UTF_8);
        String sql = DatasetDemo.paraJdbc(script);
        long inicio = System.nanoTime();
        jdbc.execute((ConnectionCallback<Void>) con -> {
            try (Statement st = con.createStatement()) {
                st.execute(sql);   // el script es una sola transacción (BEGIN ... COMMIT)
            }
            return null;
        });
        log.info("Demo: datos ficticios cargados en {} ms", (System.nanoTime() - inicio) / 1_000_000);
    }

    /**
     * Las cuentas del dataset pasan al dominio de la demo ({@code admin@demo.local}...), todas con la contraseña
     * pública de la demo, y se agrega la del diseñador. El cliente de mostrador no se toca: la app lo busca por correo.
     */
    void cuentasDePrueba() {
        String hash = new BCryptPasswordEncoder(12).encode(demo.password());
        String dominio = demo.dominioCorreos();
        jdbc.update("""
                UPDATE usuario SET email = regexp_replace(email, '@(demo\\.)?primerplayer\\.cl$', '@' || ?)
                WHERE email ~ '@(demo\\.)?primerplayer\\.cl$' AND email <> 'mostrador@primerplayer.cl'""", dominio);
        jdbc.update("""
                INSERT INTO usuario (email, nombre, password_hash, rol, activo, email_verificado_en)
                VALUES (?, 'Diseñador Demo', ?, 'DISENADOR', TRUE, now())
                ON CONFLICT (email) DO NOTHING""", "disenador@" + dominio, hash);
        jdbc.update("UPDATE usuario SET password_hash = ? WHERE password_hash IS NOT NULL AND email LIKE ?",
                hash, "%@" + dominio);
    }

    /** Reemplaza cada imagen por una gris con su medida (una por tamaño, compartida) y crea banners de ejemplo. */
    void imagenesGrises() {
        boolean faltanProductos = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM producto_imagen WHERE url_externa IS NOT NULL)", Boolean.class));
        boolean faltanEventos = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM evento WHERE imagen_archivo_id IS NULL)", Boolean.class));
        boolean faltanPaneles = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM panel_inicio WHERE imagen_archivo_id IS NULL)", Boolean.class));
        Integer banners = jdbc.queryForObject("SELECT count(*) FROM banner", Integer.class);
        if (!faltanProductos && !faltanEventos && !faltanPaneles && banners != null && banners > 0) {
            return;
        }
        long admin = jdbc.queryForObject("SELECT id FROM usuario WHERE email = ?", Long.class,
                "admin@" + demo.dominioCorreos());

        if (faltanProductos) {
            UUID gris = subir(PRODUCTO, admin);
            jdbc.update("UPDATE producto_imagen SET archivo_id = ?, url_externa = NULL WHERE url_externa IS NOT NULL",
                    gris);
            jdbc.update("UPDATE producto_variante SET imagen_url = NULL WHERE imagen_url IS NOT NULL");
        }
        if (faltanEventos) {
            jdbc.update("UPDATE evento SET imagen_archivo_id = ?, imagen_url = NULL WHERE imagen_archivo_id IS NULL",
                    subir(EVENTO, admin));
        }
        if (faltanPaneles) {
            jdbc.update("UPDATE panel_inicio SET imagen_archivo_id = ? WHERE imagen_archivo_id IS NULL",
                    subir(PANEL, admin));
        }
        if (banners == null || banners == 0) {
            UUID gris = subir(BANNER, admin);
            Instant ahora = clock.instant();
            List<String[]> ejemplos = List.of(
                    new String[] {"Banner de ejemplo · 1600 × 500", "/catalogo"},
                    new String[] {"Promoción de ejemplo · 1600 × 500", "/ofertas"},
                    new String[] {"Evento de ejemplo · 1600 × 500", "/eventos"});
            for (int i = 0; i < ejemplos.size(); i++) {
                jdbc.update("""
                        INSERT INTO banner (titulo, imagen_archivo_id, url, inicio, termino, orden)
                        VALUES (?, ?, ?, ?, ?, ?)""", ejemplos.get(i)[0], gris, ejemplos.get(i)[1],
                        java.sql.Timestamp.from(ahora.minus(1, ChronoUnit.DAYS)),
                        java.sql.Timestamp.from(ahora.plus(3650, ChronoUnit.DAYS)), (i + 1) * 10);
            }
        }
        log.info("Demo: imágenes grises listas (productos {}x{}, banners {}x{}, paneles {}x{}, eventos {}x{})",
                PRODUCTO[0], PRODUCTO[1], BANNER[0], BANNER[1], PANEL[0], PANEL[1], EVENTO[0], EVENTO[1]);
    }

    private UUID subir(int[] medida, long usuarioId) {
        return archivos.subirImagen(ImagenGris.png(medida[0], medida[1]), usuarioId).id();
    }
}

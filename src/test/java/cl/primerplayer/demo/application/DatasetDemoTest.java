package cl.primerplayer.demo.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

/** El dataset de scripts/db queda ejecutable por JDBC: sin comandos de psql ni restricción por nombre de base. */
class DatasetDemoTest {

    @Test
    void quitaLoPropioDePsqlYConservaLaTransaccion() throws Exception {
        String original = StreamUtils.copyToString(
                new ClassPathResource("demo/02-poblar-base.sql").getInputStream(), StandardCharsets.UTF_8);
        String sql = DatasetDemo.paraJdbc(original);

        assertThat(original).contains("\\if :{?escala}").contains(":'escala'").contains("current_database() NOT IN");
        assertThat(sql.lines()).noneMatch(l -> l.stripLeading().startsWith("\\"));
        assertThat(sql).doesNotContain(":'escala'").doesNotContain(":'clave'").doesNotContain("current_database() NOT IN")
                .contains("set_config('demo.escala', '1', false)")
                .contains("BEGIN;");
        assertThat(sql.strip()).endsWith("COMMIT;");
        // Lo demás queda intacto (la precondición de base vacía sigue protegiendo)
        assertThat(sql).contains("La base no está vacía");
    }
}

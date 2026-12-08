package cl.primerplayer.shared.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import jakarta.validation.Validation;
import jakarta.validation.Validator;

class MarcaTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private static Marca conColor(String color) {
        Marca d = Marca.porDefecto();
        return new Marca(d.nombre(), d.eslogan(), d.direccion(), d.ciudad(), d.region(), d.dominio(), d.whatsappUrl(),
                d.instagramUrl(), d.tiktokUrl(), color, d.colorAcento(), d.logoUrl(), d.logoLetrasUrl(), d.logoCorreo(),
                d.logoLetrasCorreo());
    }

    @Test
    void porDefecto_esPrimerPlayerYEsValida() {
        Marca m = Marca.porDefecto();
        assertThat(m.nombre()).isEqualTo("Primer Player");
        assertThat(m.direccion()).isEqualTo("Av. Portales Ote. 1126, San Bernardo");
        assertThat(validator.validate(m)).isEmpty();
    }

    @Test
    void colores_soloHexDeSeisDigitos_porqueVanEnEstilosEnLinea() {
        assertThat(validator.validate(conColor("#1A2b3C"))).isEmpty();
        assertThat(validator.validate(conColor("red"))).isNotEmpty();
        assertThat(validator.validate(conColor("#fff"))).isNotEmpty();
        assertThat(validator.validate(conColor("#000000; background:url(x)"))).isNotEmpty();
    }

    @Test
    void valoresVacios_usanElPorDefecto_salvoRedesQueSignificanNoMostrar() {
        // Así llegan desde docker compose las variables definidas pero sin valor (PP_MARCA_NOMBRE=)
        Marca m = new Marca("", " ", "", "", "", "", "", "", "", "", "", "", "", "", "");
        assertThat(m.nombre()).isEqualTo("Primer Player");
        assertThat(m.colorPrimario()).isEqualTo("#7b1fe0");
        assertThat(m.logoCorreo()).isEqualTo("classpath:correo/logo-pp.png");
        assertThat(m.instagramUrl()).isEmpty();
        assertThat(validator.validate(m)).isEmpty();
    }

    @Test
    void modoDemo_correoPorRol() {
        ModoDemo demo = new ModoDemo(true, "x", "demo.test");
        assertThat(demo.correo(Rol.ADMIN)).isEqualTo("admin@demo.test");
        assertThat(demo.correo(Rol.DISENADOR)).isEqualTo("disenador@demo.test");
        assertThat(demo.correo(Rol.CLIENTE)).isEqualTo("cliente@demo.test");
    }
}

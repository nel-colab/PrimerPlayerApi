package cl.primerplayer.shared.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class RolTest {

    @Test
    void normalizar_sinRolesEsCliente_yConRolesDeTiendaSobraCliente() {
        assertThat(Rol.normalizar(null)).containsExactly(Rol.CLIENTE);
        assertThat(Rol.normalizar(List.of())).containsExactly(Rol.CLIENTE);
        assertThat(Rol.normalizar(List.of(Rol.CLIENTE, Rol.DISENADOR))).containsExactly(Rol.DISENADOR);
        assertThat(Rol.normalizar(List.of(Rol.VENDEDOR, Rol.DISENADOR)))
                .containsExactlyInAnyOrder(Rol.VENDEDOR, Rol.DISENADOR);
    }

    @Test
    void principal_esElDeMayorJerarquia() {
        assertThat(Rol.principal(null)).isEqualTo(Rol.CLIENTE);
        assertThat(Rol.principal(Set.of())).isEqualTo(Rol.CLIENTE);
        assertThat(Rol.principal(Set.of(Rol.DISENADOR, Rol.VENDEDOR))).isEqualTo(Rol.VENDEDOR);
        assertThat(Rol.principal(Set.of(Rol.DISENADOR, Rol.ADMIN))).isEqualTo(Rol.ADMIN);
    }

    @Test
    void deFrontend_aceptaDisenador() {
        assertThat(Rol.deFrontend("disenador")).isEqualTo(Rol.DISENADOR);
        assertThat(Rol.deFrontend("DISENADOR")).isEqualTo(Rol.DISENADOR);
        assertThatThrownBy(() -> Rol.deFrontend("jefe")).isInstanceOf(ValidacionException.class);
    }

    @Test
    void usuarioActual_tieneVariosRoles() {
        UsuarioActual u = new UsuarioActual(1, "a@b.cl", Set.of(Rol.VENDEDOR, Rol.DISENADOR));
        assertThat(u.rol()).isEqualTo(Rol.VENDEDOR);
        assertThat(u.tiene(Rol.DISENADOR)).isTrue();
        assertThat(u.tiene(Rol.ADMIN)).isFalse();
        assertThat(new UsuarioActual(2, "c@d.cl", Rol.ADMIN).roles()).containsExactly(Rol.ADMIN);
    }

    @Test
    void revision_requiereAprobacionSoloParaElDisenador() {
        assertThat(Revision.requiereAprobacion(null, false)).isFalse();
        assertThat(Revision.requiereAprobacion(new UsuarioActual(1, "x", Rol.DISENADOR), false)).isTrue();
        assertThat(Revision.requiereAprobacion(new UsuarioActual(1, "x", Rol.ADMIN), false)).isFalse();
        UsuarioActual vendDis = new UsuarioActual(1, "x", Set.of(Rol.VENDEDOR, Rol.DISENADOR));
        assertThat(Revision.requiereAprobacion(vendDis, true)).isFalse();
        assertThat(Revision.requiereAprobacion(vendDis, false)).isTrue();
        assertThatThrownBy(() -> Revision.motivo(null)).isInstanceOf(ValidacionException.class);
        assertThatThrownBy(() -> Revision.motivo("x".repeat(501))).isInstanceOf(ValidacionException.class);
        assertThat(Revision.motivo("  ok ")).isEqualTo("ok");
    }
}

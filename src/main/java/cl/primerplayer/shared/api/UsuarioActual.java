package cl.primerplayer.shared.api;

import java.util.Set;

/** Principal autenticado (sale del JWT). Úsalo con {@code @AuthenticationPrincipal}. */
public record UsuarioActual(long id, String email, Set<Rol> roles) {

    public UsuarioActual {
        roles = Rol.normalizar(roles);
    }

    public UsuarioActual(long id, String email, Rol rol) {
        this(id, email, Set.of(rol));
    }

    /** Rol principal (el de mayor jerarquía). */
    public Rol rol() {
        return Rol.principal(roles);
    }

    public boolean tiene(Rol rol) {
        return roles.contains(rol);
    }
}

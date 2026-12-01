package cl.primerplayer.identidad.api;

import java.util.Set;

import cl.primerplayer.shared.api.Rol;

/** @param rol rol principal (el de mayor jerarquía entre {@code roles}) */
public record UsuarioResumen(long id, String email, String nombre, Rol rol, String telefono, String rut, Set<Rol> roles) {

    public UsuarioResumen {
        roles = roles == null || roles.isEmpty() ? Set.of(rol) : Rol.normalizar(roles);
    }

    public UsuarioResumen(long id, String email, String nombre, Rol rol, String telefono, String rut) {
        this(id, email, nombre, rol, telefono, rut, Set.of(rol));
    }

    public UsuarioResumen(long id, String email, String nombre, Rol rol) {
        this(id, email, nombre, rol, null, null);
    }
}

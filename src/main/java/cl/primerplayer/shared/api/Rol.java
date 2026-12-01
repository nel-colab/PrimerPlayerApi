package cl.primerplayer.shared.api;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/**
 * Rol del usuario. {@link #frontend()} es el nombre que usa el frontend Angular. Un usuario puede tener varios roles
 * (p. ej. VENDEDOR y DISENADOR); el orden de declaración va del menor al mayor y define el rol principal.
 */
public enum Rol {
    CLIENTE("usuario"),
    DISENADOR("disenador"),
    VENDEDOR("vendedor"),
    ADMIN("admin");

    private final String frontend;

    Rol(String frontend) { this.frontend = frontend; }

    public String frontend() { return frontend; }

    /** Acepta el nombre del frontend ({@code usuario}, {@code vendedor}, {@code disenador}, {@code admin}) o el de la base. */
    public static Rol deFrontend(String valor) {
        for (Rol r : values()) {
            if (r.frontend.equalsIgnoreCase(valor) || r.name().equalsIgnoreCase(valor)) {
                return r;
            }
        }
        throw new ValidacionException("rol", "Use usuario, vendedor, disenador o admin.");
    }

    /**
     * Conjunto de roles válido: sin roles = CLIENTE; con algún rol de la tienda, CLIENTE sobra (cualquier cuenta
     * puede comprar).
     */
    public static Set<Rol> normalizar(Collection<Rol> roles) {
        EnumSet<Rol> r = roles == null || roles.isEmpty() ? EnumSet.noneOf(Rol.class) : EnumSet.copyOf(roles);
        if (r.size() > 1) {
            r.remove(CLIENTE);
        }
        if (r.isEmpty()) {
            r.add(CLIENTE);
        }
        return Set.copyOf(r);
    }

    /** El rol de mayor jerarquía (ADMIN &gt; VENDEDOR &gt; DISENADOR &gt; CLIENTE). */
    public static Rol principal(Collection<Rol> roles) {
        return roles == null || roles.isEmpty() ? CLIENTE : EnumSet.copyOf(roles).stream().reduce((a, b) -> b).orElseThrow();
    }
}

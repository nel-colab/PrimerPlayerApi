package cl.primerplayer.identidad.infrastructure.persistence;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

import cl.primerplayer.shared.api.Rol;

/** Conversión de la columna {@code usuario.roles} ({@code varchar(10)[]}). */
final class RolesSql {

    private RolesSql() {}

    static String[] nombres(Collection<Rol> roles) {
        return Rol.normalizar(roles).stream().sorted().map(Rol::name).toArray(String[]::new);
    }

    /** @param respaldo rol principal, por si la fila aún no tiene {@code roles} */
    static Set<Rol> de(String[] nombres, Rol respaldo) {
        if (nombres == null || nombres.length == 0) {
            return Set.of(respaldo);
        }
        return Arrays.stream(nombres).map(Rol::valueOf).collect(Collectors.toUnmodifiableSet());
    }

    static Set<Rol> de(ResultSet rs) throws SQLException {
        Array a = rs.getArray("roles");
        String[] nombres = a == null ? null : (String[]) a.getArray();
        return de(nombres, Rol.valueOf(rs.getString("rol")));
    }
}

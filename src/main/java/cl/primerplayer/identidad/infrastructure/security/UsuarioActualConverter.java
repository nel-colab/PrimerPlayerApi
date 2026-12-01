package cl.primerplayer.identidad.infrastructure.security;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import cl.primerplayer.shared.api.Rol;
import cl.primerplayer.shared.api.UsuarioActual;

/**
 * Convierte el JWT validado en una autenticación cuyo principal es {@link UsuarioActual}, con una autoridad
 * {@code ROLE_*} por cada rol. Un token emitido antes de los roles múltiples solo trae {@code rol}.
 */
class UsuarioActualConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        List<String> nombres = jwt.getClaimAsStringList(JwtEmisorTokenAcceso.CLAIM_ROLES);
        Set<Rol> roles = nombres == null || nombres.isEmpty()
                ? Set.of(Rol.valueOf(jwt.getClaimAsString(JwtEmisorTokenAcceso.CLAIM_ROL)))
                : nombres.stream().map(Rol::valueOf).collect(Collectors.toSet());
        UsuarioActual usuario = new UsuarioActual(Long.parseLong(jwt.getSubject()),
                jwt.getClaimAsString(JwtEmisorTokenAcceso.CLAIM_EMAIL), roles);
        return new UsernamePasswordAuthenticationToken(usuario, jwt,
                usuario.roles().stream().sorted().map(r -> new SimpleGrantedAuthority("ROLE_" + r.name())).toList());
    }
}

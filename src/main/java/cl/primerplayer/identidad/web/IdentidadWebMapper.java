package cl.primerplayer.identidad.web;

import java.util.Collection;
import java.util.List;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

import cl.primerplayer.identidad.api.IniciarSesionUseCase.SesionIniciada;
import cl.primerplayer.identidad.api.RegistrarUsuarioUseCase.RegistrarUsuarioCommand;
import cl.primerplayer.shared.api.Rol;
import cl.primerplayer.identidad.api.UsuarioResumen;
import cl.primerplayer.identidad.web.dto.LoginResponse;
import cl.primerplayer.identidad.web.dto.RegistroRequest;
import cl.primerplayer.identidad.web.dto.UsuarioResponse;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
interface IdentidadWebMapper {

    RegistrarUsuarioCommand toCommand(RegistroRequest request);

    default UsuarioResponse toResponse(UsuarioResumen usuario) {
        return usuario == null ? null
                : new UsuarioResponse(usuario.email(), usuario.nombre(), usuario.rol().frontend(), rolesFrontend(usuario.roles()));
    }

    @Mapping(target = "user", source = "usuario")
    LoginResponse toResponse(SesionIniciada sesion);

    /** Roles en el formato del frontend, del de mayor jerarquía al menor. */
    static List<String> rolesFrontend(Collection<Rol> roles) {
        return Rol.normalizar(roles).stream().sorted((a, b) -> b.compareTo(a)).map(Rol::frontend).toList();
    }
}

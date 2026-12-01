package cl.primerplayer.identidad.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Forma que espera el frontend: {@code role} en minúscula ({@code usuario}, {@code vendedor}, {@code disenador},
 * {@code admin}) es el rol principal; {@code roles} trae todos los de la cuenta.
 */
public record UsuarioResponse(
        String email,
        String name,
        @Schema(allowableValues = {"usuario", "vendedor", "disenador", "admin"}) String role,
        @Schema(description = "Todos los roles de la cuenta", example = "[\"vendedor\", \"disenador\"]") List<String> roles) {
}

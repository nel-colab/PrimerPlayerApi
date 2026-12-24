package cl.primerplayer.concursos.web;

import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import cl.primerplayer.concursos.api.ConsultarConcursosUseCase;
import cl.primerplayer.concursos.web.dto.ConcursoDtos.ConcursoResponse;
import cl.primerplayer.concursos.web.dto.ConcursoDtos.MisBoletosResponse;
import cl.primerplayer.shared.api.UsuarioActual;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@Tag(name = "Concursos")
class ConcursosController {

    private static final String TEXTO = MediaType.TEXT_PLAIN_VALUE + ";charset=UTF-8";

    private final ConsultarConcursosUseCase concursos;

    @GetMapping("/api/v1/concursos")
    @Operation(summary = "Concursos publicados, cerrados y sorteados")
    List<ConcursoResponse> publicos() {
        return concursos.publicos().stream().map(ConcursoResponse::de).toList();
    }

    @GetMapping("/api/v1/concursos/{codigo}")
    @Operation(summary = "Un concurso con sus reglas, su prueba y su resultado")
    ConcursoResponse uno(@PathVariable String codigo) {
        return ConcursoResponse.de(concursos.publico(codigo));
    }

    @GetMapping(value = "/api/v1/concursos/{codigo}/boletos", produces = TEXTO)
    @Operation(summary = "Lista de boletos",
            description = "boleto;participante por línea. Desde el cierre, su SHA-256 es huellaLista.")
    String boletos(@PathVariable String codigo) {
        return concursos.lista(codigo);
    }

    @GetMapping(value = "/api/v1/concursos/{codigo}/registro", produces = TEXTO)
    @Operation(summary = "Registro encadenado de boletos",
            description = "secuencia;tipo;boleto;participante;momentoMs;huella. huella = SHA-256(anterior|concurso|"
                    + "secuencia|tipo|boleto|participante|momentoMs); la primera anterior es huellaReglas.")
    String registro(@PathVariable String codigo) {
        return concursos.registro(codigo);
    }

    @GetMapping("/api/v1/me/concursos")
    @PreAuthorize("isAuthenticated()")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Mis boletos por concurso")
    List<MisBoletosResponse> mios(@AuthenticationPrincipal UsuarioActual usuario) {
        return concursos.deCliente(usuario.id()).stream().map(MisBoletosResponse::de).toList();
    }
}

package cl.primerplayer.concursos.application;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Component;

import cl.primerplayer.concursos.api.AdministrarConcursosUseCase.Contacto;
import cl.primerplayer.concursos.application.port.out.ConcursoRepositorio;
import cl.primerplayer.concursos.application.port.out.ConcursoRepositorio.Dueno;
import cl.primerplayer.identidad.api.ConsultarUsuarioUseCase;
import cl.primerplayer.identidad.api.UsuarioResumen;
import lombok.RequiredArgsConstructor;

/** Quién está detrás de cada código de participante con un lugar en el resultado. */
@Component
@RequiredArgsConstructor
class Contactos {

    private final ConcursoRepositorio concursos;
    private final ConsultarUsuarioUseCase usuarios;

    /** Por código público. Las ventas de mostrador sin identificar no aparecen. */
    Map<String, Contacto> de(long concursoId) {
        Map<String, Dueno> duenos = concursos.duenos(concursoId);
        Map<Long, UsuarioResumen> clientes = usuarios.buscarPorIds(
                duenos.values().stream().map(Dueno::clienteId).filter(Objects::nonNull).toList());
        Map<String, Contacto> r = new HashMap<>();
        duenos.forEach((codigo, d) -> {
            UsuarioResumen u = d.clienteId() == null ? null : clientes.get(d.clienteId());
            Contacto c = u == null ? d.contacto() : new Contacto(u.nombre(), u.email(), u.telefono(), u.rut());
            if (c != null) {
                r.put(codigo, c);
            }
        });
        return r;
    }
}

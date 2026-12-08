package cl.primerplayer.identidad.infrastructure;

import java.time.Clock;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.identidad.application.port.out.HasherPassword;
import cl.primerplayer.identidad.application.port.out.UsuarioRepositorio;
import cl.primerplayer.identidad.domain.Usuario;
import cl.primerplayer.shared.api.Rol;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Primer administrador de una tienda nueva (instalación desde la plantilla): con {@code pp.admin-inicial.email} y
 * {@code pp.admin-inicial.password} definidos, lo crea al arrancar <b>solo si no existe ningún ADMIN activo</b>.
 * Así el instalador deja la tienda lista sin promover cuentas a mano con SQL. Si ya hay un administrador, no hace
 * nada (cambiar estas variables después no crea ni modifica cuentas). La contraseña nunca va al log.
 */
@Component
@ConditionalOnExpression("'${pp.admin-inicial.email:}' != '' and '${pp.admin-inicial.password:}' != ''")
@RequiredArgsConstructor
@Slf4j
class AdminInicial implements ApplicationRunner {

    private final UsuarioRepositorio usuarios;
    private final HasherPassword hasher;
    private final Clock clock;

    @Value("${pp.admin-inicial.email}")
    private String email;

    @Value("${pp.admin-inicial.password}")
    private String password;

    @Value("${pp.admin-inicial.nombre:Administrador}")
    private String nombre;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!usuarios.administradoresActivos(clock.instant()).isEmpty()) {
            return;
        }
        String correo = Usuario.normalizarEmail(email);
        if (usuarios.existeEmail(correo)) {
            log.warn("pp.admin-inicial: {} ya existe y no es administrador; no se modifica", correo);
            return;
        }
        if (password.length() < 10) {
            throw new IllegalStateException("pp.admin-inicial.password debe tener al menos 10 caracteres");
        }
        usuarios.guardarNuevo(Usuario.crearVerificado(nombre, correo, hasher.hashear(password), Rol.ADMIN,
                clock.instant()));
        log.info("Administrador inicial creado: {}", correo);
    }
}

package cl.primerplayer.shared.api;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Modo demostración ({@code pp.demo.*}): la tienda arranca con datos ficticios, imágenes grises con su resolución
 * recomendada y una cuenta de prueba por cada rol, para mostrarla a posibles clientes. Nunca con datos reales.
 *
 * @param activo   enciende el modo demo
 * @param password contraseña de todas las cuentas de prueba (se muestra en el sitio: es pública a propósito)
 * @param dominioCorreos dominio de los correos de las cuentas de prueba ({@code admin@<dominio>})
 */
@ConfigurationProperties("pp.demo")
public record ModoDemo(
        @DefaultValue("false") boolean activo,
        @DefaultValue("Demo2026!") String password,
        @DefaultValue("demo.local") String dominioCorreos) {

    /** Correo de la cuenta de prueba de un rol: {@code admin@demo.local}, {@code vendedor@demo.local}... */
    public String correo(Rol rol) {
        return switch (rol) {
            case ADMIN -> "admin";
            case VENDEDOR -> "vendedor";
            case DISENADOR -> "disenador";
            case CLIENTE -> "cliente";
        } + "@" + dominioCorreos;
    }
}

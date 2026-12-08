package cl.primerplayer.notificaciones.infrastructure;

import java.util.Locale;

import org.springframework.stereotype.Component;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

import cl.primerplayer.notificaciones.application.MensajeCorreo;
import cl.primerplayer.shared.api.Marca;
import lombok.RequiredArgsConstructor;

/**
 * HTML de un correo con la plantilla única {@code templates/correo/mensaje.html} (Thymeleaf escapa todo el texto).
 * Variables: {@code m} (el mensaje) y {@code marca} (nombre, ciudad, eslogan y color de acento de la tienda).
 */
@Component
@RequiredArgsConstructor
public class RenderizadorCorreo {

    static final String PLANTILLA = "correo/mensaje";
    /** Content-ID de los logos incrustados ({@code <img src="cid:...">} en la plantilla). */
    static final String CID_LOGO = "logo-pp";
    static final String CID_LETRAS = "logo-letras";

    private final ITemplateEngine plantillas;
    private final Marca marca;

    public String html(MensajeCorreo mensaje) {
        Context ctx = new Context(Locale.of("es", "CL"));
        ctx.setVariable("m", mensaje);
        ctx.setVariable("marca", marca);
        return plantillas.process(PLANTILLA, ctx);
    }
}

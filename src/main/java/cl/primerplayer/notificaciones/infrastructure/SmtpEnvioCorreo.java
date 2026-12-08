package cl.primerplayer.notificaciones.infrastructure;

import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import cl.primerplayer.notificaciones.application.MensajeCorreo;
import cl.primerplayer.notificaciones.application.port.out.EnvioCorreo;
import cl.primerplayer.shared.api.Marca;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;

/**
 * Envío por SMTP ({@code spring.mail.*}; Mailpit en local: http://localhost:8025). Cada correo es
 * multipart/alternative (texto plano + HTML con la marca) con los dos logos incrustados como imágenes inline
 * ({@code cid:}): no se cargan desde ninguna URL ni son enlaces. Si no hay servidor configurado, solo deja un aviso
 * en el log (sin el contenido: puede traer códigos de verificación).
 *
 * <p>Los logos salen de {@code pp.marca.logo-correo} y {@code pp.marca.logo-letras-correo} (por defecto, los de
 * Primer Player en el classpath), así cada tienda que use la plantilla firma con su propia marca.
 */
@Component
@Slf4j
class SmtpEnvioCorreo implements EnvioCorreo {

    private final ObjectProvider<JavaMailSender> mailSender;
    private final RenderizadorCorreo renderizador;
    private final Marca marca;
    private final String remitente;
    private final Resource logo;
    private final Resource letras;

    SmtpEnvioCorreo(ObjectProvider<JavaMailSender> mailSender, RenderizadorCorreo renderizador, Marca marca,
                    ResourceLoader recursos,
                    @Value("${pp.notificaciones.remitente:Primer Player <no-responder@primerplayer.cl>}") String remitente) {
        this.mailSender = mailSender;
        this.renderizador = renderizador;
        this.marca = marca;
        this.remitente = remitente;
        this.logo = recursos.getResource(marca.logoCorreo());
        this.letras = recursos.getResource(marca.logoLetrasCorreo());
    }

    @Override
    public void enviar(String para, MensajeCorreo mensaje) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            log.warn("Sin servidor de correo configurado (spring.mail.host): no se envía «{}»", mensaje.asunto());
            return;
        }
        MimeMessage m = sender.createMimeMessage();
        try {
            // MULTIPART_MODE_MIXED_RELATED: alternativa texto/HTML + imágenes relacionadas con el HTML (inline)
            MimeMessageHelper h = new MimeMessageHelper(m, MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED,
                    StandardCharsets.UTF_8.name());
            h.setFrom(remitente);
            h.setTo(para);
            h.setSubject(mensaje.asuntoCompleto(marca));
            h.setText(mensaje.textoPlano(marca), renderizador.html(mensaje));
            // Los inline van después de setText (lo exige MimeMessageHelper)
            h.addInline(RenderizadorCorreo.CID_LOGO, logo, "image/png");
            h.addInline(RenderizadorCorreo.CID_LETRAS, letras, "image/png");
        } catch (MessagingException e) {
            throw new MailPreparationException("No se pudo armar el correo «" + mensaje.asunto() + "»", e);
        }
        sender.send(m);
    }
}

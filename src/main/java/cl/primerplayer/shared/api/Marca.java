package cl.primerplayer.shared.api;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Identidad de la tienda ({@code pp.marca.*}): lo que cambia de un cliente a otro cuando este proyecto se usa como
 * plantilla. Los valores por defecto son los de Primer Player, así que sin configurar nada la tienda se ve igual.
 *
 * <p>Se expone al frontend en {@code GET /api/v1/marca} y la usan los correos y los eventos.
 *
 * @param nombre             nombre comercial ("Primer Player")
 * @param eslogan            frase corta del rubro, para el pie de los correos
 * @param direccion          dirección de retiro y lugar por defecto de los eventos
 * @param ciudad             ciudad o comuna ("San Bernardo")
 * @param region             región, para el pie del sitio
 * @param dominio            dominio público sin protocolo ("primerplayer.cl")
 * @param whatsappUrl        enlace de WhatsApp (vacío = no se muestra)
 * @param instagramUrl       perfil de Instagram (vacío = no se muestra)
 * @param tiktokUrl          perfil de TikTok (vacío = no se muestra)
 * @param colorPrimario      color principal del sitio (#rrggbb)
 * @param colorAcento        color de acento (#rrggbb), también en los correos
 * @param logoUrl            logo (isotipo), ruta pública del frontend o URL https
 * @param logoLetrasUrl      logo con el nombre en letras
 * @param logoCorreo         recurso del isotipo incrustado en los correos ({@code classpath:} o {@code file:})
 * @param logoLetrasCorreo   recurso del logo en letras para los correos
 */
@ConfigurationProperties("pp.marca")
@Validated
public record Marca(
        @DefaultValue("Primer Player") @NotBlank String nombre,
        @DefaultValue("Cultura pop, TCG y videojuegos") String eslogan,
        @DefaultValue("Av. Portales Ote. 1126, San Bernardo") String direccion,
        @DefaultValue("San Bernardo") String ciudad,
        @DefaultValue("Región Metropolitana") String region,
        @DefaultValue("primerplayer.cl") String dominio,
        @DefaultValue("https://wa.me/?text=Hola%20Primer%20Player") String whatsappUrl,
        @DefaultValue("https://www.instagram.com/primerplayer.cl/") String instagramUrl,
        @DefaultValue("https://www.tiktok.com/@primerplayer.cl") String tiktokUrl,
        @DefaultValue("#7b1fe0") @Pattern(regexp = COLOR) String colorPrimario,
        @DefaultValue("#c9a227") @Pattern(regexp = COLOR) String colorAcento,
        @DefaultValue("/images/LogoPP.png") String logoUrl,
        @DefaultValue("/images/LogoLetras.png") String logoLetrasUrl,
        @DefaultValue("classpath:correo/logo-pp.png") String logoCorreo,
        @DefaultValue("classpath:correo/logo-letras.png") String logoLetrasCorreo) {

    /** Los colores van en estilos en línea (sitio y correos): solo #rrggbb. */
    public static final String COLOR = "^#[0-9a-fA-F]{6}$";

    /**
     * Una variable definida pero vacía (p. ej. {@code PP_MARCA_NOMBRE=} desde docker compose) vale lo mismo que no
     * definirla: se usa el valor por defecto. Las redes son la excepción: vacías significan "no mostrar".
     */
    public Marca {
        Marca d = DEFECTO;
        if (d != null) {
            nombre = o(nombre, d.nombre);
            eslogan = o(eslogan, d.eslogan);
            direccion = o(direccion, d.direccion);
            ciudad = o(ciudad, d.ciudad);
            region = o(region, d.region);
            dominio = o(dominio, d.dominio);
            colorPrimario = o(colorPrimario, d.colorPrimario);
            colorAcento = o(colorAcento, d.colorAcento);
            logoUrl = o(logoUrl, d.logoUrl);
            logoLetrasUrl = o(logoLetrasUrl, d.logoLetrasUrl);
            logoCorreo = o(logoCorreo, d.logoCorreo);
            logoLetrasCorreo = o(logoLetrasCorreo, d.logoLetrasCorreo);
        }
        whatsappUrl = whatsappUrl == null ? "" : whatsappUrl.strip();
        instagramUrl = instagramUrl == null ? "" : instagramUrl.strip();
        tiktokUrl = tiktokUrl == null ? "" : tiktokUrl.strip();
    }

    private static final Marca DEFECTO = porDefecto();

    private static String o(String valor, String defecto) {
        return valor == null || valor.isBlank() ? defecto : valor.strip();
    }

    /** Valores de Primer Player, para pruebas y código fuera de Spring. */
    public static Marca porDefecto() {
        return new Marca("Primer Player", "Cultura pop, TCG y videojuegos", "Av. Portales Ote. 1126, San Bernardo",
                "San Bernardo", "Región Metropolitana", "primerplayer.cl", "https://wa.me/?text=Hola%20Primer%20Player",
                "https://www.instagram.com/primerplayer.cl/", "https://www.tiktok.com/@primerplayer.cl", "#7b1fe0",
                "#c9a227", "/images/LogoPP.png", "/images/LogoLetras.png", "classpath:correo/logo-pp.png",
                "classpath:correo/logo-letras.png");
    }
}

package cl.primerplayer.concursos.web.dto;

import java.time.OffsetDateTime;
import java.util.List;

import cl.primerplayer.concursos.api.AdministrarConcursosUseCase.Contacto;
import cl.primerplayer.concursos.api.ConcursoVista;
import cl.primerplayer.concursos.api.ConcursoVista.Conteo;
import cl.primerplayer.concursos.api.ConcursoVista.EstadoConcurso;
import cl.primerplayer.concursos.api.ConcursoVista.LugarVista;
import cl.primerplayer.concursos.api.ConsultarConcursosUseCase.MisBoletos;
import cl.primerplayer.concursos.api.DatosConcurso;
import cl.primerplayer.concursos.api.Tematica;
import cl.primerplayer.concursos.domain.RedDrand;
import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.shared.api.ValidacionException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class ConcursoDtos {

    private ConcursoDtos() {}

    /** Las fechas aceptan {@code 2026-11-14T15:00} (hora de Chile) o ISO 8601 con zona. */
    public record ConcursoRequest(
            @NotBlank @Size(max = 120) String titulo,
            @Size(max = 4000) String descripcion,
            @NotBlank @Size(max = 200) String premio,
            @NotNull @Positive Long premioValor,
            @Size(max = 500) @Pattern(regexp = "^$|^https?://\\S+$", message = "Usa una dirección http(s).") String premioImagenUrl,
            @NotNull Long productoId,
            @NotNull @Size(max = 60000) String bases,
            @NotNull @Min(1) @Max(20) Integer ganadores,
            @NotBlank String iniciaEn,
            @NotBlank String cierraEn,
            @NotBlank String sorteoEn,
            @Schema(description = "animación con que se muestra el resultado") @NotNull Tematica tematica) {

        public DatosConcurso datos() {
            return new DatosConcurso(titulo.strip(), descripcion == null ? "" : descripcion.strip(), premio.strip(),
                    premioValor, premioImagenUrl == null || premioImagenUrl.isBlank() ? null : premioImagenUrl.strip(),
                    productoId, bases.replace("\r\n", "\n").strip(), ganadores, FechasTienda.parse("iniciaEn", iniciaEn),
                    FechasTienda.parse("cierraEn", cierraEn), FechasTienda.parse("sorteoEn", sorteoEn),
                    tematica);
        }
    }

    public record ContactoRequest(
            @NotBlank @Size(max = 120) String nombre,
            @NotBlank @Email @Size(max = 254) String correo,
            @NotBlank @Size(max = 20) String telefono,
            @NotBlank @Pattern(regexp = "^\\d{1,2}\\.?\\d{3}\\.?\\d{3}-?[\\dkK]$", message = "RUT inválido.") String rut) {

        /** @throws ValidacionException si el dígito verificador no corresponde */
        public Contacto contacto() {
            String limpio = rut.replaceAll("[^0-9kK]", "").toUpperCase(java.util.Locale.ROOT);
            String cuerpo = limpio.substring(0, limpio.length() - 1);
            if (digito(cuerpo) != limpio.charAt(limpio.length() - 1)) {
                throw new ValidacionException("rut", "El dígito verificador del RUT no corresponde.");
            }
            return new Contacto(nombre.strip(), correo.strip(), telefono.strip(), cuerpo + "-" + limpio.charAt(limpio.length() - 1));
        }

        private static char digito(String cuerpo) {
            int suma = 0;
            int factor = 2;
            for (int i = cuerpo.length() - 1; i >= 0; i--) {
                suma += (cuerpo.charAt(i) - '0') * factor;
                factor = factor == 7 ? 2 : factor + 1;
            }
            int resto = 11 - suma % 11;
            return switch (resto) {
                case 11 -> '0';
                case 10 -> 'K';
                default -> (char) ('0' + resto);
            };
        }
    }

    public record ConcursoResponse(long id, String codigo, EstadoConcurso estado, String titulo, String descripcion,
                                   String premio, long premioValor, String premioImagenUrl, long productoId,
                                   String productoNombre, long productoPrecio, String bases, int ganadores,
                                   OffsetDateTime iniciaEn, OffsetDateTime cierraEn, OffsetDateTime sorteoEn,
                                   Tematica tematica,
                                   Conteo conteo, Prueba prueba, List<LugarVista> resultado) {

        public static ConcursoResponse de(ConcursoVista c) {
            DatosConcurso d = c.datos();
            return new ConcursoResponse(c.id(), c.codigo(), c.estado(), d.titulo(), d.descripcion(), d.premio(),
                    d.premioValor(), d.premioImagenUrl(), d.productoId(), c.productoNombre(), c.productoPrecio(),
                    d.bases(), d.ganadores(), FechasTienda.enZona(d.iniciaEn()), FechasTienda.enZona(d.cierraEn()),
                    FechasTienda.enZona(d.sorteoEn()), d.tematica(), c.conteo(), c.ronda() == null ? null : Prueba.de(c), c.lugares());
        }
    }

    /** Todo lo necesario para comprobar el sorteo sin confiar en la tienda. */
    public record Prueba(
            String reglas, String huellaReglas, OffsetDateTime publicadoEn,
            @Schema(description = "red pública que entrega el número") String red, String cadena, String clavePublica,
            @Schema(description = "ronda comprometida al publicar") long ronda,
            @Schema(description = "ronda usada; distinta solo si la lista se cerró tarde") Long rondaFinal,
            OffsetDateTime momentoRonda, String huellaLista, Integer totalBoletos, OffsetDateTime cerradoEn,
            String numeroPublico, String firmaPublica, OffsetDateTime sorteadoEn) {

        static Prueba de(ConcursoVista c) {
            long vigente = c.rondaFinal() == null ? c.ronda() : c.rondaFinal();
            return new Prueba(c.reglas(), c.huellaReglas(), FechasTienda.enZona(c.publicadoEn()), "drand quicknet",
                    RedDrand.CADENA, RedDrand.CLAVE_PUBLICA, c.ronda(), c.rondaFinal(),
                    FechasTienda.enZona(RedDrand.momento(vigente)), c.huellaLista(), c.totalBoletos(),
                    FechasTienda.enZona(c.cerradoEn()), c.numeroPublico(), c.firmaPublica(),
                    FechasTienda.enZona(c.sorteadoEn()));
        }
    }

    public record MisBoletosResponse(ConcursoResponse concurso, String participante, List<Integer> boletos) {

        public static MisBoletosResponse de(MisBoletos m) {
            return new MisBoletosResponse(ConcursoResponse.de(m.concurso()), m.participante(), m.boletos());
        }
    }
}

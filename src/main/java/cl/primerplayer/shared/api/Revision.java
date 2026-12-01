package cl.primerplayer.shared.api;

import java.time.Instant;

/**
 * Estado de aprobación de un contenido que un DISENADOR puede proponer (banners, paneles del inicio y eventos).
 * Lo que crea o cambia un DISENADOR no se publica hasta que un ADMIN lo aprueba.
 *
 * @param estado             PENDIENTE (alta nueva, aún no publicada), APROBADO o RECHAZADO (alta rechazada)
 * @param cambiosPropuestos  hay una edición propuesta sobre uno APROBADO: sigue rigiendo lo aprobado
 * @param motivoRechazo      del último rechazo (del alta o de una edición propuesta)
 */
public record Revision(Estado estado, boolean cambiosPropuestos, Long solicitadoPor, Instant solicitadoEn,
                       Long revisadoPor, Instant revisadoEn, String motivoRechazo) {

    public enum Estado { PENDIENTE, APROBADO, RECHAZADO }

    /** Largo máximo del motivo de rechazo. */
    public static final int MAX_MOTIVO = 500;

    public static Revision aprobada() {
        return new Revision(Estado.APROBADO, false, null, null, null, null, null);
    }

    /** Espera una decisión del ADMIN (alta pendiente o edición propuesta). */
    public boolean porRevisar() {
        return estado == Estado.PENDIENTE || cambiosPropuestos;
    }

    /** Lo hace un DISENADOR sin ser también ADMIN (ni VENDEDOR, si {@code vendedorPublica}): pasa por aprobación. */
    public static boolean requiereAprobacion(UsuarioActual actor, boolean vendedorPublica) {
        return actor != null && !actor.tiene(Rol.ADMIN) && !(vendedorPublica && actor.tiene(Rol.VENDEDOR));
    }

    /** Motivo de rechazo obligatorio, sin espacios sobrantes y de largo acotado. */
    public static String motivo(String motivo) {
        String m = motivo == null ? "" : motivo.strip();
        if (m.isEmpty() || m.length() > MAX_MOTIVO) {
            throw new ValidacionException("motivo", "Indica el motivo del rechazo (máx. " + MAX_MOTIVO + " caracteres).");
        }
        return m;
    }
}

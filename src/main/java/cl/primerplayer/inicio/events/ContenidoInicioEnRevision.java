package cl.primerplayer.inicio.events;

import java.time.Instant;

/**
 * Un DISENADOR propuso un banner o panel del inicio nuevo ({@code nuevo}) o un cambio a uno publicado. No se publica
 * hasta que un ADMIN lo apruebe. Lo escucha {@code notificaciones} para avisar por correo a los administradores.
 *
 * @param tipo {@code banner} o {@code panel}
 */
public record ContenidoInicioEnRevision(String tipo, long id, String titulo, boolean nuevo, long solicitadoPor,
                                        Instant solicitadoEn) {
}

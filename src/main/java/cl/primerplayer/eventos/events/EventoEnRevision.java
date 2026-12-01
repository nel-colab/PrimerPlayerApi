package cl.primerplayer.eventos.events;

import java.time.Instant;

/**
 * Un DISENADOR propuso un evento nuevo ({@code nuevo}) o un cambio a uno aprobado. No se publica hasta que un ADMIN lo
 * apruebe. Lo escucha {@code notificaciones} para avisar por correo a los administradores.
 */
public record EventoEnRevision(long eventoId, String titulo, Instant inicio, boolean nuevo, long solicitadoPor,
                               Instant solicitadoEn) {
}

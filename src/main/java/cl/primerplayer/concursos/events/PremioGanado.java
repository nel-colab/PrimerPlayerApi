package cl.primerplayer.concursos.events;

/** Un boleto resultó ganador. Lo escucha {@code notificaciones} para avisar a su dueño. */
public record PremioGanado(String correo, String nombre, String concurso, String titulo, String premio, int boleto,
                           Animacion animacion) {}

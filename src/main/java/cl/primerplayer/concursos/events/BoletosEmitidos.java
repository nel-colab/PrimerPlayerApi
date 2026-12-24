package cl.primerplayer.concursos.events;

import java.util.List;

/**
 * Boletos nuevos de una compra. {@code notificaciones} los envía por correo junto con la huella del registro: es la
 * copia que queda fuera de la tienda.
 */
public record BoletosEmitidos(String correo, String nombre, String concurso, String titulo, String codigoPedido,
                              String participante, List<Integer> boletos, String huella, Animacion animacion) {

    public BoletosEmitidos {
        boletos = List.copyOf(boletos);
    }
}

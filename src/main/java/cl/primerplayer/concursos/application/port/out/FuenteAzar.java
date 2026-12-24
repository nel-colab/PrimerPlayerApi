package cl.primerplayer.concursos.application.port.out;

/** Puerto de salida: número público de una ronda de drand, YA verificado contra la clave de la red. */
public interface FuenteAzar {

    /** @throws AzarNoDisponibleException si la ronda no se pudo obtener o su firma no es válida */
    Pulso obtener(long ronda);

    record Pulso(long ronda, String numero, String firma) {}

    class AzarNoDisponibleException extends RuntimeException {
        public AzarNoDisponibleException(String mensaje) {
            super(mensaje);
        }
    }
}

package cl.primerplayer.inicio.application.port.out;

/** Puerto de salida común a banners y paneles: cupo, orden y borrado de una tabla corta y ordenada. */
public interface AltasContenido {

    /**
     * Serializa las altas (lock de la transacción actual) para que dos creaciones simultáneas no superen el máximo.
     * Llamar antes de {@link #contar()}.
     */
    void bloquearAltas();

    long contar();

    /** Orden para uno nuevo: al final. */
    int siguienteOrden();

    /** @return filas borradas (0 si no existía) */
    int eliminar(long id);
}

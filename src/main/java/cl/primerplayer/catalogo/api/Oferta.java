package cl.primerplayer.catalogo.api;

import java.time.Instant;

/**
 * Descuento vigente de un producto.
 *
 * @param porcentaje   1..90
 * @param precioNormal precio sin descuento (CLP)
 * @param precioOferta precio a pagar: normal − porcentaje, redondeado hacia abajo a la decena
 * @param hasta        término del descuento
 */
public record Oferta(int porcentaje, long precioNormal, long precioOferta, Instant hasta) {

    /** {@code precio × (100 − porcentaje) / 100}, redondeado hacia abajo a la decena (nunca cobra de más). */
    public static long precioConDescuento(long precio, int porcentaje) {
        if (precio < 0 || porcentaje < 0 || porcentaje > 100) {
            throw new IllegalArgumentException("precio o porcentaje fuera de rango");
        }
        return precio * (100 - porcentaje) / 1000 * 10;
    }

    public static Oferta de(long precioNormal, int porcentaje, Instant hasta) {
        return new Oferta(porcentaje, precioNormal, precioConDescuento(precioNormal, porcentaje), hasta);
    }
}

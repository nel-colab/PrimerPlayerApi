package cl.primerplayer.ventas.api;

import java.util.List;

import org.springframework.http.HttpStatus;

import cl.primerplayer.shared.api.ExcepcionNegocio;

/**
 * Errores de negocio del reembolso. {@code errors[].line} es el índice de la línea devuelta.
 * <ul>
 *   <li>409 {@code refund-not-eligible}: la venta no se puede reembolsar (anulada, pedido web no entregado, ...).</li>
 *   <li>422 {@code refund-window-expired}: pasó el plazo desde la venta.</li>
 *   <li>422 {@code refund-quantity-exceeded}: se pide devolver más de lo que queda (o el ítem no es de la venta).</li>
 *   <li>422 {@code refund-method-required}: queda dinero por devolver y falta el medio.</li>
 * </ul>
 */
public class ReembolsoInvalidoException extends ExcepcionNegocio {

    private ReembolsoInvalidoException(String code, HttpStatus status, String detalle, List<ErrorLinea> errores) {
        super(code, status, detalle, errores);
    }

    public static ReembolsoInvalidoException noElegible(String detalle) {
        return new ReembolsoInvalidoException("refund-not-eligible", HttpStatus.CONFLICT, detalle, null);
    }

    public static ReembolsoInvalidoException plazoVencido(String detalle) {
        return new ReembolsoInvalidoException("refund-window-expired", HttpStatus.UNPROCESSABLE_ENTITY, detalle, null);
    }

    /** @param disponible unidades que aún se pueden devolver (va en {@code errors[].maxAllowed}) */
    public static ReembolsoInvalidoException cantidadExcedida(int linea, String tipo, long itemId, int disponible) {
        return new ReembolsoInvalidoException("refund-quantity-exceeded", HttpStatus.UNPROCESSABLE_ENTITY,
                "Se pide devolver más unidades de las que quedan (disponibles: %d).".formatted(disponible),
                List.of(new ErrorLinea(linea, tipo, itemId, "refund-quantity-exceeded", disponible)));
    }

    public static ReembolsoInvalidoException medioRequerido() {
        return new ReembolsoInvalidoException("refund-method-required", HttpStatus.UNPROCESSABLE_ENTITY,
                "Indica por qué medio se devuelve el dinero al cliente.", null);
    }
}

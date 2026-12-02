package cl.primerplayer.inventario.api;

import java.util.List;

import org.springframework.http.HttpStatus;

import cl.primerplayer.shared.api.ExcepcionNegocio;

/** 400 {@code variant-required}: el producto tiene varias variantes (colores, modelos…) y no se indicó cuál. */
public class VarianteRequeridaException extends ExcepcionNegocio {

    public VarianteRequeridaException(int linea, long productoId) {
        super("variant-required", HttpStatus.BAD_REQUEST,
                "Elige la variante del producto " + productoId + " (color, modelo…).",
                List.of(new ErrorLinea(linea, "product", productoId, "variant-required", null)));
    }
}

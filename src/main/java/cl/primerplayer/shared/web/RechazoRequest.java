package cl.primerplayer.shared.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Motivo para rechazar lo que propuso un DISENADOR. */
public record RechazoRequest(@Schema(example = "La imagen se ve pixelada; súbela en mejor calidad.")
                             @NotBlank @Size(max = 500) String motivo) {
}

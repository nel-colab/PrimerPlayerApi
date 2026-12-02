package cl.primerplayer.pos.web;

import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import cl.primerplayer.pos.api.PosUseCase;
import cl.primerplayer.pos.api.SolicitudReembolso;
import cl.primerplayer.pos.web.dto.ReembolsoPosRequest;
import cl.primerplayer.pos.web.dto.ReembolsoResponse;
import cl.primerplayer.pos.web.dto.VentaReembolsableResponse;
import cl.primerplayer.shared.api.UsuarioActual;
import cl.primerplayer.shared.api.ValidacionException;
import cl.primerplayer.ventas.api.ReembolsosUseCase.LineaReembolso;
import cl.primerplayer.ventas.api.VentaWebUseCase.LineaCarrito;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Reembolsos y cambios presenciales en el mostrador (VENDEDOR o ADMIN). */
@RestController
@RequestMapping("/api/v1/admin/pos")
@PreAuthorize("hasAnyRole('VENDEDOR','ADMIN')")
@RequiredArgsConstructor
@Tag(name = "POS (mostrador)")
@SecurityRequirement(name = "bearer")
class ReembolsosPosController {

    private final PosUseCase pos;

    @GetMapping("/ventas/{codigo}/reembolso")
    @Operation(summary = "Buscar una venta para reembolsar o cambiar",
            description = "Ventas de mostrador vigentes y pedidos web ya entregados, dentro de 30 días. Siempre 200 si "
                    + "existe: eligible=false con reason (refund-not-eligible | refund-window-expired). "
                    + "404 item-unavailable si no existe.")
    VentaReembolsableResponse reembolsable(@PathVariable String codigo) {
        return VentaReembolsableResponse.de(pos.reembolsable(codigo));
    }

    @PostMapping("/reembolsos")
    @Operation(summary = "Registrar un reembolso o cambio presencial",
            description = "Todo en una transacción: unidades devueltas (lo que viene en buen estado vuelve al stock; lo "
                    + "dañado queda como merma), cupos de eventos liberados, venta de cambio y su cobro extra. Errores: "
                    + "refund-not-eligible (409), refund-window-expired, refund-quantity-exceeded (errors[].line = "
                    + "índice del ítem, maxAllowed = disponibles), refund-method-required (422), event-past (409), "
                    + "errores del carrito del cambio y del cobro extra, idempotency-conflict (409).")
    ResponseEntity<ReembolsoResponse> reembolsar(
            @Valid @RequestBody ReembolsoPosRequest req,
            @Parameter(description = "UUID único por reembolso; reenviarlo con el mismo cuerpo devuelve el mismo")
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal UsuarioActual vendedor) {
        var r = pos.reembolsar(vendedor.id(), solicitud(req), PosController.clave(idempotencyKey));
        return ResponseEntity.status(HttpStatus.CREATED)
                .location(URI.create("/api/v1/admin/pos/reembolsos/" + r.codigo()))
                .body(ReembolsoResponse.de(r));
    }

    @GetMapping("/reembolsos/{codigo}")
    @Operation(summary = "Detalle de un reembolso (comprobante)", description = "404 item-unavailable si no existe.")
    ReembolsoResponse reembolso(@PathVariable String codigo) {
        return ReembolsoResponse.de(pos.reembolso(codigo));
    }

    @GetMapping("/reembolsos")
    @Operation(summary = "Reembolsos y cambios de un día (Chile)", description = "fecha en formato AAAA-MM-DD.")
    List<ReembolsoResponse> delDia(@RequestParam String fecha) {
        LocalDate dia;
        try {
            dia = LocalDate.parse(fecha);
        } catch (DateTimeParseException e) {
            throw new ValidacionException("fecha", "Usa el formato AAAA-MM-DD.");
        }
        return pos.reembolsosDelDia(dia).stream().map(ReembolsoResponse::de).toList();
    }

    private static SolicitudReembolso solicitud(ReembolsoPosRequest req) {
        var lineas = req.items().stream()
                .map(i -> new LineaReembolso(i.type(), i.itemId(), i.quantity(), Boolean.TRUE.equals(i.damaged()),
                        i.varianteId()))
                .toList();
        var d = req.devolucion();
        var c = req.cambio();
        List<LineaCarrito> cambio = c == null ? List.of()
                : c.lineas().stream().map(l -> new LineaCarrito(l.type(), l.itemId(), l.quantity(), l.varianteId())).toList();
        return new SolicitudReembolso(req.codigoVenta(), lineas, req.motivo(),
                d == null || d.medio() == null || d.medio().isBlank() ? null : d.medio().strip(),
                d == null ? null : d.referencia(), cambio,
                c == null ? List.of() : PosController.pagos(c.pagos()),
                c != null && Boolean.TRUE.equals(c.confirmarVueltoDistinto()));
    }
}

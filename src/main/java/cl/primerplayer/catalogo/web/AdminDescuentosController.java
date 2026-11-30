package cl.primerplayer.catalogo.web;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import cl.primerplayer.catalogo.api.AdministrarProductosUseCase.Actor;
import cl.primerplayer.catalogo.api.DescuentosUseCase;
import cl.primerplayer.catalogo.api.DescuentosUseCase.DescuentoVista;
import cl.primerplayer.catalogo.api.DescuentosUseCase.Resultado;
import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.shared.api.UsuarioActual;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;

/**
 * Descuentos por producto. Igual que los productos: lo que hace un ADMIN rige de inmediato; lo que propone un VENDEDOR
 * responde 202 y espera la aprobación de un ADMIN (que recibe un correo). Aprobar, rechazar y quitar: solo ADMIN.
 * Fechas ISO 8601 o fecha-hora local de la tienda ({@code 2026-12-01T10:00}).
 */
@RestController
@RequestMapping("/api/v1/admin/descuentos")
@PreAuthorize("hasAnyRole('VENDEDOR','ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Admin · Descuentos")
@SecurityRequirement(name = "bearer")
class AdminDescuentosController {

    private final DescuentosUseCase descuentos;

    @GetMapping
    @Operation(summary = "Descuentos: pendientes, vigentes y programados; rechazados de los últimos 7 días",
            description = "Con terminados=true, también los terminados de los últimos 30 días.")
    List<DescuentoResponse> listar(@RequestParam(defaultValue = "false") boolean terminados) {
        return descuentos.listar(terminados).stream().map(DescuentoResponse::de).toList();
    }

    @PostMapping
    @Operation(summary = "Crear (ADMIN, 201) o proponer (VENDEDOR, 202) un descuento en % para un producto",
            description = "Porcentaje 1 a 90; precio rebajado redondeado hacia abajo a la decena. Sin inicio (o en el "
                    + "pasado) empieza ahora. Lo que propone un vendedor no cambia precios hasta que un ADMIN lo "
                    + "apruebe. 409 discount-overlap si se cruza con otro descuento del producto; 404 item-unavailable "
                    + "si el producto no existe.")
    ResponseEntity<DescuentoResponse> crear(@Valid @RequestBody DescuentoRequest req,
                                            @AuthenticationPrincipal UsuarioActual usuario) {
        Resultado r = descuentos.crear(req.productoId(), req.porcentaje(), FechasTienda.parse("inicio", req.inicio()),
                FechasTienda.parse("termino", req.termino()), actor(usuario));
        return ResponseEntity.status(r.enRevision() ? HttpStatus.ACCEPTED : HttpStatus.CREATED)
                .body(DescuentoResponse.de(r.descuento()));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Cambiar (ADMIN, 200) o proponer cambiar (VENDEDOR, 202) el porcentaje",
            description = "Las fechas no cambian. Lo de un ADMIN rige de inmediato; lo de un vendedor queda como "
                    + "porcentajePropuesto y sigue rigiendo el aprobado. 400 validation si no está entre 1 y 90; "
                    + "404 si no existe, ya terminó o fue rechazado.")
    ResponseEntity<DescuentoResponse> cambiarPorcentaje(@PathVariable long id, @Valid @RequestBody PorcentajeRequest req,
                                                        @AuthenticationPrincipal UsuarioActual usuario) {
        Resultado r = descuentos.cambiarPorcentaje(id, req.porcentaje(), actor(usuario));
        return ResponseEntity.status(r.enRevision() ? HttpStatus.ACCEPTED : HttpStatus.OK)
                .body(DescuentoResponse.de(r.descuento()));
    }

    @PostMapping("/{id}/aprobacion")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Aprobar lo que propuso un vendedor (descuento nuevo o cambio de %)",
            description = "409 review-not-pending si no hay nada pendiente; 409 discount-overlap si ya hay otro "
                    + "aprobado en esas fechas; 404 si ya terminó.")
    DescuentoResponse aprobar(@PathVariable long id, @AuthenticationPrincipal UsuarioActual admin) {
        return DescuentoResponse.de(descuentos.aprobar(id, admin.id()));
    }

    @PostMapping("/{id}/rechazo")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Rechazar lo que propuso un vendedor, con motivo",
            description = "Un descuento nuevo queda RECHAZADO; un cambio de % se descarta (sigue el aprobado). "
                    + "409 review-not-pending si no hay nada pendiente.")
    DescuentoResponse rechazar(@PathVariable long id, @Valid @RequestBody RechazoRequest req,
                               @AuthenticationPrincipal UsuarioActual admin) {
        return DescuentoResponse.de(descuentos.rechazar(id, req.motivo(), admin.id()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Quitar un descuento",
            description = "Si aún no empieza o nunca se aprobó se elimina; si está vigente termina ahora. "
                    + "404 si no existe o ya terminó.")
    DescuentoResponse quitar(@PathVariable long id, @AuthenticationPrincipal UsuarioActual admin) {
        return DescuentoResponse.de(descuentos.quitar(id, admin.id()));
    }

    private static Actor actor(UsuarioActual u) {
        return new Actor(u.id(), u.rol());
    }

    record DescuentoRequest(
            @NotNull @Schema(example = "42") Long productoId,
            @NotNull @Schema(example = "15", description = "1 a 90") Integer porcentaje,
            @Schema(example = "2026-12-01T10:00", description = "Opcional: sin inicio empieza ahora") String inicio,
            @Schema(example = "2026-12-03T23:59") String termino) {}

    record PorcentajeRequest(@NotNull @Schema(example = "20", description = "1 a 90") Integer porcentaje) {}

    record RechazoRequest(@Schema(example = "El margen no alcanza", description = "3 a 500 caracteres") String motivo) {}

    /**
     * @param estado              PROGRAMADO | VIGENTE | TERMINADO (por fechas)
     * @param aprobacion          PENDIENTE (nuevo propuesto por un vendedor, no rige) | APROBADO | RECHAZADO
     * @param porcentajePropuesto cambio de % pendiente de aprobación (null si no hay)
     */
    record DescuentoResponse(long id, long productoId, String producto, long precioNormal, int porcentaje,
                             long precioOferta, OffsetDateTime inicio, OffsetDateTime termino, String estado,
                             String aprobacion, Integer porcentajePropuesto, Long precioPropuesto,
                             String motivoRechazo) {

        static DescuentoResponse de(DescuentoVista d) {
            return new DescuentoResponse(d.id(), d.productoId(), d.producto(), d.precioNormal(), d.porcentaje(),
                    d.precioOferta(), FechasTienda.enZona(d.inicio()), FechasTienda.enZona(d.termino()),
                    d.estado().name(), d.aprobacion().name(), d.porcentajePropuesto(), d.precioPropuesto(),
                    d.motivoRechazo());
        }
    }
}

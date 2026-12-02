package cl.primerplayer.eventos.web;

import java.net.URI;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import cl.primerplayer.eventos.api.ArriendosUseCase;
import cl.primerplayer.eventos.api.ArriendosUseCase.BloqueoVista;
import cl.primerplayer.eventos.api.ArriendosUseCase.ConsolaVista;
import cl.primerplayer.eventos.api.ArriendosUseCase.DatosConsola;
import cl.primerplayer.eventos.api.ArriendosUseCase.ReservaVista;
import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.shared.api.UsuarioActual;
import cl.primerplayer.shared.api.ValidacionException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

/** Arriendo de consolas por 30 min o 1 h: público, cliente ({@code /me}) y tienda ({@code /admin}). */
@RestController
@RequiredArgsConstructor
@Tag(name = "Arriendo de consolas")
class ArriendosController {

    private final ArriendosUseCase arriendos;

    // ---------- público ----------

    @GetMapping("/api/v1/arriendos/consolas")
    @Operation(summary = "Consolas que se pueden arrendar")
    List<ConsolaResponse> consolasPublicas() {
        return arriendos.consolasPublicas().stream().map(ConsolaResponse::publica).toList();
    }

    @GetMapping("/api/v1/arriendos/disponibilidad")
    @Operation(summary = "Disponibilidad del día por consola",
            description = "fecha = YYYY-MM-DD (hora de Chile). Lunes: abierto = false. huecos = rangos libres de al "
                    + "menos 30 min (sin reservas, bloqueos ni cumpleaños, y desde el próximo minuto): una reserva "
                    + "puede partir en cualquier minuto [inicio, fin - duración]. tramos (medias horas) se mantiene por "
                    + "compatibilidad.")
    DisponibilidadResponse disponibilidad(@RequestParam String fecha) {
        var d = arriendos.disponibilidad(fecha(fecha));
        return new DisponibilidadResponse(d.dia(), d.abierto(), d.consolas().stream()
                .map(c -> new ConsolaDelDiaResponse(ConsolaResponse.publica(c.consola()),
                        c.tramos().stream().map(t -> new TramoResponse(FechasTienda.enZona(t.inicio()), t.libre()))
                                .toList(),
                        c.huecos().stream().map(h -> new RangoResponse(FechasTienda.enZona(h.inicio()),
                                FechasTienda.enZona(h.fin()))).toList()))
                .toList());
    }

    // ---------- cliente ----------

    @PostMapping("/api/v1/me/arriendos")
    @PreAuthorize("isAuthenticated()")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Reservar una consola",
            description = "minutos = 30 | 60; inicio en cualquier minuto exacto dentro del horario. "
                    + "Errores: rental-slot-taken (409), validation (400).")
    ResponseEntity<ReservaResponse> reservar(@Valid @RequestBody ReservaRequest req,
                                             @AuthenticationPrincipal UsuarioActual usuario) {
        var r = arriendos.reservar(usuario.id(), new ArriendosUseCase.NuevaReserva(req.consolaId(),
                FechasTienda.parse("inicio", req.inicio()), req.minutos()));
        return ResponseEntity.created(URI.create("/api/v1/me/arriendos")).body(ReservaResponse.de(r));
    }

    @GetMapping("/api/v1/me/arriendos")
    @PreAuthorize("isAuthenticated()")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Mis arriendos")
    List<ReservaResponse> mias(@AuthenticationPrincipal UsuarioActual usuario) {
        return arriendos.deCliente(usuario.id()).stream().map(ReservaResponse::de).toList();
    }

    @PostMapping("/api/v1/me/arriendos/{id}/cancelacion")
    @PreAuthorize("isAuthenticated()")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Cancelar mi reserva (antes de que empiece)", description = "Ajena: 404. rental-not-cancellable (409).")
    ReservaResponse cancelarPropia(@PathVariable long id, @AuthenticationPrincipal UsuarioActual usuario) {
        return ReservaResponse.de(arriendos.cancelarPropia(usuario.id(), id));
    }

    // ---------- tienda ----------

    @GetMapping("/api/v1/admin/arriendos/consolas")
    @PreAuthorize("hasAnyRole('VENDEDOR','ADMIN')")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Todas las consolas, con su estado de aprobación")
    List<ConsolaResponse> consolas() {
        return arriendos.consolas().stream().map(ConsolaResponse::de).toList();
    }

    @PostMapping("/api/v1/admin/arriendos/consolas")
    @PreAuthorize("hasAnyRole('VENDEDOR','ADMIN')")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Crear consola", description = "La de un VENDEDOR queda PENDIENTE hasta que un ADMIN la aprueba.")
    ResponseEntity<ConsolaResponse> crear(@Valid @RequestBody ConsolaRequest req,
                                          @AuthenticationPrincipal UsuarioActual usuario) {
        var c = arriendos.crearConsola(req.datos(), usuario);
        return ResponseEntity.created(URI.create("/api/v1/admin/arriendos/consolas/" + c.id())).body(ConsolaResponse.de(c));
    }

    @PutMapping("/api/v1/admin/arriendos/consolas/{id}")
    @PreAuthorize("hasAnyRole('VENDEDOR','ADMIN')")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Editar consola", description = "Lo que cambia un VENDEDOR vuelve a PENDIENTE.")
    ConsolaResponse editar(@PathVariable long id, @Valid @RequestBody ConsolaRequest req,
                           @AuthenticationPrincipal UsuarioActual usuario) {
        return ConsolaResponse.de(arriendos.editarConsola(id, req.datos(), usuario));
    }

    @DeleteMapping("/api/v1/admin/arriendos/consolas/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearer")
    ResponseEntity<Void> eliminar(@PathVariable long id) {
        arriendos.eliminarConsola(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/v1/admin/arriendos/consolas/{id}/aprobacion")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Aprobar consola", description = "console-not-pending (409).")
    ConsolaResponse aprobar(@PathVariable long id, @AuthenticationPrincipal UsuarioActual usuario) {
        return ConsolaResponse.de(arriendos.aprobarConsola(id, usuario.id()));
    }

    @PostMapping("/api/v1/admin/arriendos/consolas/{id}/rechazo")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Rechazar consola", description = "console-not-pending (409).")
    ConsolaResponse rechazar(@PathVariable long id, @Valid @RequestBody RechazoRequest req,
                             @AuthenticationPrincipal UsuarioActual usuario) {
        return ConsolaResponse.de(arriendos.rechazarConsola(id, req.motivo(), usuario.id()));
    }

    @GetMapping("/api/v1/admin/arriendos")
    @PreAuthorize("hasAnyRole('VENDEDOR','ADMIN')")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Reservas vigentes y bloqueos del día", description = "fecha = YYYY-MM-DD (hora de Chile).")
    DiaResponse dia(@RequestParam String fecha) {
        var d = arriendos.dia(fecha(fecha));
        return new DiaResponse(d.dia(), d.reservas().stream().map(ReservaResponse::de).toList(),
                d.bloqueos().stream().map(BloqueoResponse::de).toList());
    }

    @GetMapping("/api/v1/admin/arriendos/calendario")
    @PreAuthorize("hasAnyRole('VENDEDOR','ADMIN')")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Calendario: reservas, bloqueos y eventos de un rango de días",
            description = "desde y hasta = YYYY-MM-DD (hora de Chile), ambos incluidos, hasta 31 días. Incluye todos "
                    + "los eventos vigentes (publicados o no, y los cumpleaños aprobados) y los días cerrados.")
    CalendarioResponse calendario(@RequestParam String desde, @RequestParam String hasta) {
        var c = arriendos.calendario(fecha(desde), fecha(hasta));
        return new CalendarioResponse(c.desde(), c.hasta(), c.cerrados(),
                c.consolas().stream().map(ConsolaResponse::de).toList(),
                c.reservas().stream().map(ReservaResponse::de).toList(),
                c.bloqueos().stream().map(BloqueoResponse::de).toList(),
                c.eventos().stream().map(e -> new EventoAgendadoResponse(e.id(), e.titulo(), e.tipo().slug(),
                        FechasTienda.enZona(e.inicio()), FechasTienda.enZona(e.fin()), e.publicado())).toList());
    }

    @PostMapping("/api/v1/admin/arriendos")
    @PreAuthorize("hasAnyRole('VENDEDOR','ADMIN')")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Reserva en el mostrador", description = "rental-slot-taken (409).")
    ResponseEntity<ReservaResponse> reservarEnMostrador(@Valid @RequestBody ReservaMostradorRequest req,
                                                        @AuthenticationPrincipal UsuarioActual usuario) {
        var r = arriendos.reservarEnMostrador(new ArriendosUseCase.NuevaReservaMostrador(req.consolaId(),
                FechasTienda.parse("inicio", req.inicio()), req.minutos(), req.nombre(), req.telefono()), usuario.id());
        return ResponseEntity.created(URI.create("/api/v1/admin/arriendos/" + r.id())).body(ReservaResponse.de(r));
    }

    @PostMapping("/api/v1/admin/arriendos/{id}/cancelacion")
    @PreAuthorize("hasAnyRole('VENDEDOR','ADMIN')")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Cancelar una reserva (libera el horario)", description = "rental-not-cancellable (409).")
    ReservaResponse cancelar(@PathVariable long id, @AuthenticationPrincipal UsuarioActual usuario) {
        return ReservaResponse.de(arriendos.cancelar(id, usuario.id()));
    }

    @PostMapping("/api/v1/admin/arriendos/bloqueos")
    @PreAuthorize("hasAnyRole('VENDEDOR','ADMIN')")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Bloquear horas sin arriendos", description = "consolaId vacío = todas las consolas.")
    ResponseEntity<BloqueoResponse> bloquear(@Valid @RequestBody BloqueoRequest req,
                                             @AuthenticationPrincipal UsuarioActual usuario) {
        var b = arriendos.bloquear(new ArriendosUseCase.NuevoBloqueo(req.consolaId(),
                FechasTienda.parse("inicio", req.inicio()), FechasTienda.parse("fin", req.fin()), req.motivo()),
                usuario.id());
        return ResponseEntity.created(URI.create("/api/v1/admin/arriendos/bloqueos/" + b.id())).body(BloqueoResponse.de(b));
    }

    @DeleteMapping("/api/v1/admin/arriendos/bloqueos/{id}")
    @PreAuthorize("hasAnyRole('VENDEDOR','ADMIN')")
    @SecurityRequirement(name = "bearer")
    ResponseEntity<Void> quitarBloqueo(@PathVariable long id) {
        arriendos.quitarBloqueo(id);
        return ResponseEntity.noContent().build();
    }

    private static LocalDate fecha(String fecha) {
        try {
            return LocalDate.parse(fecha.strip());
        } catch (DateTimeParseException e) {
            throw new ValidacionException("fecha", "Fecha inválida: usa YYYY-MM-DD.");
        }
    }

    // ---------- DTO ----------

    record ConsolaRequest(@NotBlank @Size(max = 60) String nombre, @Size(max = 300) String descripcion,
                          @NotNull @Positive Long precioMediaHora, @NotNull @Positive Long precioHora,
                          @NotNull LocalTime horaDesde, @NotNull LocalTime horaHasta, Boolean activa) {
        DatosConsola datos() {
            String desc = descripcion == null || descripcion.isBlank() ? null : descripcion.strip();
            return new DatosConsola(nombre.strip(), desc, precioMediaHora, precioHora, horaDesde, horaHasta,
                    activa == null || activa);
        }
    }

    record ConsolaResponse(long id, String nombre, String descripcion, long precioMediaHora, long precioHora,
                           LocalTime horaDesde, LocalTime horaHasta, Boolean activa, String aprobacion,
                           String motivoRechazo) {
        static ConsolaResponse de(ConsolaVista c) {
            return new ConsolaResponse(c.id(), c.nombre(), c.descripcion(), c.precioMediaHora(), c.precioHora(),
                    c.horaDesde(), c.horaHasta(), c.activa(), c.aprobacion().name(), c.motivoRechazo());
        }

        /** Sin datos de revisión. */
        static ConsolaResponse publica(ConsolaVista c) {
            return new ConsolaResponse(c.id(), c.nombre(), c.descripcion(), c.precioMediaHora(), c.precioHora(),
                    c.horaDesde(), c.horaHasta(), null, null, null);
        }
    }

    record TramoResponse(OffsetDateTime inicio, boolean libre) {}

    record RangoResponse(OffsetDateTime inicio, OffsetDateTime fin) {}

    record ConsolaDelDiaResponse(ConsolaResponse consola, List<TramoResponse> tramos, List<RangoResponse> huecos) {}

    record EventoAgendadoResponse(long id, String titulo, String tipo, OffsetDateTime inicio, OffsetDateTime fin,
                                  boolean publicado) {}

    record CalendarioResponse(LocalDate desde, LocalDate hasta, List<LocalDate> cerrados,
                              List<ConsolaResponse> consolas, List<ReservaResponse> reservas,
                              List<BloqueoResponse> bloqueos, List<EventoAgendadoResponse> eventos) {}

    record DisponibilidadResponse(LocalDate fecha, boolean abierto, List<ConsolaDelDiaResponse> consolas) {}

    record ReservaRequest(@NotNull Long consolaId, @NotBlank String inicio, int minutos) {}

    record ReservaMostradorRequest(@NotNull Long consolaId, @NotBlank String inicio, int minutos,
                                   @NotBlank @Size(max = 80) String nombre, @Size(max = 20) String telefono) {}

    record ReservaResponse(long id, long consolaId, String consola, String nombre, String telefono,
                           OffsetDateTime inicio, OffsetDateTime fin, int minutos, long precio, String estado) {
        static ReservaResponse de(ReservaVista r) {
            return new ReservaResponse(r.id(), r.consolaId(), r.consola(), r.nombre(), r.telefono(),
                    FechasTienda.enZona(r.inicio()), FechasTienda.enZona(r.fin()),
                    (int) java.time.Duration.between(r.inicio(), r.fin()).toMinutes(), r.precio(), r.estado().name());
        }
    }

    record BloqueoRequest(Long consolaId, @NotBlank String inicio, @NotBlank String fin,
                          @NotBlank @Size(max = 120) String motivo) {}

    record BloqueoResponse(long id, Long consolaId, OffsetDateTime inicio, OffsetDateTime fin, String motivo) {
        static BloqueoResponse de(BloqueoVista b) {
            return new BloqueoResponse(b.id(), b.consolaId(), FechasTienda.enZona(b.inicio()),
                    FechasTienda.enZona(b.fin()), b.motivo());
        }
    }

    record DiaResponse(LocalDate fecha, List<ReservaResponse> reservas, List<BloqueoResponse> bloqueos) {}

    record RechazoRequest(@NotBlank @Size(max = 500) String motivo) {}
}

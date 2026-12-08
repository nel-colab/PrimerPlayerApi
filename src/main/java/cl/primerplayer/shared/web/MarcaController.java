package cl.primerplayer.shared.web;

import java.util.List;
import java.util.stream.Stream;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import cl.primerplayer.shared.api.Marca;
import cl.primerplayer.shared.api.ModoDemo;
import cl.primerplayer.shared.api.Rol;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** Identidad de la tienda y modo demostración (público, sin token): el frontend se arma con esto al iniciar. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Marca (público)")
class MarcaController {

    private final Marca marca;
    private final ModoDemo demo;

    /**
     * @param demo {@code null} si la tienda no está en modo demostración
     */
    record MarcaResponse(String nombre, String direccion, String ciudad, String region, String dominio,
                         String whatsappUrl, String instagramUrl, String tiktokUrl, String colorPrimario,
                         String colorAcento, String logoUrl, String logoLetrasUrl, DemoResponse demo) {}

    /** @param cuentas una cuenta de prueba por rol, con su contraseña (pública a propósito en una demo) */
    record DemoResponse(List<CuentaDemo> cuentas) {}

    /** @param rol nombre del rol en el frontend ({@code admin}, {@code vendedor}, {@code disenador}, {@code usuario}) */
    record CuentaDemo(String rol, String email, String password) {}

    @GetMapping("/marca")
    @Operation(summary = "Identidad de la tienda (nombre, contacto, redes, colores, logos) y cuentas de la demo",
            description = "Los campos de redes vienen vacíos cuando la tienda no los usa. `demo` solo viene cuando la "
                    + "tienda está en modo demostración.")
    ResponseEntity<MarcaResponse> marca() {
        DemoResponse datosDemo = demo.activo()
                ? new DemoResponse(Stream.of(Rol.ADMIN, Rol.VENDEDOR, Rol.DISENADOR, Rol.CLIENTE)
                        .map(r -> new CuentaDemo(r.frontend(), demo.correo(r), demo.password())).toList())
                : null;
        MarcaResponse body = new MarcaResponse(marca.nombre(), marca.direccion(), marca.ciudad(), marca.region(),
                marca.dominio(), marca.whatsappUrl(), marca.instagramUrl(), marca.tiktokUrl(), marca.colorPrimario(),
                marca.colorAcento(), marca.logoUrl(), marca.logoLetrasUrl(), datosDemo);
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(java.time.Duration.ofMinutes(5)).cachePublic())
                .body(body);
    }
}

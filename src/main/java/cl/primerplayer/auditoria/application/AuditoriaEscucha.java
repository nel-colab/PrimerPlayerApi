package cl.primerplayer.auditoria.application;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import cl.primerplayer.auditoria.infrastructure.AuditoriaRepositorio;
import cl.primerplayer.catalogo.events.MaestroCatalogoCambiado;
import cl.primerplayer.identidad.events.UsuarioAdministrado;
import cl.primerplayer.ventas.events.ReembolsoRegistrado;
import lombok.RequiredArgsConstructor;

/** Escribe la auditoría a partir de eventos de dominio (después del commit de quien actuó; outbox de Modulith). */
@Component
@RequiredArgsConstructor
class AuditoriaEscucha {

    private final AuditoriaRepositorio auditoria;

    @ApplicationModuleListener
    void usuarioAdministrado(UsuarioAdministrado e) {
        auditoria.registrar(e.ocurridoEn(), e.actorId(), e.accion(), "usuario", String.valueOf(e.usuarioId()),
                e.antes(), e.despues());
    }

    @ApplicationModuleListener
    void maestroCatalogoCambiado(MaestroCatalogoCambiado e) {
        auditoria.registrar(e.ocurridoEn(), e.actorId(), e.accion(), e.entidad(), String.valueOf(e.entidadId()),
                e.antes(), e.despues());
    }

    /** Reembolso o cambio presencial: queda el detalle completo (ítems, montos, medio, venta de cambio). */
    @ApplicationModuleListener
    void reembolsoRegistrado(ReembolsoRegistrado e) {
        auditoria.registrar(e.ocurridoEn(), e.actorId(),
                "CAMBIO".equals(e.tipo()) ? "CAMBIO_REGISTRADO" : "REEMBOLSO_REGISTRADO", "reembolso", e.codigo(),
                null, e.detalle());
    }
}

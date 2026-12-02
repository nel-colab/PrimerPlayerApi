package cl.primerplayer.eventos.api;

import org.springframework.http.HttpStatus;

import cl.primerplayer.shared.api.ExcepcionNegocio;

/** Errores del arriendo de consolas. Los {@code code} son contrato con el frontend. */
public final class ArriendoExceptions {
    private ArriendoExceptions() {}

    /** 409 {@code rental-slot-taken}: la consola ya está reservada o bloqueada en ese horario. */
    public static class HorarioOcupado extends ExcepcionNegocio {
        public HorarioOcupado() {
            super("rental-slot-taken", HttpStatus.CONFLICT, "Ese horario ya no está disponible para esa consola.");
        }
    }

    /** 409 {@code rental-not-cancellable}: ya estaba cancelada o ya empezó. */
    public static class NoCancelable extends ExcepcionNegocio {
        public NoCancelable() {
            super("rental-not-cancellable", HttpStatus.CONFLICT, "La reserva ya fue cancelada o ya empezó.");
        }
    }

    /** 409 {@code console-not-pending}: la consola no espera revisión. */
    public static class ConsolaNoPendiente extends ExcepcionNegocio {
        public ConsolaNoPendiente() {
            super("console-not-pending", HttpStatus.CONFLICT, "La consola no está pendiente de aprobación.");
        }
    }

    /** 409 {@code console-name-taken}. */
    public static class NombreRepetido extends ExcepcionNegocio {
        public NombreRepetido() {
            super("console-name-taken", HttpStatus.CONFLICT, "Ya existe una consola con ese nombre.");
        }
    }
}

package cl.primerplayer.concursos.api;

import cl.primerplayer.concursos.events.Animacion;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Animación con que se muestra el resultado. Solo cambia el dibujo: el sorteo es el mismo para todas. */
@Getter
@RequiredArgsConstructor
public enum Tematica {

    PATOS(new Animacion("pato", "patos", "carrera")),
    MAZMORRA(new Animacion("aventurero", "aventureros", "mazmorra")),
    KARTS(new Animacion("kart", "karts", "carrera")),
    TORRE(new Animacion("saltarín", "saltarines", "torre"));

    private final Animacion animacion;
}

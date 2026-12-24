package cl.primerplayer.concursos.api;

import java.time.Instant;

/** Lo que define el ADMIN antes de publicar. */
public record DatosConcurso(String titulo, String descripcion, String premio, long premioValor, String premioImagenUrl,
                            long productoId, String bases, int ganadores, Instant iniciaEn, Instant cierraEn,
                            Instant sorteoEn, Tematica tematica) {}

package cl.primerplayer.inicio.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import cl.primerplayer.inicio.application.port.out.BannerRepositorio.FilaBanner;
import cl.primerplayer.inicio.application.port.out.BannerRepositorio.NuevoBanner;

/** Puerto de salida: persistencia de banners (incluye sus columnas de aprobación). */
public interface BannerRepositorio extends ContenidoInicioRepositorio<NuevoBanner, FilaBanner> {

    /** Vigentes en {@code ahora} ({@code inicio <= ahora < termino}) y aprobados, por orden e id. */
    List<FilaBanner> vigentes(Instant ahora);

    record NuevoBanner(String titulo, UUID imagenId, String url, Instant inicio, Instant termino, int orden)
            implements Datos {}

    record FilaBanner(long id, String titulo, UUID imagenId, String url, Instant inicio, Instant termino, int orden)
            implements Fila {}
}

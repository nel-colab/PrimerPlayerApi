package cl.primerplayer.concursos.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import cl.primerplayer.concursos.api.AdministrarConcursosUseCase.Contacto;
import cl.primerplayer.concursos.api.ConcursoVista;
import cl.primerplayer.concursos.api.ConcursoVista.EstadoConcurso;
import cl.primerplayer.concursos.api.DatosConcurso;
import cl.primerplayer.concursos.domain.Cadena.Cabeza;
import cl.primerplayer.concursos.domain.Cadena.Eslabon;
import cl.primerplayer.concursos.domain.Sorteo.Boleto;
import cl.primerplayer.concursos.domain.Sorteo.Lugar;

/** Puerto de salida. La base (V32) rechaza lo que no corresponda aunque este puerto lo pida. */
public interface ConcursoRepositorio {

    String siguienteCodigo(int anio);

    long insertar(String codigo, DatosConcurso d, String productoNombre, long productoPrecio, long adminId, Instant ahora);

    /** @return {@code false} si ya no es un borrador */
    boolean actualizar(long id, DatosConcurso d, String productoNombre, long productoPrecio, Instant ahora);

    boolean eliminarBorrador(long id);

    boolean publicar(long id, long ronda, String reglas, String huellaReglas, long adminId, Instant ahora);

    /** @return {@code false} si no está publicado o ya tiene boletos */
    boolean cancelar(long id, Instant ahora);

    boolean productoEnConcurso(long productoId);

    Optional<ConcursoVista> porId(long id);

    Optional<ConcursoVista> porCodigo(String codigo);

    /** Bloquea la fila hasta el fin de la transacción: serializa emisión, cierre y sorteo del mismo concurso. */
    Optional<ConcursoVista> bloquear(long id);

    List<ConcursoVista> todos();

    List<Long> idsEn(EstadoConcurso estado);

    // ---------- boletos ----------

    Cabeza cabeza(long concursoId, String huellaReglas);

    int ultimoBoleto(long concursoId);

    /** Boletos por línea de venta, incluidos los anulados. */
    Map<Long, List<BoletoItem>> porItem(long concursoId);

    void agregar(long concursoId, List<Eslabon> eslabones);

    Participante participante(long concursoId, Long clienteId, Long pedidoId, Instant ahora);

    /** Vigentes, en orden de número. */
    List<Boleto> vigentes(long concursoId);

    List<Eslabon> registro(long concursoId);

    void cerrar(long id, long rondaFinal, int total, String huellaLista, Instant ahora);

    void guardarResultado(long id, List<Lugar> lugares, String numero, String firma, Instant ahora);

    // ---------- personas ----------

    List<BoletosDe> deCliente(long clienteId);

    List<BoletosDe> dePedido(long pedidoId);

    void contacto(long participanteId, Contacto c, long vendedorId, Instant ahora);

    /** Dueño de cada participante del resultado, por código público. */
    Map<String, Dueno> duenos(long concursoId);

    record BoletoItem(int boleto, int unidad, Participante participante, boolean anulado) {}

    record Participante(long id, String codigo) {}

    record BoletosDe(long concursoId, Participante participante, List<Integer> boletos, boolean identificado) {}

    /** @param contacto solo ventas de mostrador identificadas */
    record Dueno(Long clienteId, String codigoVenta, Contacto contacto) {}
}

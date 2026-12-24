package cl.primerplayer.concursos.api;

import java.time.Instant;
import java.util.List;

/**
 * Lo que puede hacer la tienda. No existe forma de sortear, elegir un ganador, agregar un boleto ni cambiar un concurso
 * publicado: esas operaciones no están en este puerto a propósito.
 */
public interface AdministrarConcursosUseCase {

    List<ConcursoVista> listar();

    /** @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si no existe */
    ConcursoVista obtener(long id);

    ConcursoVista crear(DatosConcurso datos, long adminId);

    /** @throws ConcursoException {@code contest-not-editable} si ya no es un borrador */
    ConcursoVista editar(long id, DatosConcurso datos);

    /** Borra un borrador. @throws ConcursoException {@code contest-not-editable} */
    void eliminar(long id);

    /**
     * Fija las reglas para siempre y compromete la ronda pública que decidirá el sorteo.
     *
     * @throws ConcursoException {@code contest-not-editable}, {@code contest-product-busy}
     */
    ConcursoVista publicar(long id, long adminId);

    /** Solo si todavía no hay boletos. @throws ConcursoException {@code contest-not-editable} */
    ConcursoVista cancelar(long id);

    /** Ganadores y suplentes con sus datos de contacto. */
    List<LugarContacto> resultado(long id);

    // ---------- mostrador ----------

    /** Boletos que dio una venta de mostrador, por concurso abierto (vacío si no llevaba ningún sticker en concurso). */
    List<BoletosMostrador> boletosDeVenta(String codigoVenta);

    /**
     * Identifica al comprador de una venta de mostrador. Una sola vez y antes del cierre.
     *
     * @throws ConcursoException {@code contest-contact-exists} si ya estaba identificado
     */
    List<BoletosMostrador> identificar(String codigoVenta, Contacto contacto, long vendedorId);

    record Contacto(String nombre, String correo, String telefono, String rut) {}

    record BoletosMostrador(String concurso, String titulo, String participante, List<Integer> boletos,
                            boolean identificado) {}

    /** @param contacto {@code null} si la venta de mostrador no se identificó: se reclama con la boleta */
    record LugarContacto(int puesto, boolean ganador, int boleto, String participante, String codigoVenta,
                         Contacto contacto, Instant sorteadoEn) {}
}

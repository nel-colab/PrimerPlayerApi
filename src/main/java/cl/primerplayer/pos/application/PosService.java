package cl.primerplayer.pos.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.pagos.api.PagosMostrador;
import cl.primerplayer.pagos.api.PagosMostrador.PagoMostrador;
import cl.primerplayer.pos.api.PosUseCase;
import cl.primerplayer.pos.api.SolicitudReembolso;
import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.shared.api.ValidacionException;
import cl.primerplayer.ventas.api.ConsultarPedidosUseCase;
import cl.primerplayer.ventas.api.PedidoVista;
import cl.primerplayer.ventas.api.ReembolsosUseCase;
import cl.primerplayer.ventas.api.ReembolsosUseCase.NuevoReembolso;
import cl.primerplayer.ventas.api.ReembolsosUseCase.ReembolsoVista;
import cl.primerplayer.ventas.api.ReembolsosUseCase.VentaReembolsable;
import cl.primerplayer.ventas.api.VentaMostradorUseCase;
import cl.primerplayer.ventas.api.VentaWebUseCase.LineaCarrito;
import cl.primerplayer.ventas.api.VentaWebUseCase.ValidacionCarrito;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class PosService implements PosUseCase {

    private final VentaMostradorUseCase ventas;
    private final PagosMostrador pagos;
    private final ConsultarPedidosUseCase pedidos;
    private final ReembolsosUseCase reembolsos;

    @Override
    public ValidacionCarrito validar(List<LineaCarrito> lineas) {
        return ventas.validar(lineas);
    }

    /** Una sola transacción: si un pago no cuadra, no se descuenta stock ni se crea la venta. */
    @Override
    @Transactional
    public PedidoVista vender(long vendedorId, List<LineaCarrito> lineas, List<PagoMostrador> listaPagos,
                             boolean confirmarVueltoDistinto, UUID idempotencyKey) {
        var venta = ventas.crear(vendedorId, lineas, idempotencyKey, hash(lineas, listaPagos));
        if (!venta.existente()) {   // un reintento con la misma clave no registra los pagos dos veces
            pagos.registrar(venta.id(), venta.total(), listaPagos, confirmarVueltoDistinto);
        }
        return pedidos.porCodigo(venta.codigo());
    }

    @Override
    public PedidoVista anular(String codigo) {
        return ventas.anular(codigo);
    }

    // ---------- reembolsos y cambios ----------

    @Override
    public VentaReembolsable reembolsable(String codigoVenta) {
        return reembolsos.reembolsable(codigoVenta);
    }

    /**
     * Una sola transacción: unidades devueltas, stock y cupos, venta de cambio y su cobro extra. Si el cobro no cuadra,
     * no queda nada devuelto ni vendido.
     */
    @Override
    @Transactional
    public ReembolsoVista reembolsar(long vendedorId, SolicitudReembolso s, UUID idempotencyKey) {
        String hash = hash(s);
        var previo = reembolsos.previo(idempotencyKey, hash);
        if (previo.isPresent()) {   // reintento: no se devuelve dos veces
            return previo.get();
        }
        if (s.cambio().isEmpty() && !s.pagos().isEmpty()) {
            throw new ValidacionException("cambio.pagos", "Los pagos solo van con un cambio por productos.");
        }
        var r = reembolsos.registrar(new NuevoReembolso(vendedorId, s.codigoVenta(), s.lineas(), s.motivo(),
                s.medio(), s.referencia(), s.cambio(), idempotencyKey, hash));
        if (r.ventaCambioId() != null) {
            pagos.registrarCambio(r.ventaCambioId(), r.totalCambio(), r.montoCambio(), s.pagos(),
                    s.confirmarVueltoDistinto());
        }
        return r;
    }

    @Override
    public ReembolsoVista reembolso(String codigo) {
        return reembolsos.porCodigo(codigo);
    }

    @Override
    public List<ReembolsoVista> reembolsosDelDia(LocalDate fecha) {
        return reembolsos.entre(fecha.atStartOfDay(FechasTienda.ZONA).toInstant(),
                fecha.plusDays(1).atStartOfDay(FechasTienda.ZONA).toInstant());
    }

    /** SHA-256 del reembolso completo (misma clave con otro cuerpo → idempotency-conflict). */
    static String hash(SolicitudReembolso s) {
        String canonico = String.join("|",
                Objects.toString(s.codigoVenta(), ""),
                s.lineas().stream().map(l -> l.tipo() + ":" + l.itemId() + ":" + l.cantidad() + ":" + l.danado())
                        .sorted().collect(Collectors.joining(",")),
                Objects.toString(s.motivo(), ""), Objects.toString(s.medio(), ""), Objects.toString(s.referencia(), ""),
                String.valueOf(s.confirmarVueltoDistinto()),
                hash(s.cambio(), s.pagos()));
        return sha256(canonico);
    }

    /** SHA-256 de líneas + pagos: misma clave con otra venta (o con otros pagos) → idempotency-conflict. */
    static String hash(List<LineaCarrito> lineas, List<PagoMostrador> pagos) {
        String canonico = Stream.concat(
                lineas.stream().map(l -> l.tipo() + ":" + l.itemId() + ":" + l.cantidad()).sorted(),
                (pagos == null ? List.<PagoMostrador>of() : pagos).stream().map(p -> String.join(":", p.metodo(),
                        String.valueOf(p.monto()), Objects.toString(p.numeroBoleta(), ""),
                        Objects.toString(p.comprobanteId(), ""), Objects.toString(p.cartaCodigo(), ""),
                        Objects.toString(p.cartaValor(), ""), Objects.toString(p.efectivoRecibido(), ""),
                        Objects.toString(p.vueltoEntregado(), ""))))
                .collect(Collectors.joining("|"));
        return sha256(canonico);
    }

    private static String sha256(String canonico) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(canonico.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

package cl.primerplayer.catalogo.application;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.catalogo.api.ConsultarCatalogoPublicoUseCase;
import cl.primerplayer.catalogo.api.Oferta;
import cl.primerplayer.catalogo.api.ProductoPublico;
import cl.primerplayer.catalogo.application.port.out.CatalogoPublicoRepositorio;
import cl.primerplayer.shared.api.Pagina;
import cl.primerplayer.shared.api.RecursoNoEncontradoException;
import cl.primerplayer.shared.api.ValidacionException;

/**
 * Catálogo público. Todo lo que devuelve lleva el descuento vigente aplicado: {@code precio} es el que se cobra (web y
 * mostrador, que leen {@link #visibles}) y {@code oferta} trae el precio normal para mostrarlo tachado.
 */
@Service
class CatalogoPublicoService implements ConsultarCatalogoPublicoUseCase {

    private final CatalogoPublicoRepositorio catalogo;
    private final Function<Collection<Long>, Map<Long, Oferta>> ofertasVigentes;

    @Autowired
    CatalogoPublicoService(CatalogoPublicoRepositorio catalogo, DescuentosService descuentos) {
        this(catalogo, descuentos::vigentes);
    }

    /** Sin descuentos (pruebas). */
    CatalogoPublicoService(CatalogoPublicoRepositorio catalogo) {
        this(catalogo, ids -> Map.of());
    }

    CatalogoPublicoService(CatalogoPublicoRepositorio catalogo,
                           Function<Collection<Long>, Map<Long, Oferta>> ofertasVigentes) {
        this.catalogo = catalogo;
        this.ofertasVigentes = ofertasVigentes;
    }

    @Override
    @Transactional(readOnly = true)
    public ResultadoCatalogo buscar(FiltroCatalogo filtro) {
        ResultadoCatalogo r = catalogo.buscar(filtro);
        Pagina<ProductoPublico> p = r.pagina();
        return new ResultadoCatalogo(Pagina.de(conOfertas(p.content()), p.page(), p.size(), p.totalElements()),
                r.facetas());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductoPublico> destacados(int limite) {
        validarLimite(limite, MAX_DESTACADOS);
        return conOfertas(catalogo.masPopulares(limite));
    }

    @Override
    @Transactional(readOnly = true)
    public ProductoPublico obtener(long id) {
        return catalogo.visible(id).map(p -> conOfertas(List.of(p)).getFirst())
                .orElseThrow(CatalogoPublicoService::noDisponible);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, ProductoPublico> visibles(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return conOfertas(catalogo.visibles(ids)).stream()
                .collect(java.util.stream.Collectors.toUnmodifiableMap(ProductoPublico::id, p -> p));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductoPublico> relacionados(long id, int limite) {
        validarLimite(limite, MAX_RELACIONADOS);
        if (catalogo.visible(id).isEmpty()) {
            throw noDisponible();
        }
        return conOfertas(catalogo.relacionados(id, limite));
    }

    /** Una consulta para toda la lista: aplica el descuento vigente de cada producto. */
    private List<ProductoPublico> conOfertas(List<ProductoPublico> productos) {
        if (productos.isEmpty()) {
            return productos;
        }
        Map<Long, Oferta> ofertas = ofertasVigentes.apply(productos.stream().map(ProductoPublico::id).toList());
        if (ofertas.isEmpty()) {
            return productos;
        }
        return productos.stream().map(p -> {
            Oferta o = ofertas.get(p.id());
            return o == null ? p : p.conOferta(o);
        }).toList();
    }

    private static void validarLimite(int limite, int maximo) {
        if (limite < 1 || limite > maximo) {
            throw new ValidacionException("limit", "Debe estar entre 1 y " + maximo + ".");
        }
    }

    private static RecursoNoEncontradoException noDisponible() {
        return new RecursoNoEncontradoException("El producto no existe o no está disponible.");
    }
}

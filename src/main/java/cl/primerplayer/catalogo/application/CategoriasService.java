package cl.primerplayer.catalogo.application;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.catalogo.api.ConsultarCategoriasUseCase;
import cl.primerplayer.catalogo.application.port.out.MaestrosCatalogoRepositorio;
import cl.primerplayer.catalogo.application.port.out.MaestrosCatalogoRepositorio.FilaEnUso;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class CategoriasService implements ConsultarCategoriasUseCase {

    /** De más productos a menos; a igual cantidad, alfabético. */
    private static final Comparator<ValorEnUso> POR_CANTIDAD =
            Comparator.comparingLong(ValorEnUso::cantidad).reversed().thenComparing(ValorEnUso::valor);

    private final MaestrosCatalogoRepositorio maestros;

    @Override
    @Transactional(readOnly = true)
    public List<NodoCategoria> arbol() {
        return maestros.arbolCategorias();
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> franquicias() {
        return maestros.franquicias();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TipoProducto> tipos() {
        return maestros.tiposProducto();
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> editoriales() {
        return maestros.editoriales();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoriaEnUso> menu() {
        Map<String, List<FilaEnUso>> porCategoria = new LinkedHashMap<>();
        for (FilaEnUso fila : maestros.productosEnUso()) {
            porCategoria.computeIfAbsent(fila.slug(), s -> new ArrayList<>()).add(fila);
        }
        return porCategoria.values().stream().map(CategoriasService::categoria).toList();
    }

    private static CategoriaEnUso categoria(List<FilaEnUso> filas) {
        FilaEnUso primera = filas.getFirst();
        Map<String, List<FilaEnUso>> porFranquicia = new LinkedHashMap<>();
        for (FilaEnUso fila : filas) {
            if (fila.franquicia() != null) {
                porFranquicia.computeIfAbsent(fila.franquicia(), f -> new ArrayList<>()).add(fila);
            }
        }
        List<FranquiciaEnUso> franquicias = porFranquicia.entrySet().stream()
                .map(e -> new FranquiciaEnUso(e.getKey(), total(e.getValue()), valores(e.getValue(), FilaEnUso::tipo)))
                .sorted(Comparator.comparingLong(FranquiciaEnUso::cantidad).reversed()
                        .thenComparing(FranquiciaEnUso::valor))
                .toList();
        return new CategoriaEnUso(primera.slug(), primera.titulo(), total(filas), franquicias,
                valores(filas, FilaEnUso::tipo), valores(filas, FilaEnUso::plataforma), valores(filas, FilaEnUso::marca));
    }

    private static long total(List<FilaEnUso> filas) {
        return filas.stream().mapToLong(FilaEnUso::cantidad).sum();
    }

    /** Suma la cantidad de cada valor no nulo de la dimensión. */
    private static List<ValorEnUso> valores(List<FilaEnUso> filas, Function<FilaEnUso, String> dimension) {
        Map<String, Long> suma = new LinkedHashMap<>();
        for (FilaEnUso fila : filas) {
            String valor = dimension.apply(fila);
            if (valor != null) suma.merge(valor, fila.cantidad(), Long::sum);
        }
        return suma.entrySet().stream().map(e -> new ValorEnUso(e.getKey(), e.getValue())).sorted(POR_CANTIDAD).toList();
    }
}

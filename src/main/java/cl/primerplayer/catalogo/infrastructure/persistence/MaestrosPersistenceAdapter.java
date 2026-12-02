package cl.primerplayer.catalogo.infrastructure.persistence;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import cl.primerplayer.catalogo.api.ConsultarCategoriasUseCase.NodoCategoria;
import cl.primerplayer.catalogo.api.ConsultarCategoriasUseCase.TipoProducto;
import cl.primerplayer.catalogo.application.port.out.MaestrosCatalogoRepositorio;
import cl.primerplayer.catalogo.application.port.out.MaestrosCatalogoRepositorio.FilaEnUso;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class MaestrosPersistenceAdapter implements MaestrosCatalogoRepositorio {

    private final CategoriaJpaRepository categorias;
    private final FranquiciaJpaRepository franquicias;

    /**
     * Lo que ve la tienda: publicados (implica aprobados), no eliminados y con stock ({@code producto.stock} es el
     * total de las variantes). Los textos vacíos cuentan como sin valor.
     */
    private static final String PRODUCTOS_EN_USO = """
            SELECT c.slug, c.titulo, f.nombre AS franquicia,
                   NULLIF(btrim(p.tipo), '') AS tipo, NULLIF(btrim(p.plataforma), '') AS plataforma,
                   NULLIF(btrim(p.marca), '') AS marca, count(*) AS cantidad
            FROM producto p
            JOIN categoria c ON c.id = p.categoria_id
            LEFT JOIN franquicia f ON f.id = p.franquicia_id
            WHERE p.publicado AND p.eliminado_en IS NULL AND p.stock > 0
            GROUP BY c.id, c.slug, c.titulo, c.orden, 3, 4, 5, 6
            ORDER BY c.orden, c.id
            """;

    private final JdbcTemplate jdbc;

    @Override
    public Optional<Boolean> categoriaEsHoja(String slug) {
        return categorias.findBySlug(slug).map(CategoriaEntity::isEsHoja);
    }

    @Override
    public boolean existeFranquicia(String nombre) {
        return franquicias.findByNombreIgnoreCase(nombre).isPresent();
    }

    @Override
    public List<NodoCategoria> arbolCategorias() {
        List<CategoriaEntity> todas = categorias.findAll(Sort.by("orden", "id"));
        Map<Short, List<CategoriaEntity>> hijos = todas.stream().filter(c -> c.getParentId() != null)
                .collect(Collectors.groupingBy(CategoriaEntity::getParentId));
        return todas.stream().filter(c -> c.getParentId() == null).map(c -> nodo(c, hijos)).toList();
    }

    private static NodoCategoria nodo(CategoriaEntity c, Map<Short, List<CategoriaEntity>> hijos) {
        List<NodoCategoria> sub = hijos.getOrDefault(c.getId(), List.of()).stream()
                .sorted(Comparator.comparingInt(CategoriaEntity::getOrden))
                .map(h -> nodo(h, hijos)).toList();
        return new NodoCategoria(c.getSlug(), c.getTitulo(), c.isEsHoja(), sub);
    }

    @Override
    public List<String> franquicias() {
        return franquicias.findAll(Sort.by("nombre")).stream().map(FranquiciaEntity::getNombre).toList();
    }

    @Override
    public List<FilaEnUso> productosEnUso() {
        return jdbc.query(PRODUCTOS_EN_USO, (rs, n) -> new FilaEnUso(rs.getString("slug"), rs.getString("titulo"),
                rs.getString("franquicia"), rs.getString("tipo"), rs.getString("plataforma"), rs.getString("marca"),
                rs.getLong("cantidad")));
    }

    private static final String TIPOS = """
            SELECT c.slug, t.valor, t.nombre, f.nombre AS franquicia, e.nombre AS editorial, t.orden
            FROM tipo_producto t
            JOIN categoria c ON c.id = t.categoria_id
            LEFT JOIN franquicia f ON f.id = t.franquicia_id
            LEFT JOIN editorial e ON e.id = t.editorial_id
            """;

    @Override
    public List<TipoProducto> tiposProducto() {
        return jdbc.query(TIPOS + " ORDER BY c.orden, c.id, t.orden, lower(t.nombre), t.id",
                (rs, n) -> tipoProducto(rs));
    }

    @Override
    public Optional<TipoProducto> tipoProducto(String categoriaSlug, String texto) {
        // Primero por valor: si un nombre coincide con el valor de otro tipo, manda el valor.
        return jdbc.query(TIPOS + """
                 WHERE c.slug = ? AND (lower(t.valor) = lower(btrim(?)) OR lower(t.nombre) = lower(btrim(?)))
                 ORDER BY (lower(t.valor) = lower(btrim(?))) DESC
                 LIMIT 1
                """, (rs, n) -> tipoProducto(rs), categoriaSlug, texto, texto, texto).stream().findFirst();
    }

    @Override
    public List<String> editoriales() {
        return jdbc.queryForList("SELECT nombre FROM editorial ORDER BY lower(nombre), id", String.class);
    }

    private static TipoProducto tipoProducto(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new TipoProducto(rs.getString("slug"), rs.getString("valor"), rs.getString("nombre"),
                rs.getString("franquicia"), rs.getString("editorial"), rs.getInt("orden"));
    }
}

package cl.primerplayer.catalogo.infrastructure.persistence;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import cl.primerplayer.catalogo.api.DatosProducto.DatosVariante;
import cl.primerplayer.shared.api.ValidacionException;
import lombok.RequiredArgsConstructor;

/**
 * Variantes de producto ({@code producto_variante}). Catálogo escribe nombre, código y orden; el stock lo escribe solo
 * {@code inventario} (aquí se lee). Toda variante nace con stock 0.
 */
@Component
@RequiredArgsConstructor
class VariantesJdbc {

    private final JdbcTemplate jdbc;

    /** Variantes activas de cada producto, por orden. */
    Map<Long, List<DatosVariante>> activas(Collection<Long> productoIds) {
        Map<Long, List<DatosVariante>> r = new HashMap<>();
        if (productoIds.isEmpty()) {
            return r;
        }
        jdbc.query("""
                SELECT id, producto_id, nombre, codigo_barras, stock FROM producto_variante
                WHERE producto_id = ANY(?) AND eliminado_en IS NULL ORDER BY producto_id, orden, id""",
                rs -> {
                    r.computeIfAbsent(rs.getLong("producto_id"), k -> new ArrayList<>())
                            .add(new DatosVariante(rs.getLong("id"), rs.getString("nombre"),
                                    rs.getString("codigo_barras"), rs.getInt("stock")));
                }, (Object) productoIds.toArray(Long[]::new));
        return r;
    }

    /** Productos activos con una variante activa que tiene ese código de barras propio. */
    List<Long> productosConCodigo(String codigo) {
        return jdbc.queryForList("""
                SELECT DISTINCT v.producto_id FROM producto_variante v JOIN producto p ON p.id = v.producto_id
                WHERE v.codigo_barras = ? AND v.eliminado_en IS NULL AND p.eliminado_en IS NULL""", Long.class, codigo);
    }

    /**
     * Deja las variantes del producto como en {@code deseadas} (en ese orden): renombra las que vienen con id, crea
     * las nuevas (stock 0) y elimina las que ya no están, siempre que no tengan stock.
     */
    void sincronizar(long productoId, List<DatosVariante> deseadas) {
        Map<Long, DatosVariante> actuales = new LinkedHashMap<>();
        activas(List.of(productoId)).getOrDefault(productoId, List.of()).forEach(v -> actuales.put(v.id(), v));
        Set<Long> pedidas = deseadas.stream().map(DatosVariante::id).filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        for (Long id : pedidas) {
            if (!actuales.containsKey(id)) {
                throw new ValidacionException("variantes", "La variante " + id + " no es de este producto.");
            }
        }
        try {
            for (DatosVariante v : actuales.values()) {
                if (!pedidas.contains(v.id())) {
                    if (v.stock() > 0) {
                        throw new ValidacionException("variantes", "«" + (v.nombre() == null ? "La variante" : v.nombre())
                                + "» todavía tiene " + v.stock() + " en stock: déjalo en 0 antes de quitarla.");
                    }
                    jdbc.update("UPDATE producto_variante SET eliminado_en = now(), actualizado_en = now() WHERE id = ?",
                            v.id());
                }
            }
            // Primero se liberan los nombres (evita choques al intercambiar nombres entre variantes)
            for (DatosVariante v : deseadas) {
                if (v.id() != null) {
                    jdbc.update("UPDATE producto_variante SET nombre = ?, codigo_barras = NULL WHERE id = ?",
                            "~" + v.id(), v.id());
                }
            }
            short orden = 0;
            for (DatosVariante v : deseadas) {
                if (v.id() != null) {
                    jdbc.update("""
                            UPDATE producto_variante SET nombre = ?, codigo_barras = ?, orden = ?, actualizado_en = now()
                            WHERE id = ?""", v.nombre(), v.codigoBarras(), orden, v.id());
                } else {
                    jdbc.update("INSERT INTO producto_variante (producto_id, nombre, codigo_barras, orden) VALUES (?, ?, ?, ?)",
                            productoId, v.nombre(), v.codigoBarras(), orden);
                }
                orden++;
            }
        } catch (DataIntegrityViolationException ex) {
            String msg = String.valueOf(ex.getMostSpecificCause().getMessage());
            if (msg.contains("uq_variante_codigo")) {
                throw new ValidacionException("variantes", "Uno de los códigos de barras ya lo usa otra variante.");
            }
            if (msg.contains("uq_variante_nombre") || msg.contains("uq_variante_unica")) {
                throw new ValidacionException("variantes", "Hay variantes con el mismo nombre.");
            }
            throw ex;
        }
    }
}

package cl.primerplayer.inicio.application;

import cl.primerplayer.shared.api.ValidacionException;

/**
 * Enlaces del inicio: solo rutas de la propia tienda. Empiezan por {@code /}, sin {@code //} inicial (otro dominio),
 * sin espacios ni {@code \}; máx. {@value #MAX_URL} caracteres. Se permite query string
 * ({@code /catalogo/tcg?franquicia=Pokémon}).
 */
final class RutasInternas {

    static final int MAX_URL = 300;

    private RutasInternas() {}

    /** @return la ruta sin espacios alrededor, o {@code null} si viene vacía */
    static String normalizar(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String u = url.strip();
        boolean valida = u.length() <= MAX_URL && u.startsWith("/") && !u.startsWith("//")
                && u.chars().noneMatch(c -> Character.isWhitespace(c) || c == '\\');
        if (!valida) {
            throw new ValidacionException("url",
                    "Usa una ruta de la tienda que empiece por /, p. ej. /catalogo/tcg (máx. " + MAX_URL + ").");
        }
        return u;
    }
}

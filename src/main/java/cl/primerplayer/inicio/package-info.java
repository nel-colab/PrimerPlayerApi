/**
 * Módulo inicio: contenido administrable de la página de inicio.
 * <ul>
 *   <li>Banners del carrusel (publicidad, promociones, anuncios): imagen pública, ruta interna opcional y vigencia;
 *   como máximo {@value cl.primerplayer.inicio.api.BannersUseCase#MAX_BANNERS} en total.</li>
 *   <li>Paneles de categoría: título, ruta interna, imagen opcional de un personaje u objeto y el lado en que se
 *   muestra (izquierda o derecha); como máximo {@value cl.primerplayer.inicio.api.PanelesUseCase#MAX_PANELES}.</li>
 * </ul>
 *
 * <p>Arquitectura hexagonal: {@code api} (puertos de entrada), {@code application} (casos de uso + puertos de
 * salida), {@code infrastructure} (JDBC) y {@code web} (REST).
 */
@org.springframework.modulith.ApplicationModule(
    displayName = "Inicio",
    allowedDependencies = { "shared", "media :: api" }
)
package cl.primerplayer.inicio;

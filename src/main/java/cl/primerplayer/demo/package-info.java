/**
 * Módulo demo: convierte la tienda en una demostración cuando {@code pp.demo.activo=true} (plantilla para clientes).
 * <ul>
 *   <li>Carga el dataset ficticio de {@code scripts/db/02-poblar-base.sql} (empaquetado en {@code classpath:demo/}),
 *   igual que una migración: SQL directo sobre todas las tablas, no entidades de otros módulos.</li>
 *   <li>Reemplaza cada imagen por una gris con su resolución recomendada impresa (banners, paneles, productos,
 *   eventos), subida al almacenamiento con {@code media :: api}.</li>
 *   <li>Deja una cuenta de prueba por rol ({@code admin@}, {@code vendedor@}, {@code disenador@}, {@code cliente@}
 *   del dominio de la demo) con la contraseña pública {@code pp.demo.password}.</li>
 * </ul>
 * Sin el modo demo no hace nada: nunca toca una tienda real.
 */
@org.springframework.modulith.ApplicationModule(
    displayName = "Demo",
    allowedDependencies = { "shared", "media :: api" }
)
package cl.primerplayer.demo;

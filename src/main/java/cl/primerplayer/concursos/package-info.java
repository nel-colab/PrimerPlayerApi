/**
 * Módulo concursos: sorteo promocional asociado a un producto (sticker). Cada unidad pagada da un boleto.
 *
 * <p>El ganador NO lo decide la tienda: la lista de boletos se congela, se publica su huella y después se usa el número
 * de una ronda futura de drand (red pública e independiente) comprometida al publicar. No hay probabilidades ni pesos,
 * ni un endpoint para sortear: lo hace una tarea. La base (V32) rechaza cualquier cambio posterior.
 */
@org.springframework.modulith.ApplicationModule(
    displayName = "Concursos",
    allowedDependencies = { "shared", "identidad :: api", "catalogo :: api", "ventas :: api" }
)
package cl.primerplayer.concursos;

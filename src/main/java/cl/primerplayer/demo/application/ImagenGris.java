package cl.primerplayer.demo.application;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

import javax.imageio.ImageIO;

/**
 * Imagen de reemplazo para la demo: gris, con un marco y su resolución escrita al centro ("1600 × 500"), para que
 * quien vea la plantilla sepa qué tamaño de foto subir en cada lugar.
 *
 * <p>El texto se dibuja con trazos (display de 7 segmentos), no con fuentes: la imagen de ejecución
 * ({@code eclipse-temurin:*-jre}) no trae fuentes instaladas y Java no puede escribir texto sin ellas.
 */
public final class ImagenGris {

    private static final Color FONDO = new Color(0x9e, 0x9e, 0x9e);
    private static final Color LINEAS = new Color(0xb4, 0xb4, 0xb4);
    private static final Color TEXTO = new Color(0x4a, 0x4a, 0x4a);

    /** Segmentos encendidos por dígito: a, b, c, d, e, f, g (orden clásico). */
    private static final boolean[][] SEGMENTOS = {
            {true, true, true, true, true, true, false},     // 0
            {false, true, true, false, false, false, false}, // 1
            {true, true, false, true, true, false, true},    // 2
            {true, true, true, true, false, false, true},    // 3
            {false, true, true, false, false, true, true},   // 4
            {true, false, true, true, false, true, true},    // 5
            {true, false, true, true, true, true, true},     // 6
            {true, true, true, false, false, false, false},  // 7
            {true, true, true, true, true, true, true},      // 8
            {true, true, true, true, false, true, true},     // 9
    };

    private ImagenGris() {
    }

    /** PNG de {@code ancho × alto} píxeles con la medida escrita al centro. */
    public static byte[] png(int ancho, int alto) {
        if (ancho < 16 || alto < 16 || ancho > 4000 || alto > 4000) {
            throw new IllegalArgumentException("Medida fuera de rango: " + ancho + "x" + alto);
        }
        BufferedImage img = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(FONDO);
            g.fillRect(0, 0, ancho, alto);
            // Diagonales y marco, como los marcadores de posición clásicos
            g.setColor(LINEAS);
            g.setStroke(new BasicStroke(Math.max(1f, Math.min(ancho, alto) / 200f)));
            g.drawLine(0, 0, ancho, alto);
            g.drawLine(ancho, 0, 0, alto);
            int borde = Math.max(2, Math.min(ancho, alto) / 60);
            g.setStroke(new BasicStroke(borde));
            g.drawRect(borde / 2, borde / 2, ancho - borde, alto - borde);
            escribirMedida(g, ancho + " x " + alto, ancho, alto);
        } finally {
            g.dispose();
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Escribe dígitos, espacios y una "x" (el signo ×) centrados, ocupando a lo más el 70 % del ancho. */
    private static void escribirMedida(Graphics2D g, String texto, int ancho, int alto) {
        // Cada carácter mide 1 de ancho por 1,8 de alto (en unidades u); con 0,4 u de separación
        double anchoTexto = texto.length() * 1.4 - 0.4;
        double u = Math.min(ancho * 0.7 / anchoTexto, alto * 0.35 / 1.8);
        double x = (ancho - anchoTexto * u) / 2;
        double y = (alto - 1.8 * u) / 2;
        float grosor = (float) Math.max(2, u * 0.18);
        g.setColor(TEXTO);
        g.setStroke(new BasicStroke(grosor, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (char c : texto.toCharArray()) {
            if (Character.isDigit(c)) {
                digito(g, SEGMENTOS[c - '0'], x, y, u);
            } else if (c == 'x') {
                g.drawLine((int) (x + u * 0.15), (int) (y + u * 0.65), (int) (x + u * 0.85), (int) (y + u * 1.35));
                g.drawLine((int) (x + u * 0.85), (int) (y + u * 0.65), (int) (x + u * 0.15), (int) (y + u * 1.35));
            }
            x += 1.4 * u;
        }
    }

    private static void digito(Graphics2D g, boolean[] s, double x, double y, double u) {
        int x0 = (int) x;
        int x1 = (int) (x + u);
        int y0 = (int) y;
        int y1 = (int) (y + 0.9 * u);
        int y2 = (int) (y + 1.8 * u);
        if (s[0]) g.drawLine(x0, y0, x1, y0);   // a: arriba
        if (s[1]) g.drawLine(x1, y0, x1, y1);   // b: arriba derecha
        if (s[2]) g.drawLine(x1, y1, x1, y2);   // c: abajo derecha
        if (s[3]) g.drawLine(x0, y2, x1, y2);   // d: abajo
        if (s[4]) g.drawLine(x0, y1, x0, y2);   // e: abajo izquierda
        if (s[5]) g.drawLine(x0, y0, x0, y1);   // f: arriba izquierda
        if (s[6]) g.drawLine(x0, y1, x1, y1);   // g: centro
    }
}

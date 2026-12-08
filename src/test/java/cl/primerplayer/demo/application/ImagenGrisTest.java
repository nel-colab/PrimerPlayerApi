package cl.primerplayer.demo.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

class ImagenGrisTest {

    @Test
    void pngDeLaMedidaPedida_grisConTextoOscuroAlCentro() throws Exception {
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(ImagenGris.png(1600, 500)));

        assertThat(img.getWidth()).isEqualTo(1600);
        assertThat(img.getHeight()).isEqualTo(500);
        assertThat(img.getRGB(40, 250) & 0xFFFFFF).isEqualTo(0x9e9e9e);   // fondo gris
        // Hay trazos oscuros del texto de la medida en la franja central
        boolean hayTexto = false;
        for (int x = 0; x < 1600 && !hayTexto; x += 2) {
            for (int y = 180; y < 320 && !hayTexto; y += 2) {
                hayTexto = (img.getRGB(x, y) & 0xFF) < 0x70;
            }
        }
        assertThat(hayTexto).isTrue();
    }

    @Test
    void funcionaSinFuentesInstaladas_yValidaLaMedida() {
        System.setProperty("java.awt.headless", "true");
        assertThat(ImagenGris.png(800, 800)).isNotEmpty();
        assertThat(ImagenGris.png(90, 60)).isNotEmpty();
        assertThatThrownBy(() -> ImagenGris.png(8, 8)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ImagenGris.png(5000, 10)).isInstanceOf(IllegalArgumentException.class);
    }
}

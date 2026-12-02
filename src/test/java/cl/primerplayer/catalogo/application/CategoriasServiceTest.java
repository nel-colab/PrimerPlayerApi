package cl.primerplayer.catalogo.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import cl.primerplayer.catalogo.api.ConsultarCategoriasUseCase.CategoriaEnUso;
import cl.primerplayer.catalogo.api.ConsultarCategoriasUseCase.FranquiciaEnUso;
import cl.primerplayer.catalogo.api.ConsultarCategoriasUseCase.ValorEnUso;
import cl.primerplayer.catalogo.application.port.out.MaestrosCatalogoRepositorio;
import cl.primerplayer.catalogo.application.port.out.MaestrosCatalogoRepositorio.FilaEnUso;

class CategoriasServiceTest {

    private final MaestrosCatalogoRepositorio repo = mock(MaestrosCatalogoRepositorio.class);
    private final CategoriasService service = new CategoriasService(repo);

    @Test
    void menu_sinProductosConStock_vacio() {
        when(repo.productosEnUso()).thenReturn(List.of());
        assertThat(service.menu()).isEmpty();
    }

    @Test
    void menu_respetaElOrdenDeCategorias_ySumaPorValor_deMasAMenosYLuegoAlfabetico() {
        when(repo.productosEnUso()).thenReturn(List.of(
                new FilaEnUso("tcg", "TCG", "Pokémon", "sobres", null, null, 2),
                new FilaEnUso("tcg", "TCG", "One Piece", "mazos", null, null, 2),
                new FilaEnUso("tcg", "TCG", "Pokémon", "mazos", null, null, 1),
                new FilaEnUso("juegos-de-mesa", "Juegos de mesa", null, "Familiar", null, "Devir", 1),
                new FilaEnUso("juegos-de-mesa", "Juegos de mesa", null, "Estrategia", null, "Asmodee", 1)));

        List<CategoriaEnUso> menu = service.menu();

        assertThat(menu).extracting(CategoriaEnUso::slug).containsExactly("tcg", "juegos-de-mesa");
        CategoriaEnUso tcg = menu.getFirst();
        assertThat(tcg.cantidad()).isEqualTo(5);
        assertThat(tcg.franquicias()).containsExactly(
                new FranquiciaEnUso("Pokémon", 3, List.of(new ValorEnUso("sobres", 2), new ValorEnUso("mazos", 1))),
                new FranquiciaEnUso("One Piece", 2, List.of(new ValorEnUso("mazos", 2))));
        assertThat(tcg.tipos()).containsExactly(new ValorEnUso("mazos", 3), new ValorEnUso("sobres", 2));
        assertThat(tcg.plataformas()).isEmpty();
        assertThat(tcg.marcas()).isEmpty();

        CategoriaEnUso mesa = menu.get(1);
        assertThat(mesa.franquicias()).isEmpty();
        assertThat(mesa.tipos()).containsExactly(new ValorEnUso("Estrategia", 1), new ValorEnUso("Familiar", 1));
        assertThat(mesa.marcas()).containsExactly(new ValorEnUso("Asmodee", 1), new ValorEnUso("Devir", 1));
    }

    @Test
    void menu_franquiciasEmpatadas_alfabetico() {
        when(repo.productosEnUso()).thenReturn(List.of(
                new FilaEnUso("figuras", "Figuras", "Naruto", null, null, null, 1),
                new FilaEnUso("figuras", "Figuras", "Bleach", null, null, null, 1)));

        assertThat(service.menu().getFirst().franquicias()).extracting(FranquiciaEnUso::valor)
                .containsExactly("Bleach", "Naruto");
    }
}

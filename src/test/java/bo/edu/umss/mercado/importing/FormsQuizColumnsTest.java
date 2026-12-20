package bo.edu.umss.mercado.importing;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;

class FormsQuizColumnsTest {
    private static final List<List<String>> TABLE = List.of(
            List.of("Id", "Hora de inicio", "Hora de finalización", "Correo electrónico", "Nombre", "Edad",
                    "Puntos: Edad", "Comentarios: Edad", "Total de puntos", "Puntos: Ciudad", "Ciudad", "Extra real"),
            List.of("1", "46141.1", "46141.2", "a@example.org", "", "25", "0", "", "0", "", "Cochabamba", "x"),
            List.of("2", "46141.3", "46141.4", "b@example.org", "", "30", "", "", "0", "3", "La Paz", ""));

    @Test void emptyAndZeroScoreColumnsAreIgnoredButOtherDataIsNot() {
        Set<Integer> used = Set.of(5, 10);
        assertThat(ImportAdaptationService.ignoredColumns(TABLE, used))
                .containsExactly("Puntos: Edad", "Comentarios: Edad", "Total de puntos");
        // A score with a real value and an unknown filled column stay as extra columns; platform columns never do.
        assertThat(ImportAdaptationService.extraColumns(TABLE, used)).extracting(ImportAdaptationService.ExtraColumn::header)
                .containsExactly("Puntos: Ciudad", "Extra real");
    }

    @Test void zeroOnlyIsIgnoredOnlyForQuizScores() {
        var table = List.of(List.of("Hijos"), List.of("0"), List.of("0"));
        assertThat(ImportAdaptationService.ignoredColumns(table, Set.of())).isEmpty();
        assertThat(ImportAdaptationService.extraColumns(table, Set.of())).hasSize(1);
    }

    @Test void formsPlatformHeadersAreRecognised() {
        for (var h : List.of("Id", "Hora de inicio", "Hora de finalización", "Nombre", "Correo electrónico", "Marca temporal"))
            assertThat(CsvImportService.platformHeader(h)).as(h).isTrue();
        assertThat(CsvImportService.platformHeader("Edad")).isFalse();
    }
}

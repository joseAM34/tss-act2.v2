package bo.edu.umss.mercado.importing;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ExcelExternalDateTest {
    @Test void excelSerialIsReadAsLaPazLocalTime() {
        // 46296.5 = 2026-10-01 12:00 local time.
        assertThat(ImportSuggestions.externalDate("46296.5",true)).isEqualTo("2026-10-01T12:00-04:00");
        assertThat(ImportSuggestions.externalDate("46296.7626255556",true)).startsWith("2026-10-01T18:18:11");
    }
    @Test void isoKeepsItsTextAndSerialsOutsideExcelAreRefused() {
        assertThat(ImportSuggestions.externalDate(" 2026-10-01T12:00:00Z ",false)).isEqualTo("2026-10-01T12:00:00Z");
        assertThatThrownBy(()->ImportSuggestions.externalDate("46296.5",false)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->ImportSuggestions.externalDate("ayer",true)).isInstanceOf(IllegalArgumentException.class);
    }
}

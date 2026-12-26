package bo.edu.umss.mercado.statistics;

import bo.edu.umss.mercado.data.CanonicalJson;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ChiSquareDetailsTest {
    @SuppressWarnings("unchecked") List<Map<String,Object>> cells(Map<String,Object> detail){return (List<Map<String,Object>>)detail.get("cells");}
    @Test void cellContributionsSumToTheExecutedStatisticAndResidualSignsDescribeDirection(){
        var table=StatisticalMath.contingency(new long[][]{{10,20},{20,10}},true,false,.05);String before=CanonicalJson.json(table);
        var detail=ChiSquareDetails.describe(table);assertThat((Double)detail.get("diagnostic_sum")).isCloseTo(((Number)table.get("chi_square")).doubleValue(),within(1e-12));
        var first=cells(detail).getFirst();assertThat(first).containsEntry("expected",15.).containsEntry("difference",-5.);
        assertThat((Double)first.get("contribution")).isCloseTo(25d/15,within(1e-12));assertThat((Double)first.get("pearson_residual")).isCloseTo(-5/Math.sqrt(15),within(1e-12));
        assertThat((Double)cells(detail).get(1).get("pearson_residual")).isPositive();assertThat(detail.get("decision").toString()).contains("Se rechaza H₀");assertThat(CanonicalJson.json(table)).isEqualTo(before);
    }
    @Test void aDiagnosticSumDoesNotAuthorizeInferenceWhenIndependenceIsUndocumented(){
        var table=StatisticalMath.contingency(new long[][]{{10,20},{20,10}},false,false,.05);var detail=ChiSquareDetails.describe(table);
        assertThat(detail).containsEntry("test_executed",false);assertThat(detail.get("diagnostic_sum")).isNotNull();assertThat(detail.get("decision").toString()).contains("Prueba no ejecutada","no se emite una decisión");assertThat(table.get("p")).isNull();assertThat(table.get("chi_square")).isNull();
    }
    @Test void emptyAndZeroMarginCellsHaveNoInventedResidualsAndNonRejectionDoesNotProveIndependence(){
        var empty=ChiSquareDetails.describe(StatisticalMath.contingency(new long[][]{{0,0},{0,0}},true,false,.05));assertThat(empty.get("diagnostic_sum")).isNull();assertThat(empty.get("uncalculated_cells")).isEqualTo(4);assertThat(cells(empty)).allSatisfy(c->assertThat(c.get("pearson_residual")).isNull());
        var withZero=ChiSquareDetails.describe(StatisticalMath.contingency(new long[][]{{10,10},{10,10},{0,0}},true,false,.05));assertThat(withZero.get("uncalculated_cells")).isEqualTo(2);assertThat(withZero.get("diagnostic_sum")).isEqualTo(0.);assertThat(withZero.get("decision").toString()).contains("No se rechaza H₀","no demuestra independencia");assertThat(cells(withZero).getLast().get("contribution")).isNull();
    }
    @Test @SuppressWarnings("unchecked") void curveShowsTheExecutedTestAndIsEmptyWhenItDidNotRun(){
        var table=StatisticalMath.contingency(new long[][]{{10,20},{20,10}},true,false,.05);var curve=ChiSquareDetails.curve(table);
        assertThat(curve).containsEntry("df",1).containsEntry("beyond",false).containsEntry("statistic",table.get("chi_square"));
        assertThat((Double)curve.get("critical")).isCloseTo(3.841458820694,within(1e-9));
        var points=(List<List<Double>>)curve.get("points");
        assertThat(points).allSatisfy(point->assertThat(point).allMatch(Double::isFinite)).isSortedAccordingTo(Comparator.comparing(point->point.getFirst()));
        assertThat(points).anySatisfy(point->assertThat(point.getFirst()).isEqualTo(curve.get("critical")));
        // Densidad conocida de χ² con dos grados de libertad: e^(−x/2) / 2.
        for(var point:(List<List<Double>>)ChiSquareDetails.curve(2,3,.05).get("points"))assertThat(point.get(1)).isCloseTo(Math.exp(-point.getFirst()/2)/2,within(1e-12));
        assertThat(ChiSquareDetails.curve(4,200,.05)).containsEntry("beyond",true).satisfies(far->assertThat((Double)far.get("limit")).isLessThan(30));
        assertThat(ChiSquareDetails.curve(StatisticalMath.contingency(new long[][]{{10,20},{20,10}},false,false,.05))).isEmpty();
    }
    @Test void criticalComparisonUsesRecordedAlphaAndNeverInfersFromBlockedTests(){
        var valid=ChiSquareDetails.comparison(StatisticalMath.contingency(new long[][]{{10,20},{20,10}},true,false,.05));
        assertThat((Double)valid.get("critical")).isCloseTo(3.841458820694,within(1e-9));
        assertThat(valid.get("comparison").toString()).contains(">");
        var blocked=ChiSquareDetails.comparison(StatisticalMath.contingency(new long[][]{{10,20},{20,10}},false,false,.05));
        assertThat(blocked).containsEntry("executed",false).doesNotContainKey("critical");
    }

    @Test
    void pe03EmploymentAndInterestMatchesAllFourDesktopCellDiagnostics() {
        var table = StatisticalMath.contingency(new long[][]{{20, 10}, {10, 20}}, true, false, .05);
        var detail = ChiSquareDetails.describe(table);

        assertThat(cells(detail)).extracting(cell -> cell.get("expected")).containsExactly(15d, 15d, 15d, 15d);
        assertThat(cells(detail)).extracting(cell -> cell.get("difference")).containsExactly(5d, -5d, -5d, 5d);
        assertThat(cells(detail)).allSatisfy(cell ->
                assertThat((Double) cell.get("contribution")).isCloseTo(25d / 15, within(1e-12)));
        assertThat(cells(detail)).extracting(cell -> cell.get("pearson_residual"))
                .containsExactly(5 / Math.sqrt(15), -5 / Math.sqrt(15), -5 / Math.sqrt(15), 5 / Math.sqrt(15));
        assertThat((Double) detail.get("diagnostic_sum")).isCloseTo(20d / 3, within(1e-12));
        assertThat((Double) ChiSquareDetails.comparison(table).get("critical"))
                .isCloseTo(3.841458820694, within(1e-9));
    }

    @Test
    void pe14EmploymentAndInterestLeavesInferenceAbsentWithSmallExpectations() {
        var table = StatisticalMath.contingency(new long[][]{{3, 1}, {2, 2}}, true, false, .05);

        assertThat(table).containsEntry("status", "FRECUENCIAS_INSUFICIENTES")
                .containsEntry("expected", List.of(List.of(2.5, 1.5), List.of(2.5, 1.5)))
                .containsEntry("below_five_count", 4)
                .containsEntry("p", null).containsEntry("cramers_v", null).containsEntry("reject_h0", null);
    }
}

package bo.edu.umss.mercado.statistics;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WorkspaceAutomaticAnalysisTest {
    @Test void ratingUsesExplicitCodesAndExcludesUnknownResponses(){
        var field=Map.of("question_id","satisfaccion_emprendimiento","label","Satisfacción","type","radio","answered",4,
                "distribution",List.of(Map.of("code","SATISFECHO","count",2),Map.of("code","INSATISFECHO","count",1),
                        Map.of("code","NO_SABE","count",1)));
        var summary=WorkspaceAutomaticAnalysis.summarize(Map.of("variables",List.of(field)));
        assertThat(summary.ratings()).singleElement().satisfies(note->assertThat(note.text())
                .contains("3 envíos con puntaje","2,33 de 3","1 envío sin puntaje"));
        assertThat(summary.categorical()).isEmpty();
    }

    @Test void listsOnlyApplicableSignificantCrossesWithDocumentedIndependence(){
        var observed=new long[][]{{30,5},{5,30}};
        var table=StatisticalMath.contingency(observed,true,false,.05);
        var result=Map.of("row_label","Primera","column_label","Segunda","origin","SINTETICO","table",table);
        assertThat(WorkspaceAutomaticAnalysis.association("id",result).text()).contains("V de Cramér","70 pares","sintético");
        table.put("independence_documented",false);
        assertThat(WorkspaceAutomaticAnalysis.association("id",result)).isNull();
    }
}

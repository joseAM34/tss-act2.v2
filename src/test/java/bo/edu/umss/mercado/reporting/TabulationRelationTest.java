package bo.edu.umss.mercado.reporting;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class TabulationRelationTest {
    private static Map<String,Object> field(String id,boolean multiple,String... codes){return MultivariableTabulationTest.category(id,multiple,codes);}
    private static List<Object> valued(Object value){return MultivariableTabulationTest.cell("CON_VALOR",value);}
    private static Map<String,Object> source(List<Map<String,Object>> fields,List<List<List<Object>>> rows){return Map.of("protocol",MultivariableTabulation.PROTOCOL,"dictionary",fields,"rows",rows);}
    private static Map<String,Object> relation(Map<String,Object> source,String... ids){return TabulationRelation.of(new PersonalizedTabulation.Prepared(source,List.of(ids),false),true);}

    /** X marca a A en 6 de 8, Y y Z reparten mitad y mitad; una opción sin respuestas no crea casillas. */
    @SuppressWarnings("unchecked") @Test void theCubeGivesObservedExpectedAndDegreesOfFreedomForThreeQuestions(){
        var rows=new ArrayList<List<List<Object>>>();
        for(int i=0;i<8;i++)rows.add(List.of(valued(i<6?"A":"B"),valued(i%2==0?"P":"Q"),valued(i%4<2?"M":"N")));
        rows.add(List.of(valued("A"),MultivariableTabulationTest.cell("SIN_RESPUESTA",null),valued("M")));
        var result=relation(source(List.of(field("x",false,"A","B","C"),field("y",false,"P","Q"),field("z",false,"M","N")),rows),"x","y","z");
        assertThat((List<Map<String,Object>>)result.get("letters")).extracting(l->l.get("letter")+"="+l.get("label")+" "+l.get("role")).containsExactly("X=x filas","Y=y columnas","Z=z capas");
        var cube=(Map<String,Object>)result.get("cube");
        assertThat(cube).containsEntry("n",8).containsEntry("cells",8).containsEntry("empty",2L).containsEntry("below_five",8L).containsEntry("df",4);
        // Casillas en orden X, Y, Z: 6·4·4/8² para A y 2·4·4/8² para B.
        assertThat((List<Long>)cube.get("observed")).containsExactly(2L,1L,2L,1L,0L,1L,0L,1L);
        assertThat((List<Double>)cube.get("expected")).containsExactly(1.5,1.5,1.5,1.5,.5,.5,.5,.5);
        assertThat((double)cube.get("chi_square")).isCloseTo(4*.25/1.5+4*.25/.5,within(1e-9));
        assertThat((List<Map<String,Object>>)cube.get("dimensions")).extracting(d->d.get("unused")).containsExactly(List.of("C"),List.of(),List.of());
        assertThat((Map<String,Object>)cube.get("curve")).containsEntry("df",4).containsEntry("statistic",cube.get("chi_square"));
        assertThat(result).doesNotContainKey("magnitude");
        // La V de Cramér solo está definida para dos preguntas: √(χ² / (n · 1)) entre x e y.
        assertThat(cube).doesNotContainKey("cramers_v");
        var pair=(Map<String,Object>)relation(source(List.of(field("x",false,"A","B","C"),field("y",false,"P","Q")),rows.stream().map(row->row.subList(0,2)).toList()),"x","y").get("cube");
        assertThat((double)pair.get("cramers_v")).isCloseTo(Math.sqrt((double)pair.get("chi_square")/8),within(1e-9));
    }

    @SuppressWarnings("unchecked") @Test void theGuideOrderPutsTheAmountOnTheLastLetterAndTestsItAcrossCombinations(){
        var rows=new ArrayList<List<List<Object>>>();
        for(int i=0;i<24;i++)rows.add(List.of(valued(i%2==0?"IA":"REDES"),valued(i%4<2?"PROPIOS":"BECA"),valued(i%2==0?i:100+i)));
        var result=relation(source(List.of(field("area",false,"IA","REDES"),field("funding",false,"PROPIOS","BECA"),MultivariableTabulationTest.numeric()),rows),"area","funding","years");
        assertThat((List<Map<String,Object>>)result.get("letters")).extracting(l->l.get("letter")+" "+l.get("role")).containsExactly("X filas","Y columnas","Z promedio");
        assertThat(result).doesNotContainKey("cube");
        assertThat((Map<String,Object>)result.get("magnitude")).containsEntry("related",true).containsEntry("n",24);
    }

    @SuppressWarnings("unchecked") @Test void multipleSelectionSkipsTheoreticalProbabilityAndMixedStrataSkipEverything(){
        var result=relation(MultivariableTabulationTest.source(),"area","funding");
        var cube=(Map<String,Object>)result.get("cube");
        assertThat(cube).containsEntry("multiple",true).containsEntry("n",3).doesNotContainKeys("p","df");
        assertThat((List<Long>)cube.get("observed")).containsExactly(2L,1L,1L,1L,1L,0L);
        var mixed=TabulationRelation.of(new PersonalizedTabulation.Prepared(MultivariableTabulationTest.source(),List.of("area","funding"),false),false);
        assertThat(mixed).containsEntry("available",false).containsKeys("letters","reason").doesNotContainKeys("cube","magnitude");
    }
}

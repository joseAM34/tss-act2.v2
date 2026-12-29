package bo.edu.umss.mercado.reporting;

import bo.edu.umss.mercado.data.CanonicalJson;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class MultivariableTabulationTest {
    static Map<String,Object> category(String id,boolean multiple,String... codes){return Map.of("id",id,"label",id,"numeric",false,"multiple",multiple,"options",Arrays.stream(codes).map(c->Map.of("value",c,"label",c)).toList());}
    static Map<String,Object> numeric(){return Map.of("id","years","label","Antigüedad ficticia","numeric",true,"multiple",false,"unit","años","options",List.of());}
    static Map<String,Object> fourCategories(){return Map.of("protocol",MultivariableTabulation.PROTOCOL,"dictionary",List.of(category("a",false,"A","B"),category("b",false,"A","B"),category("c",false,"A","B"),category("d",true,"A","B")),"rows",List.of(List.of(cell("CON_VALOR","A"),cell("CON_VALOR","B"),cell("CON_VALOR","A"),cell("CON_VALOR",List.of("A","B","A")))));}
    static List<Object> cell(String state,Object value){return Arrays.asList(state,value);}
    static Map<String,Object> encodedDecimals(){var s=new LinkedHashMap<String,Object>();s.put("protocol",MultivariableTabulation.PROTOCOL);s.put("numeric_encoding","DECIMAL_STRING_V1");s.put("dictionary",List.of(category("area",false,"A","B"),numeric()));s.put("rows",List.of(List.of(cell("CON_VALOR","A"),cell("CON_VALOR","1.0")),List.of(cell("CON_VALOR","A"),cell("CON_VALOR","1.0E-7")),List.of(cell("CON_VALOR","B"),cell("CON_VALOR","1.0E21")),List.of(cell("CON_VALOR","B"),cell("CON_VALOR","-0.0")),List.of(cell("CON_VALOR","B"),cell("CON_VALOR","15.25"))));s.put("hash",CanonicalJson.hash(s));return s;}
    static Map<String,Object> source(){return Map.of("protocol",MultivariableTabulation.PROTOCOL,"dictionary",List.of(category("area",true,"A","B","NO_SABE"),category("funding",true,"OWN","STATE"),category("sector",false,"P","Q"),numeric()),"rows",List.of(
        List.of(cell("CON_VALOR",List.of("A","B","A")),cell("CON_VALOR",List.of("OWN","STATE")),cell("CON_VALOR","P"),cell("CON_VALOR",2)),
        List.of(cell("CON_VALOR",List.of("A")),cell("CON_VALOR",List.of("OWN")),cell("CON_VALOR","Q"),cell("CON_VALOR",8)),
        List.of(cell("CON_VALOR",List.of("NO_SABE")),cell("CON_VALOR",List.of("OWN")),cell("CON_VALOR","P"),cell("SIN_RESPUESTA",null)),
        List.of(cell("NO_APLICA",null),cell("CON_VALOR",List.of("OWN")),cell("CON_VALOR","P"),cell("CON_VALOR",100)),
        List.of(cell(null,null),cell("SIN_RESPUESTA",null),cell("CON_VALOR","P"),cell("CON_VALOR",100))));}
    @SuppressWarnings("unchecked") @Test void countsMembershipsWithoutDuplicatingTheGeneralMean(){
        var r=MultivariableTabulation.calculate(source(),List.of("area","funding","years"));
        assertThat(r).containsEntry("eligible_submissions",3).containsEntry("excluded_submissions",2).containsEntry("assignments",6).containsEntry("numeric_n",2).containsEntry("numeric_excluded",1).containsEntry("mean",5.0);
        var cells=(List<Map<String,Object>>)r.get("cells");assertThat(cells).hasSize(6);
        assertThat(cells.getFirst()).containsEntry("frequency",2).containsEntry("mean",5.0).containsEntry("numeric_n",2);
        assertThat(cells.getLast()).containsEntry("frequency",0).containsEntry("mean",null);
        assertThat((Map<String,Object>)r.get("exclusions")).containsEntry("area:NO_APLICA",1).containsEntry("area:ESTADO_NO_REGISTRADO",1).containsEntry("funding:SIN_RESPUESTA",1);
    }
    /** Ejemplo de diez titulados de la guía de análisis exploratorio multivariable: área × financiamiento × antigüedad. */
    @SuppressWarnings("unchecked") @Test void theGuideExampleGivesItsMeansAndOnePointPerSubmission(){
        var sample=List.of(List.of("DATOS","BECA",3),List.of("CIBER","PROPIOS",5),List.of("SOFTWARE","EMPRESA",1),List.of("DATOS","BECA",7),List.of("REDES","CREDITO",2),
            List.of("CIBER","PROPIOS",4),List.of("SOFTWARE","EMPRESA",6),List.of("DATOS","BECA",3),List.of("SOFTWARE","CREDITO",5),List.of("REDES","PROPIOS",2));
        var source=Map.<String,Object>of("protocol",MultivariableTabulation.PROTOCOL,"dictionary",List.of(category("area",false,"DATOS","CIBER","SOFTWARE","REDES"),category("funding",false,"BECA","PROPIOS","EMPRESA","CREDITO"),numeric()),
            "rows",sample.stream().map(row->row.stream().map(value->cell("CON_VALOR",value)).toList()).toList());
        var ids=List.of("area","funding","years");var result=MultivariableTabulation.calculate(source,ids);
        assertThat((double)result.get("mean")).isEqualTo(3.8,within(1e-12));
        var means=new LinkedHashMap<Object,Object>();for(var c:(List<Map<String,Object>>)result.get("cells"))if((int)c.get("frequency")>0)means.put(c.get("codes"),c.get("frequency")+" · "+String.format(Locale.ROOT,"%.2f",(double)c.get("mean")));
        assertThat(means).containsExactly(entry(List.of("DATOS","BECA"),"3 · 4.33"),entry(List.of("CIBER","PROPIOS"),"2 · 4.50"),entry(List.of("SOFTWARE","EMPRESA"),"2 · 3.50"),
            entry(List.of("SOFTWARE","CREDITO"),"1 · 5.00"),entry(List.of("REDES","PROPIOS"),"1 · 2.00"),entry(List.of("REDES","CREDITO"),"1 · 2.00"));
        var drawn=MultivariableTabulation.points(source,ids);var points=(List<Map<String,Object>>)drawn.get("points");
        assertThat(points).extracting(p->(int)p.get("n")).satisfies(n->assertThat(n.stream().mapToInt(Integer::intValue).sum()).isEqualTo(10));
        assertThat(points.subList(0,2)).containsExactly(Map.of("codes",List.of(0,0),"value",3.0,"n",2),Map.of("codes",List.of(0,0),"value",7.0,"n",1));
        assertThat(((List<List<Map<String,Object>>>)drawn.get("means")).getFirst()).extracting(m->m.get("n")).containsExactly(3,2,3,2);
        assertThat(((List<List<Map<String,Object>>>)drawn.get("means")).getFirst()).extracting(m->(double)m.get("mean")).containsExactly(13/3.0,4.5,4.0,2.0);
    }
    @SuppressWarnings("unchecked") @Test void pointsCountEachSubmissionOncePerSelectionAndOnlyForOneOrTwoCategories(){
        var drawn=MultivariableTabulation.points(source(),List.of("area","funding","years"));
        assertThat((List<Map<String,Object>>)drawn.get("points")).containsExactly(Map.of("codes",List.of(0,0),"value",2.0,"n",1),Map.of("codes",List.of(0,0),"value",8.0,"n",1),
            Map.of("codes",List.of(0,1),"value",2.0,"n",1),Map.of("codes",List.of(1,0),"value",2.0,"n",1),Map.of("codes",List.of(1,1),"value",2.0,"n",1));
        var means=(List<List<Map<String,Object>>>)drawn.get("means");
        assertThat(means.getFirst().subList(0,2)).containsExactly(Map.of("n",2,"mean",5.0),Map.of("n",1,"mean",2.0));
        assertThat(means.getFirst().getLast()).containsEntry("n",0).containsEntry("mean",null);
        assertThat((List<Map<String,Object>>)MultivariableTabulation.points(encodedDecimals(),List.of("area","years")).get("points")).isNotEmpty().allSatisfy(p->assertThat((List<?>)p.get("codes")).hasSize(1));
        assertThat(MultivariableTabulation.points(source(),List.of("area","funding"))).isEmpty();
        assertThat(MultivariableTabulation.points(source(),List.of("area","funding","sector","years"))).isEmpty();
        assertThat(CanonicalJson.json(MultivariableTabulation.calculate(source(),List.of("area","funding","years")))).doesNotContain("points");
    }
    @Test void limitsDimensionsAndTheoreticalCellsBeforeComputing(){
        assertThatThrownBy(()->MultivariableTabulation.calculate(source(),List.of("area","area"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->MultivariableTabulation.calculate(source(),List.of("years","area"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->MultivariableTabulation.calculate(source(),List.of("area","funding","sector","years","other"))).isInstanceOf(IllegalArgumentException.class);
        String[] codes=java.util.stream.IntStream.range(0,51).mapToObj(Integer::toString).toArray(String[]::new);
        var large=Map.<String,Object>of("protocol",MultivariableTabulation.PROTOCOL,"dictionary",List.of(category("a",false,codes),category("b",false,codes)),"rows",List.of());
        assertThatThrownBy(()->MultivariableTabulation.calculate(large,List.of("a","b"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("2500");
    }
    @Test void zeroSubmissionsPreserveZeroFrequenciesAndAbsentMeans(){var s=new LinkedHashMap<>(source());s.put("rows",List.of());var r=MultivariableTabulation.calculate(s,List.of("area","years"));assertThat(r).containsEntry("eligible_submissions",0).containsEntry("mean",null).containsEntry("available",false);}
    @Test void fourCategoricalAxesRetainEveryLayerAndZero(){var r=MultivariableTabulation.calculate(fourCategories(),List.of("a","b","c","d"));assertThat((List<?>)r.get("cells")).hasSize(16);assertThat((List<?>)r.get("layers")).hasSize(4);assertThat(r).containsEntry("assignments",2).containsEntry("eligible_submissions",1);}
    @Test void decimalStringsHaveExplicitEncodingAndAreNotParsedAsArbitraryText(){var r=MultivariableTabulation.calculate(encodedDecimals(),List.of("area","years"));assertThat(r).containsEntry("numeric_n",5);var noEncoding=new LinkedHashMap<>(encodedDecimals());noEncoding.remove("numeric_encoding");assertThat(MultivariableTabulation.calculate(noEncoding,List.of("area","years"))).containsEntry("numeric_n",0);}
    @SuppressWarnings("unchecked") @Test void mixedOriginsRetainSeparateBasesAndMeans(){
        var s=new LinkedHashMap<>(source());s.put("totals",true);s.put("origins",List.of("REAL","SINTETICO","REAL","NO_DECLARADO","NO_DECLARADO"));
        var r=MultivariableTabulation.calculate(s,List.of("area","funding","years"));var strata=(List<Map<String,Object>>)r.get("strata");assertThat(strata).hasSize(3);
        assertThat((Map<String,Object>)strata.get(0).get("result")).containsEntry("mean",2.0).containsEntry("numeric_n",1).containsEntry("eligible_submissions",2);
        assertThat((Map<String,Object>)strata.get(1).get("result")).containsEntry("mean",8.0).containsEntry("numeric_n",1);
        assertThat((Map<String,Object>)strata.get(2).get("result")).containsEntry("mean",null).containsEntry("eligible_submissions",0);
    }
    @Test void sourceExcludesIdentifiersAndRawText(){
        var logical=Map.<String,Object>of("dictionary",List.of(Map.of("question_id","contact","type","email","label","Correo","treatment","NOMINAL","options",List.of()),Map.of("question_id","free","type","text","label","Comentario","treatment","TEXTO","options",List.of()),Map.of("question_id","cat","type","checkbox","label","Área","treatment","NOMINAL","options",List.of(Map.of("value","A","label","A")))),"matrix",List.of(Map.of("submission_id","private-id","states",Map.of("contact","CON_VALOR","free","CON_VALOR","cat","CON_VALOR"),"values",Map.of("contact","private@example.test","free","original privado","cat",List.of("A")))));
        var json=CanonicalJson.json(MultivariableTabulation.source(logical));assertThat(json).doesNotContain("private-id","private@example.test","original privado","submission_id").contains("Área");
    }
    @Test void exportReferenceCasesForTheWorker()throws Exception{
        var cases=new ArrayList<Map<String,Object>>();for(var ids:List.of(List.of("area","funding"),List.of("area","years"),List.of("area","funding","years"),List.of("area","funding","sector","years"))){cases.add(Map.of("source",source(),"ids",ids,"expected",MultivariableTabulation.calculate(source(),ids)));}
        var mixed=new LinkedHashMap<>(source());mixed.put("totals",true);mixed.put("origins",List.of("REAL","SINTETICO","REAL","NO_DECLARADO","NO_DECLARADO"));cases.add(Map.of("source",mixed,"ids",List.of("area","funding","years"),"expected",MultivariableTabulation.calculate(mixed,List.of("area","funding","years"))));
        cases.add(Map.of("source",fourCategories(),"ids",List.of("a","b","c","d"),"expected",MultivariableTabulation.calculate(fourCategories(),List.of("a","b","c","d"))));
        cases.add(Map.of("source",encodedDecimals(),"ids",List.of("area","years"),"expected",MultivariableTabulation.calculate(encodedDecimals(),List.of("area","years"))));
        var s=new LinkedHashMap<>(source());s.put("rows",List.of());cases.add(Map.of("source",s,"ids",List.of("area","years"),"expected",MultivariableTabulation.calculate(s,List.of("area","years"))));
        var path=Path.of(".codex-tmp/tabulation-contract.json");Files.createDirectories(path.getParent());Files.writeString(path,CanonicalJson.json(cases));
    }
}

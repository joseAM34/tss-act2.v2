package bo.edu.umss.mercado.statistics;

import java.util.*;

/** Presentation diagnostics from a verified table; never runs or overrides an inferential test. */
public final class ChiSquareDetails {
    private ChiSquareDetails(){}
    public static final String H0="H₀: las dos variables categóricas son independientes en la población de referencia.";
    public static final String H1="H₁: existe asociación entre las dos variables categóricas en la población de referencia.";
    public static final String EXPECTED="Eᵢⱼ = (total de fila i × total de columna j) / n; n = pares con valor incluidos.";
    public static final String CONTRIBUTION="Aporteᵢⱼ = (Oᵢⱼ − Eᵢⱼ)² / Eᵢⱼ; χ² = suma de aportes sobre las filas y columnas activas.";
    public static final String RESIDUAL="Residuo de Pearsonᵢⱼ = (Oᵢⱼ − Eᵢⱼ) / √Eᵢⱼ. Su cuadrado coincide con el aporte de la celda.";
    public static final String NOTE="Estos residuos son de Pearson, no residuos ajustados ni pruebas por celda. Un signo positivo indica más observaciones que las esperadas y uno negativo indica menos. No prueban causalidad ni sustituyen las condiciones de aplicabilidad. Si E es cero o no hay base, el cociente no se calcula.";
    /** Same wording as the report editor (report-offline.js) for why the test did not run. */
    private static final Map<String,String> REASONS=Map.of(
            "SIN_PARES_VALIDOS","No hay pares de respuestas con valor.",
            "MENOS_DE_DOS_CATEGORIAS_ACTIVAS","Se necesitan al menos dos filas y dos columnas con respuestas. Las categorías vacías no aportan variación.",
            "FALTA_UNIDAD_Y_EVIDENCIA_DE_INDEPENDENCIA","Falta documentar o asumir explícitamente la independencia para el ejercicio (botón χ² Independencia).",
            "CEROS_ESTRUCTURALES_DECLARADOS","Se declararon ceros estructurales.",
            "ALGUNA_ESPERADA_MENOR_5","Hay frecuencias esperadas menores de cinco y el modo exploratorio está desactivado.");
    public static Map<String,Object> comparison(Map<String,Object> table){
        var result=new LinkedHashMap<String,Object>();
        result.put("executed",table.get("p")!=null);
        if(table.get("p")==null){
            result.put("reason",REASONS.getOrDefault(String.valueOf(table.get("reason")),"Revisa el diagnóstico técnico."));
            result.put("message","INDEPENDENCIA_NO_DOCUMENTADA".equals(table.get("status"))?"No se puede concluir si hay asociación: falta declarar la unidad de observación y justificar la independencia de las respuestas.":"No se puede concluir si hay asociación: la prueba no cumple las condiciones de aplicabilidad. Revisa el detalle técnico.");
            return result;
        }
        double alpha=((Number)table.get("alpha")).doubleValue();int df=((Number)table.get("df")).intValue();
        double critical=org.apache.commons.statistics.distribution.ChiSquaredDistribution.of(df).inverseSurvivalProbability(alpha);
        double chi=((Number)table.get("chi_square")).doubleValue();
        result.put("critical",critical);result.put("comparison",String.format(Locale.ROOT,"χ² calculado %.2f %s χ² crítico %.2f",chi,chi>critical?">":chi<critical?"<":"=",critical));
        result.put("message",Boolean.TRUE.equals(table.get("reject_h0"))?"Hay evidencia estadística de asociación (dependencia) entre las variables; se rechaza H₀ de independencia.":"No hay evidencia estadística suficiente de asociación; no se rechaza H₀ de independencia. Esto no demuestra que las variables sean independientes.");
        if(Boolean.TRUE.equals(table.get("exploratory")))result.put("message","Comparación exploratoria: "+result.get("message")+" La aproximación puede ser poco fiable por frecuencias esperadas menores de 5; no confirma independencia ni dependencia.");
        return result;
    }
    private static final int CURVE_STEPS=160;
    /** Curva χ² de la prueba ya ejecutada, para dibujarla junto a su resultado. Vacía si la prueba no se ejecutó. */
    public static Map<String,Object> curve(Map<String,Object> table){
        return table.get("p")==null?Map.of():curve(((Number)table.get("df")).intValue(),((Number)table.get("chi_square")).doubleValue(),((Number)table.get("alpha")).doubleValue());
    }
    static Map<String,Object> curve(int df,double statistic,double alpha){
        var distribution=org.apache.commons.statistics.distribution.ChiSquaredDistribution.of(df);
        double critical=distribution.inverseSurvivalProbability(alpha),tail=Math.max(distribution.inverseSurvivalProbability(.001),critical*1.25);
        // Un χ² muy grande aplastaría la curva: se avisa y se dibuja en el borde derecho.
        boolean beyond=statistic>2*tail;
        double limit=beyond?tail*1.2:Math.max(tail,statistic*1.08);
        var xs=new TreeSet<Double>();
        // Con un grado de libertad la densidad en 0 es infinita: la curva empieza un poco después.
        for(int i=df==1?3:0;i<=CURVE_STEPS;i++)xs.add(limit*i/CURVE_STEPS);
        xs.add(critical);
        var points=xs.stream().map(x->List.of(x,distribution.density(x))).toList();
        var result=new LinkedHashMap<String,Object>();
        result.put("df",df);result.put("alpha",alpha);result.put("statistic",statistic);result.put("critical",critical);
        result.put("limit",limit);result.put("beyond",beyond);result.put("points",points);
        result.put("peak",points.stream().mapToDouble(point->point.get(1)).max().orElseThrow());
        return result;
    }
    @SuppressWarnings("unchecked")
    public static Map<String,Object> describe(Map<String,Object> table){
        var observed=(List<List<Number>>)table.get("observed");var expected=(List<List<Number>>)table.get("expected");
        var cells=new ArrayList<Map<String,Object>>();double sum=0;int usable=0;
        for(int r=0;r<observed.size();r++)for(int c=0;c<observed.get(r).size();c++){
            Number o=observed.get(r).get(c),e=expected.get(r).get(c);Double difference=e==null?null:o.doubleValue()-e.doubleValue();
            Double contribution=null,residual=null;
            if(e!=null&&Double.isFinite(e.doubleValue())&&e.doubleValue()>0){residual=difference/Math.sqrt(e.doubleValue());contribution=residual*residual;if(!Double.isFinite(contribution))throw new IllegalStateException("Detalle de chi-cuadrado no finito.");sum+=contribution;usable++;}
            var cell=new LinkedHashMap<String,Object>();cell.put("row",r);cell.put("column",c);cell.put("observed",o);cell.put("expected",e);cell.put("difference",difference);cell.put("contribution",contribution);cell.put("pearson_residual",residual);cells.add(cell);
        }
        boolean executed=table.get("p")!=null;
        String decision=!executed?"Prueba no ejecutada: no se emite una decisión sobre H₀. La suma diagnóstica no autoriza una conclusión de asociación.":Boolean.TRUE.equals(table.get("reject_h0"))?"Se rechaza H₀ al nivel α registrado: hay evidencia estadística de asociación. No implica causalidad.":"No se rechaza H₀ al nivel α registrado: no hay evidencia suficiente de asociación. Esto no demuestra independencia.";
        var result=new LinkedHashMap<String,Object>();result.put("protocol","DETALLE_CHI_CUADRADO_V1");result.put("h0",H0);result.put("h1",H1);result.put("expected_formula",EXPECTED);result.put("contribution_formula",CONTRIBUTION);result.put("residual_formula",RESIDUAL);result.put("notes",NOTE);result.put("decision",decision);result.put("cells",cells);result.put("diagnostic_sum",usable==0?null:sum);result.put("calculated_cells",usable);result.put("uncalculated_cells",cells.size()-usable);result.put("test_executed",executed);return result;
    }
}

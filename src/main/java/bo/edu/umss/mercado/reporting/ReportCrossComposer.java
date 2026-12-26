package bo.edu.umss.mercado.reporting;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.statistics.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Builds exploratory comparisons from an analysis' exact frozen preparation. */
@Service
public class ReportCrossComposer {
    public record Pair(String analysisId,String row,String column,List<String> representations,Boolean assumeIndependent,Boolean exploratorySmallCounts,ReportCrossCuts.Cut rowCut,ReportCrossCuts.Cut columnCut) {
        public Pair(String analysisId,String row,String column,List<String> representations,Boolean assumeIndependent,Boolean exploratorySmallCounts){
            this(analysisId,row,column,representations,assumeIndependent,exploratorySmallCounts,null,null);
        }
        public Pair(String analysisId,String row,String column,List<String> representations,Boolean assumeIndependent){this(analysisId,row,column,representations,assumeIndependent,null);}
        public Pair(String analysisId,String row,String column,List<String> representations){this(analysisId,row,column,representations,null);}
        public Pair(String analysisId,String row,String column){this(analysisId,row,column,null);}
        public Pair { representations=representations==null?null:List.copyOf(representations); }
    }
    public record Save(Pair pair,String expectedHash) {}
    private final GenericAnalysisService analyses;
    private final GenericCrossService crosses;
    private final JdbcTemplate jdbc;
    private final ReportCrossCuts cuts;
    public ReportCrossComposer(GenericAnalysisService analyses,GenericCrossService crosses,JdbcTemplate jdbc,ReportCrossCuts cuts){this.analyses=analyses;this.crosses=crosses;this.jdbc=jdbc;this.cuts=cuts;}

    public List<Map<String,Object>> cutOptions(String analysisId, String question) {
        var analysis = analyses.get(analysisId);
        return cuts.options(crosses.source((String) analysis.get("preparation_id")), question);
    }
    @Transactional(readOnly=true)
    @SuppressWarnings("unchecked")
    public Map<String,Object> localSource(String analysisId){
        var analysis=analyses.get(analysisId);
        var logical=crosses.source((String)analysis.get("preparation_id"));
        var dictionary=((List<Map<String,Object>>)logical.get("dictionary")).stream()
                .filter(q->"NOMINAL".equals(q.get("treatment"))&&Set.of("radio","select").contains(q.get("type")))
                .filter(ReportCrossCuts::available)
                .map(q->Map.<String,Object>of("id",q.get("question_id"),"label",q.get("label"),"options",q.get("options"))).toList();
        var rows=new ArrayList<List<Object>>();
        for(var member:(List<Map<String,Object>>)logical.get("matrix")){
            var states=(Map<String,Object>)member.get("states");var values=(Map<String,Object>)member.get("values");
            var row=new ArrayList<Object>();
            for(var q:dictionary){String id=q.get("id").toString();Object state=states.get(id);
                row.add(Arrays.asList(state,"CON_VALOR".equals(state)?values.get(id):null));}
            rows.add(row);
        }
        var source=new LinkedHashMap<String,Object>();
        source.put("protocol","CRUCES_LOCALES_V1");source.put("analysisId",analysisId);
        source.put("preparationId",analysis.get("preparation_id"));source.put("sourceHash",analysis.get("source_hash"));
        source.put("totals",bo.edu.umss.mercado.wrangling.GenericPreparationService.TOTAL_RULES.equals(logical.get("rules_version")));
        source.put("dictionary",dictionary);source.put("rows",rows);
        source.put("context",Map.of("origin",logical.get("origin"),"mode",logical.get("mode"),"instrument_version",logical.get("instrument_version")));
        source.put("hash",CanonicalJson.hash(source));return source;
    }
    public List<Map<String,Object>> choices(String analysisId){
        return choices(crosses.source((String)analyses.get(analysisId).get("preparation_id")));
    }
    @SuppressWarnings("unchecked")
    static List<Map<String,Object>> choices(Map<String,Object> logical){
        var definition=CanonicalJson.read(CanonicalJson.json(logical.get("definition")),Map.class);
        var groups=new HashMap<Object,Object>();
        for(var question:(List<Map<String,Object>>)definition.get("questions"))groups.put(question.get("id"),question.get("section"));
        return ((List<Map<String,Object>>)logical.get("dictionary")).stream().map(q->{
            boolean configurable=ReportCrossCuts.available(q);
            boolean eligible=configurable&&"NOMINAL".equals(q.get("treatment"))&&Set.of("radio","select").contains(q.get("type"));
            return Map.<String,Object>of("id",q.get("question_id"),"label",q.get("label"),"eligible",eligible,"configurable",configurable,
                "numeric","MAGNITUD_ENTERA".equals(q.get("treatment")),
                "group",Objects.toString(groups.get(q.get("question_id")),"Preguntas del conjunto"), "options",((List<?>)q.get("options")).size(),
                "reason",eligible?"Compatible con otra pregunta de selección única, hasta 2500 celdas.":"Este cruce requiere categorías nominales de selección única.");
        }).toList();
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> compatibility(Pair pair){
        if(pair==null||pair.row()==null)throw new IllegalArgumentException("Selecciona una pregunta.");
        var analysis=analyses.get(pair.analysisId());var logical=crosses.source((String)analysis.get("preparation_id"));
        return compatibility(logical,pair);
    }
    @SuppressWarnings("unchecked")
    List<Map<String,Object>> compatibility(Map<String,Object> logical,Pair pair){
        var candidates=choices(logical);
        var base=candidates.stream().filter(q->q.get("id").equals(pair.row())&&Boolean.TRUE.equals(q.get("eligible"))).findFirst().orElseThrow(()->new IllegalArgumentException("Selecciona una pregunta compatible."));
        var output=new ArrayList<Map<String,Object>>();
        for(var choice:candidates){
            String id=(String)choice.get("id");if(id.equals(pair.row())||!Boolean.TRUE.equals(choice.get("eligible"))||((Number)base.get("options")).intValue()*((Number)choice.get("options")).intValue()>2500)continue;
            var result=crosses.calculate(logical,new GenericCrossService.Spec(pair.row(),id,.05,false,"","",false));
            var table=(Map<String,Object>)result.get("table");
            if(Boolean.TRUE.equals(pair.assumeIndependent()))table=assumeIndependence(table,Boolean.TRUE.equals(pair.exploratorySmallCounts()));
            output.add(Map.of("id",id,"executed",table.get("p")!=null,"status",table.get("status"),"reason",table.get("reason"),"belowFive",table.get("below_five_count"),"exploratory",Boolean.TRUE.equals(table.get("exploratory"))));
        }
        return output;
    }
    /** La misma tabla con el supuesto de independencia del ejercicio. */
    @SuppressWarnings("unchecked")
    static Map<String,Object> assumeIndependence(Map<String,Object> table,boolean exploratory){
        var observed=(List<List<Number>>)table.get("observed");
        return StatisticalMath.contingency(observed.stream().map(r->r.stream().mapToLong(Number::longValue).toArray()).toArray(long[][]::new),true,false,.05,exploratory);
    }
    @Transactional(readOnly=true)
    public Map<String,Object> preview(Pair pair){
        if(pair==null)throw new IllegalArgumentException("Selecciona dos preguntas.");
        var analysis=analyses.get(pair.analysisId());var logical=crosses.source((String)analysis.get("preparation_id"));
        var available = ((List<?>) logical.get("dictionary")).stream().map(item -> (Map<String,Object>) item)
                .filter(ReportCrossCuts::available).map(field -> field.get("question_id")).toList();
        if (!available.contains(pair.row()) || !available.contains(pair.column())) throw new IllegalArgumentException("Selecciona dos preguntas disponibles.");
        var spec=new GenericCrossService.Spec(pair.row(),pair.column(),.05,false,"","",false,
                cuts.resolve(logical,pair.row(),pair.rowCut()),cuts.resolve(logical,pair.column(),pair.columnCut()));
        var result=crosses.calculate(logical,spec);var snapshot=new LinkedHashMap<String,Object>();
        snapshot.put("id","preview");snapshot.put("preparation_id",analysis.get("preparation_id"));snapshot.put("source_hash",analysis.get("source_hash"));
        snapshot.put("spec",spec);snapshot.put("spec_hash",CanonicalJson.hash(spec));snapshot.put("result",result);snapshot.put("result_hash",CanonicalJson.hash(result));
        if(pair.representations()!=null){
            var styles=pair.representations();
            if(styles.isEmpty()||styles.size()>4||new HashSet<>(styles).size()!=styles.size()||!Set.of("table","heat","grouped","stacked").containsAll(styles))throw new IllegalArgumentException("Selecciona representaciones compatibles para el cruce.");
            snapshot.put("report_tables",styles.contains("table"));snapshot.put("report_graphs",styles.stream().filter(s->!s.equals("table")).toList());
        }
        return snapshot;
    }
    @Transactional
    public Map<String,Object> save(Save request,String actor){
        if(request==null||request.pair()==null)throw new IllegalArgumentException("Selecciona dos preguntas.");
        if(actor==null||actor.isBlank()||actor.length()>100)throw new IllegalArgumentException("Administrador no válido.");
        var analysis=analyses.get(request.pair().analysisId());String prepared=(String)analysis.get("preparation_id");
        jdbc.queryForList("SELECT id FROM survey_preparation_run WHERE id=? FOR UPDATE",prepared);
        var snapshot=preview(request.pair());
        if(!CanonicalJson.hash(snapshot).equals(request.expectedHash()))throw new ResponseStatusException(HttpStatus.CONFLICT,"El cruce cambió. Revisa su vista previa antes de añadirlo.");
        var existing=jdbc.queryForList("SELECT id FROM survey_general_cross WHERE preparation_id=? AND spec_hash=? AND result_hash=? ORDER BY created_at,id LIMIT 1",String.class,prepared,snapshot.get("spec_hash"),snapshot.get("result_hash"));
        String id=existing.isEmpty()?crosses.create(prepared,(GenericCrossService.Spec)snapshot.get("spec"),actor):existing.getFirst();
        return crosses.get(id);
    }
}

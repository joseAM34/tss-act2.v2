package bo.edu.umss.mercado.reporting;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.statistics.GenericCrossService;
import bo.edu.umss.mercado.statistics.WorkspaceResultsService;
import bo.edu.umss.mercado.statistics.WorkspaceResultsService.Snapshot;
import bo.edu.umss.mercado.survey.Question;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ResultConsultations {
    public record Query(String type,String title,List<String> questions,Map<String,ReportCrossCuts.Cut> cuts,String mean) {}
    public record Field(String id,String originalId,String type,String label,String unit,String sourceHash) {
        public boolean compatible(Question question){
            return originalId.equals(question.id())&&type.equals(question.type())&&label.equals(question.label());
        }
    }
    public record Definition(Query query,List<Field> fields) {
        public boolean compatible(List<Question> questions){
            return fields.stream().allMatch(field->questions.stream().anyMatch(field::compatible));
        }
    }
    private final JdbcTemplate jdbc;
    private final GenericCrossService crosses;
    private final ReportCrossCuts cuts;
    private final ReportService reports;
    private final WorkspaceResultsService results;

    public ResultConsultations(JdbcTemplate jdbc,GenericCrossService crosses,ReportCrossCuts cuts,ReportService reports,WorkspaceResultsService results){
        this.jdbc=jdbc;this.crosses=crosses;this.cuts=cuts;this.reports=reports;this.results=results;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String,Object>> dictionary(Snapshot frame){
        return (List<Map<String,Object>>)frame.logical().get("dictionary");
    }
    public List<Map<String,Object>> choices(Snapshot frame){
        var options=reports.consultationOptions(frame.logical());
        var numerical=new HashSet<>();
        for(Object entry:(List<?>)options.get("numeric"))
            numerical.add(((Map<?,?>)entry).get("id"));
        return dictionary(frame).stream().map(field->Map.<String,Object>of(
                "id",field.get("question_id"),"label",field.get("label"),"configurable",ReportCrossCuts.available(field),
                "type",field.get("type"),"numeric",numerical.contains(field.get("question_id")),
                "terms",((List<?>)options.get("terms")).contains(field.get("question_id"))&&!numerical.contains(field.get("question_id")))).toList();
    }
    public List<Map<String,Object>> sources(Snapshot frame,String id){return cuts.options(frame.logical(),id);}
    public record AnalysisOption(String id,String title,String createdAt) {}
    public record Attachment(String id,String crossId,String title,ReportCustomization.Advanced tabulation) {}

    public List<AnalysisOption> analysisDestinations(Snapshot frame){
        String signature=signature(frame.logical());
        var verified=new HashMap<String,Boolean>();
        return jdbc.query("""
                SELECT a.id,a.result_json,a.created_at,p.id
                FROM survey_general_analysis a JOIN survey_preparation_run p ON p.id=a.preparation_id
                WHERE p.version_id=? ORDER BY a.created_at DESC,a.id DESC
                """,(row,index)->Map.entry(row.getString(4),new AnalysisOption(row.getString(1),
                Objects.toString(CanonicalJson.read(row.getString(2),Map.class).get("title"),"Análisis"),
                row.getObject(3,OffsetDateTime.class).toInstant().toString())),frame.logical().get("version_id")).stream()
                .filter(candidate->verified.computeIfAbsent(candidate.getKey(),p->signature.equals(signature(crosses.source(p)))))
                .map(Map.Entry::getValue).toList();
    }
    public String analysisTarget(Snapshot frame,String analysisId){
        var preparations=jdbc.queryForList("SELECT preparation_id FROM survey_general_analysis WHERE id=?",String.class,analysisId);
        if(preparations.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Análisis no encontrado.");
        String prepared=preparations.getFirst();
        if(!signature(frame.logical()).equals(signature(crosses.source(prepared))))
            throw new IllegalArgumentException("El análisis pertenece a otro corte de datos.");
        return prepared;
    }
    private String signature(Map<String,Object> logical){
        var selection=new LinkedHashMap<>(logical);
        selection.remove("config_id");selection.remove("config_revision");
        return CanonicalJson.hash(selection);
    }
    @Transactional
    public String attachToNewAnalysis(Snapshot frame,String id,Query query,String actor){
        String analysisId=results.materializeNewAnalysis(frame,actor,id);
        attach(frame,analysisId,query,actor);
        return analysisId;
    }
    @Transactional
    public String attach(Snapshot frame,String analysisId,Query query,String actor){
        var prepared=analysisTarget(frame,analysisId);
        jdbc.queryForList("SELECT id FROM survey_preparation_run WHERE id=? FOR UPDATE",prepared);
        var locked=jdbc.queryForList("SELECT id FROM survey_general_analysis WHERE id=? FOR UPDATE",analysisId);
        if(locked.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Análisis no encontrado.");
        validate(query);
        String hash=CanonicalJson.hash(query);
        var previous=jdbc.queryForList("SELECT id FROM analysis_consultation WHERE analysis_id=? AND definition_hash=?",String.class,analysisId,hash);
        if(!previous.isEmpty())return previous.getFirst();
        var existing=attachments(analysisId);
        String crossId=null;
        if("cross".equals(query.type())){
            if(existing.stream().filter(item->item.crossId()!=null).count()>=10)
                throw new IllegalArgumentException("El análisis admite hasta diez comparaciones adjuntas.");
            var spec=crossSpec(frame,query);
            String resultHash=CanonicalJson.hash(crosses.calculate(crosses.source(prepared),spec));
            crossId=crosses.createOrReuse(prepared,spec,resultHash,actor);
            final String attachedCross=crossId;
            var equivalent=existing.stream().filter(item->attachedCross.equals(item.crossId())).findFirst();
            if(equivalent.isPresent())return equivalent.get().id();
        }else{
            if(existing.stream().filter(item->item.tabulation()!=null).count()>=100)
                throw new IllegalArgumentException("El análisis admite hasta cien tabulaciones adjuntas.");
            if(existing.stream().anyMatch(item->item.tabulation()!=null&&item.tabulation().questions().equals(query.questions())))
                throw new IllegalArgumentException("El análisis ya tiene una tabulación adjunta con esas preguntas.");
        }
        String id=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO analysis_consultation(id,analysis_id,cross_id,actor,created_at,definition_json,definition_hash) VALUES(?,?,?,?,?,?,?)",
                id,analysisId,crossId,actor,OffsetDateTime.now(),CanonicalJson.json(query),hash);
        return id;
    }
    public List<Attachment> attachments(String analysisId){
        return jdbc.query("""
                SELECT id,cross_id,definition_json,definition_hash
                FROM analysis_consultation WHERE analysis_id=? ORDER BY created_at,id
                """,(row,index)->{
            var query=CanonicalJson.read(row.getString(3),Query.class);
            if(!CanonicalJson.hash(query).equals(row.getString(4)))
                throw new IllegalStateException("La huella de la consulta adjunta no coincide.");
            String cross=row.getString(2);
            return new Attachment(row.getString(1),cross,query.title(),cross==null?tabulation(query):null);
        },analysisId);
    }

    private void validate(Query query){
        if(query==null||(!"cross".equals(query.type())&&!"tabulation".equals(query.type()))||
                query.questions()==null||query.questions().size()<2||query.questions().size()>("cross".equals(query.type())?2:4)||
                query.questions().stream().anyMatch(Objects::isNull)||new HashSet<>(query.questions()).size()!=query.questions().size())
            throw new IllegalArgumentException("Selecciona preguntas distintas para la consulta.");
        if(query.title()==null||query.title().isBlank()||query.title().length()>200||
                query.title().chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Escribe un título válido de hasta 200 caracteres.");
        if(query.cuts()!=null&&(!query.questions().containsAll(query.cuts().keySet())||query.cuts().values().stream().anyMatch(Objects::isNull)))
            throw new IllegalArgumentException("Los cortes deben pertenecer a las preguntas seleccionadas.");
        if(query.mean()!=null&&(!"tabulation".equals(query.type())||!query.questions().contains(query.mean())))
            throw new IllegalArgumentException("Selecciona una magnitud de la tabulación.");
    }
    private Map<String,Object> field(Snapshot frame,String id){
        return dictionary(frame).stream().filter(item->id.equals(item.get("question_id"))&&ReportCrossCuts.available(item)).findFirst()
                .orElseThrow(()->new IllegalArgumentException("La pregunta "+id+" no está disponible en este corte."));
    }
    private ReportCrossCuts.Cut cut(Query query,String id){return query.cuts()==null?null:query.cuts().get(id);}
    public GenericCrossService.Spec crossSpec(Snapshot frame,Query query){
        String row=query.questions().getFirst(),col=query.questions().getLast();
        return new GenericCrossService.Spec(row,col,.05,false,"","",false,
                cuts.resolve(frame.logical(),row,cut(query,row)),cuts.resolve(frame.logical(),col,cut(query,col)));
    }
    public ReportCustomization.Advanced tabulation(Query query){
        return new ReportCustomization.Advanced("tabulation",query.questions(),query.title(),"",true,query.cuts(),query.mean());
    }
    public Map<String,Object> preview(Snapshot frame,Query query){
        validate(query);query.questions().forEach(id->field(frame,id));
        return "cross".equals(query.type())?crosses.calculate(frame.logical(),crossSpec(frame,query)):
                reports.consultationTabulation(frame.logical(),tabulation(query));
    }
    public List<Map<String,Object>> list(String actor){
        return jdbc.query("SELECT id,name FROM consultation_recipe WHERE actor=? ORDER BY created_at DESC,id LIMIT 100",
                (row,index)->Map.of("id",row.getString(1),"name",row.getString(2)),actor);
    }
    public Definition get(String id,String actor){
        var rows=jdbc.queryForList("SELECT definition_json,definition_hash FROM consultation_recipe WHERE id=? AND actor=?",id,actor);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Configuración guardada no encontrada.");
        var row=rows.getFirst();
        var definition=CanonicalJson.read((String)row.get("definition_json"),Definition.class);
        if(!CanonicalJson.hash(definition).equals(row.get("definition_hash")))throw new IllegalStateException("La huella de la configuración no coincide.");
        return definition;
    }
    public String save(Snapshot frame,Query query,String name,String actor){
        if(name==null||name.isBlank()||name.strip().length()>200||name.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Escribe un nombre válido para la configuración.");
        preview(frame,query);
        if(query.cuts()!=null&&query.cuts().values().stream().anyMatch(c->"original-text".equals(c.source())))
            throw new IllegalArgumentException("Usa términos o cantidades para guardar un corte de texto reutilizable.");
        var definition=new Definition(fixed(query),query.questions().stream().map(id->fingerprint(frame,query,id)).toList());
        String id=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO consultation_recipe(id,actor,name,created_at,definition_json,definition_hash) VALUES(?,?,?,?,?,?)",
                id,actor,name.strip(),OffsetDateTime.now(),CanonicalJson.json(definition),CanonicalJson.hash(definition));
        return id;
    }
    private Query fixed(Query query){
        if(query.cuts()==null)return query;
        var fixed=new LinkedHashMap<String,ReportCrossCuts.Cut>();
        query.cuts().forEach((id,cut)->fixed.put(id,new ReportCrossCuts.Cut(cut.source(),cut.values(),cut.ranges(),true,cut.selectedRanges())));
        return new Query(query.type(),query.title(),query.questions(),fixed,query.mean());
    }
    private Field fingerprint(Snapshot frame,Query query,String id){
        var field=field(frame,id);var cut=cut(query,id);
        var format=Objects.toString(field.getOrDefault("original_type",field.get("type")),"");
        var original=Objects.toString(field.getOrDefault("original_id",id),id);
        String unit=Objects.toString(field.get("unit"),""),hash="";
        if(cut!=null&&Set.of("terms","numeric").contains(cut.source())||cut==null&&Set.of("text","textarea").contains(format)){
            String key=cut==null?"numeric":cut.source();
            var selected=sources(frame,id).stream().filter(source->key.equals(source.get("id"))).findFirst()
                    .orElseThrow(()->new IllegalArgumentException("La fuente extraída de «"+field.get("label")+"» no está disponible."));
            unit=Objects.toString(selected.get("unit"),"");hash=(String)selected.get("sourceHash");
        }
        return new Field(id,original,format,(String)field.get("label"),unit,hash);
    }
    public List<String> review(Snapshot frame,Definition definition){
        var warnings=new ArrayList<String>();
        for(var expected:definition.fields()){
            var current=fingerprint(frame,definition.query(),expected.id());
            if(!expected.originalId().equals(current.originalId())||!expected.type().equals(current.type())||!expected.label().equals(current.label()))
                throw new IllegalArgumentException("Revisa la pregunta «"+expected.label()+"»: su definición cambió.");
            if(!expected.unit().equals(current.unit()))
                throw new IllegalArgumentException("Revisa la pregunta «"+expected.label()+"»: cambió la unidad de medida.");
            if(!expected.sourceHash().equals(current.sourceHash()))warnings.add("Revisa «"+expected.label()+"»: cambió su diccionario de extracción.");
        }
        return warnings;
    }
}

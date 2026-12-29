package bo.edu.umss.mercado.reporting;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.statistics.GenericCrossService;
import bo.edu.umss.mercado.statistics.ShuffleContrast;
import bo.edu.umss.mercado.statistics.WorkspaceResultsService;
import bo.edu.umss.mercado.statistics.WorkspaceResultsService.Snapshot;
import bo.edu.umss.mercado.survey.Question;
import bo.edu.umss.mercado.survey.VariableNames;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ResultConsultations {
    public record Presentation(String comment,List<String> representations,Boolean assumeIndependent,
                               Boolean exploratorySmallCounts,Boolean nonzero,Boolean group) {}
    public record Query(String type,String title,List<String> questions,Map<String,ReportCrossCuts.Cut> cuts,String mean,
                        @JsonInclude(JsonInclude.Include.NON_NULL) Presentation presentation) {
        public Query(String type,String title,List<String> questions,Map<String,ReportCrossCuts.Cut> cuts,String mean){
            this(type,title,questions,cuts,mean,null);
        }
    }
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
    private final ReportCrossComposer composer;

    public ResultConsultations(JdbcTemplate jdbc,GenericCrossService crosses,ReportCrossCuts cuts,ReportService reports,
                               WorkspaceResultsService results,ReportCrossComposer composer){
        this.jdbc=jdbc;this.crosses=crosses;this.cuts=cuts;this.reports=reports;this.results=results;this.composer=composer;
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
        var types=new HashMap<>();
        dictionary(frame).forEach(field->types.put(field.get("question_id"),field.get("type")));
        return ReportCrossComposer.choices(frame.logical()).stream().map(field->{
            var choice=new LinkedHashMap<>(field);
            Object id=choice.get("id");
            choice.put("type",types.get(id));
            choice.put("numeric",numerical.contains(id));
            choice.put("terms",((List<?>)options.get("terms")).contains(id)&&!numerical.contains(id));
            return (Map<String,Object>)choice;
        }).toList();
    }
    public List<Map<String,Object>> sources(Snapshot frame,String id){return cuts.options(frame.logical(),id);}
    public List<String> cutQuestions(Snapshot frame){
        return dictionary(frame).stream().filter(ReportCrossCuts::available).map(field->(String)field.get("question_id")).toList();
    }
    public Map<String,Object> questionPreview(Snapshot frame,ReportCustomization.Question question){
        if(question==null||question.cut()==null)throw new IllegalArgumentException("Selecciona un corte.");
        field(frame,question.id());
        return reports.consultationQuestion(frame.logical(),frame.result(),question);
    }
    public record CutAnswers(String label,int total,List<Map<String,Object>> rows) {}
    /** Respuestas que entran en el corte de una pregunta, con el mismo criterio que su tabla univariada. */
    @SuppressWarnings("unchecked")
    public CutAnswers cutAnswers(Snapshot frame,String id,ReportCrossCuts.Cut cut,List<Map<String,Object>> rows){
        var axis=cuts.resolve(frame.logical(),id,cut);
        var matrix=(List<Map<String,Object>>)frame.logical().get("matrix");
        var included=new HashSet<Object>();
        for(int i=0;i<matrix.size();i++){
            var positions=axis.assignments().get(i);
            if(positions!=null&&!positions.isEmpty())included.add(matrix.get(i).get("response_id"));
        }
        return new CutAnswers(String.join(", ",axis.labels()),rows.size(),rows.stream().filter(row->included.contains(row.get("id"))).toList());
    }
    public List<Map<String,Object>> compatibility(Snapshot frame,String row,boolean exploratory){
        if(!allowsIndependence(frame))return List.of();
        return composer.compatibility(frame.logical(),new ReportCrossComposer.Pair(null,row,null,null,true,exploratory));
    }
    /**
     * Intensidad de relación entre dos preguntas: la misma V de Cramér que muestra su cruce. Sin valor, la nota dice por qué.
     * {@code p} es la probabilidad de la prueba por barajado; solo la calcula el mapa en pantalla.
     */
    public record Association(String row,String column,Double v,long n,boolean reliable,String note,@JsonInclude(JsonInclude.Include.NON_NULL) Double p) {
        public Association(String row,String column,Double v,long n,boolean reliable,String note){this(row,column,v,n,reliable,note,null);}
        boolean related(){return p!=null&&p<ShuffleContrast.ALPHA;}
    }
    /** Preguntas comparadas, todas sus parejas y las más fuertes. Sin preguntas si los envíos mezclan versiones u orígenes. */
    public record Associations(List<Map<String,Object>> questions,List<Association> pairs,List<Association> strongest) {}
    public Associations associations(Snapshot frame){
        if(!allowsIndependence(frame))
            throw new IllegalArgumentException("El mapa necesita una sola versión y un solo origen de los envíos.");
        return associations(frame.logical(),true);
    }
    /** Las mismas relaciones, calculadas desde el conjunto congelado de un reporte; los reportes todavía no incluyen el barajado. */
    public Associations reportAssociations(String preparationId){
        var logical=crosses.source(preparationId);
        boolean mixed=logical.get("source_versions") instanceof List<?> versions&&versions.size()!=1||!singleOrigin(logical);
        return mixed?new Associations(List.of(),List.of(),List.of()):associations(logical,false);
    }
    /** Hasta quince: primero las que tienen datos suficientes y una relación de 0,10 o más; después, las poco fiables. */
    static List<Association> strongest(List<Association> pairs){
        return java.util.stream.Stream.concat(pairs.stream().filter(pair->pair.reliable()&&pair.v()>=.1),
                pairs.stream().filter(pair->!pair.reliable()&&pair.v()!=null)).limit(15).toList();
    }
    /** Hasta quince que el barajado no atribuye a la casualidad y con una relación de 0,10 o más, en el orden recibido. */
    static List<Association> strongestShuffled(List<Association> pairs){
        return pairs.stream().filter(pair->pair.related()&&pair.v()>=.1).limit(15).toList();
    }
    /**
     * Todas las parejas de preguntas de una sola respuesta. Con barajado, primero las más difíciles de atribuir a la casualidad:
     * así una relación que parece perfecta con muy pocos envíos no pasa adelante. Sin él, primero las que tienen datos
     * suficientes. Si empatan, de más a menos relacionadas.
     */
    private Associations associations(Map<String,Object> logical,boolean shuffled){
        var questions=ReportCrossComposer.choices(logical).stream().filter(field->Boolean.TRUE.equals(field.get("eligible"))).toList();
        var pairs=new ArrayList<Association>();
        for(int i=0;i<questions.size();i++)for(int j=i+1;j<questions.size();j++)
            pairs.add(association(logical,questions.get(i),questions.get(j),shuffled));
        pairs.sort((shuffled?Comparator.comparing(Association::p,Comparator.nullsLast(Comparator.<Double>naturalOrder()))
                :Comparator.comparing(Association::reliable).reversed())
                .thenComparing(Association::v,Comparator.nullsLast(Comparator.reverseOrder())));
        return new Associations(questions.stream().map(field->{
            String question=field.get("label").toString().replaceAll("\\s+"," ").strip();
            return Map.of("id",field.get("id"),"label",(Object)VariableNames.of(question),"question",question);
        }).toList(),
                pairs,shuffled?strongestShuffled(pairs):strongest(pairs));
    }
    @SuppressWarnings("unchecked")
    private Association association(Map<String,Object> logical,Map<String,Object> first,Map<String,Object> second,boolean shuffled){
        String row=(String)first.get("id"),column=(String)second.get("id");
        if(((Number)first.get("options")).intValue()*((Number)second.get("options")).intValue()>2500)
            return new Association(row,column,null,0,false,"Sin calcular: supera 2500 celdas");
        var spec=new GenericCrossService.Spec(row,column,.05,false,"","",false);
        var result=crosses.calculate(logical,spec);
        var table=ReportCrossComposer.assumeIndependence((Map<String,Object>)result.get("table"),true);
        var v=(Double)table.get("cramers_v");
        boolean reliable=v!=null&&!Boolean.TRUE.equals(table.get("exploratory"));
        String note=reliable?"Datos suficientes":v!=null?"Poco fiable: pocos datos":switch((String)table.get("status")){
            case "SIN_DATOS" -> "Sin calcular: nadie respondió ambas preguntas";
            case "SIN_VARIACION" -> "Sin calcular: todos eligieron lo mismo en una de ellas";
            default -> "Sin calcular";
        };
        Double p=shuffled&&v!=null?(Double)ShuffleContrast.categories(crosses.selections(logical,spec),ShuffleContrast.MAP_SHUFFLES).get("p"):null;
        return new Association(row,column,v,((Number)table.get("n")).longValue(),reliable,note,p);
    }
    public record AnalysisOption(String id,String title,String createdAt) {}
    public record Attachment(String id,String crossId,String title,ReportCustomization.Advanced tabulation,Presentation presentation) {}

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
        return attach(frame,analysisId,query,actor,null);
    }
    @Transactional
    public String attach(Snapshot frame,String analysisId,Query query,String actor,String replacing){
        var prepared=analysisTarget(frame,analysisId);
        jdbc.queryForList("SELECT id FROM survey_preparation_run WHERE id=? FOR UPDATE",prepared);
        var locked=jdbc.queryForList("SELECT id FROM survey_general_analysis WHERE id=? FOR UPDATE",analysisId);
        if(locked.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Análisis no encontrado.");
        validate(query);
        if(replacing!=null){
            int removed=jdbc.update("DELETE FROM analysis_consultation WHERE id=? AND analysis_id=?",replacing,analysisId);
            if(removed==0)throw new ResponseStatusException(HttpStatus.CONFLICT,"La consulta adjunta cambió. Vuelve a abrirla.");
        }
        String hash=CanonicalJson.hash(query);
        var previous=jdbc.queryForList("SELECT id FROM analysis_consultation WHERE analysis_id=? AND definition_hash=?",String.class,analysisId,hash);
        if(!previous.isEmpty())return previous.getFirst();
        var existing=attachments(analysisId);
        String crossId=null;
        if("cross".equals(query.type())){
            var spec=crossSpec(frame,query);
            String resultHash=CanonicalJson.hash(crosses.calculate(crosses.source(prepared),spec));
            crossId=crosses.createOrReuse(prepared,spec,resultHash,actor);
            final String attachedCross=crossId;
            var equivalent=existing.stream().filter(item->attachedCross.equals(item.crossId())).findFirst();
            if(equivalent.isPresent())return reviseAttachment(equivalent.get().id(),query,hash,actor);
            if(existing.stream().filter(item->item.crossId()!=null).count()>=10)
                throw new IllegalArgumentException("El análisis admite hasta diez comparaciones adjuntas.");
        }else{
            if(existing.stream().filter(item->item.tabulation()!=null).count()>=100)
                throw new IllegalArgumentException("El análisis admite hasta cien tabulaciones adjuntas.");
            var equivalent=existing.stream().filter(item->item.tabulation()!=null&&item.tabulation().type().equals(query.type())
                    &&item.tabulation().questions().equals(query.questions())).findFirst();
            if(equivalent.isPresent()){
                var previousTabulation=equivalent.get().tabulation();
                if(!Objects.equals(previousTabulation.cuts(),query.cuts())||!Objects.equals(previousTabulation.mean(),query.mean()))
                    throw new IllegalArgumentException("El análisis ya tiene una tabulación con esas preguntas y otra configuración de cortes.");
                return reviseAttachment(equivalent.get().id(),query,hash,actor);
            }
        }
        String id=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO analysis_consultation(id,analysis_id,cross_id,actor,created_at,definition_json,definition_hash) VALUES(?,?,?,?,?,?,?)",
                id,analysisId,crossId,actor,OffsetDateTime.now(),CanonicalJson.json(query),hash);
        return id;
    }
    private String reviseAttachment(String previous,Query query,String hash,String actor){
        String id=UUID.randomUUID().toString();
        jdbc.update("UPDATE analysis_consultation SET id=?,actor=?,created_at=?,definition_json=?,definition_hash=? WHERE id=?",
                id,actor,OffsetDateTime.now(),CanonicalJson.json(query),hash,previous);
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
            return new Attachment(row.getString(1),cross,query.title(),cross==null?tabulation(query):null,query.presentation());
        },analysisId);
    }
    public record AttachedQuery(String id,Query query) {}
    public List<AttachedQuery> analysisQueries(Snapshot frame,String analysisId){
        analysisTarget(frame,analysisId);
        return jdbc.query("SELECT id,definition_json,definition_hash FROM analysis_consultation WHERE analysis_id=? ORDER BY created_at,id",
                (row,index)->{
                    var query=CanonicalJson.read(row.getString(2),Query.class);
                    if(!CanonicalJson.hash(query).equals(row.getString(3)))
                        throw new IllegalStateException("La huella de la consulta adjunta no coincide.");
                    return new AttachedQuery(row.getString(1),query);
                },analysisId);
    }
    @Transactional
    public void detach(Snapshot frame,String analysisId,List<String> ids){
        analysisTarget(frame,analysisId);
        if(ids==null||ids.isEmpty()||ids.size()>110||ids.stream().anyMatch(id->id==null||id.length()>36))
            throw new IllegalArgumentException("Selecciona las consultas que quieres quitar del análisis.");
        jdbc.queryForList("SELECT id FROM survey_general_analysis WHERE id=? FOR UPDATE",analysisId);
        for(String id:new LinkedHashSet<>(ids))jdbc.update("DELETE FROM analysis_consultation WHERE id=? AND analysis_id=?",id,analysisId);
    }

    private void validate(Query query){
        if(query==null||query.type()==null||!Set.of("cross","scatter","tabulation").contains(query.type())||
                query.questions()==null||query.questions().size()<2||query.questions().size()>("tabulation".equals(query.type())?4:2)||
                query.questions().stream().anyMatch(Objects::isNull)||new HashSet<>(query.questions()).size()!=query.questions().size())
            throw new IllegalArgumentException("Selecciona preguntas distintas para la consulta.");
        if(query.title()==null||query.title().isBlank()||query.title().length()>200||
                query.title().chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Escribe un título válido de hasta 200 caracteres.");
        if(query.cuts()!=null&&(!query.questions().containsAll(query.cuts().keySet())||query.cuts().values().stream().anyMatch(Objects::isNull)))
            throw new IllegalArgumentException("Los cortes deben pertenecer a las preguntas seleccionadas.");
        if("scatter".equals(query.type())&&query.cuts()!=null&&!query.cuts().isEmpty())
            throw new IllegalArgumentException("Selecciona dos magnitudes para la dispersión.");
        if(query.mean()!=null&&(!"tabulation".equals(query.type())||!query.questions().contains(query.mean())))
            throw new IllegalArgumentException("Selecciona una magnitud de la tabulación.");
        var presentation=query.presentation();
        if(presentation!=null){
            if(presentation.comment()!=null&&presentation.comment().length()>1000)
                throw new IllegalArgumentException("El comentario admite hasta 1000 caracteres.");
            var styles=presentation.representations();
            if(styles!=null&&(styles.isEmpty()||styles.size()>4||new HashSet<>(styles).size()!=styles.size()
                    ||styles.stream().anyMatch(Objects::isNull)||!Set.of("table","heat","grouped","stacked").containsAll(styles)))
                throw new IllegalArgumentException("Selecciona representaciones compatibles para el cruce.");
        }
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
        var style=query.presentation();
        return new ReportCustomization.Advanced(query.type(),query.questions(),query.title(),comment(query),true,query.cuts(),query.mean(),
                style==null?null:style.nonzero(),style==null?null:style.group());
    }
    private String comment(Query query){return query.presentation()==null?"":Objects.toString(query.presentation().comment(),"");}
    public boolean allowsIndependence(Snapshot frame){
        return frame.versionIds().size()==1&&singleOrigin(frame.logical());
    }
    private static boolean singleOrigin(Map<String,Object> logical){
        return ((List<?>)logical.get("matrix")).stream().map(row->((Map<?,?>)row).get("origin")).distinct().limit(2).count()<=1;
    }
    public Map<String,Object> crossPresentation(Snapshot frame,Query query,Map<String,Object> result){
        var style=query.presentation();
        if(style!=null&&Boolean.TRUE.equals(style.assumeIndependent())&&!allowsIndependence(frame))
            throw new IllegalArgumentException("Para evaluar chi-cuadrado selecciona un solo estrato de versión y origen.");
        var setting=new ReportCustomization.Cross("preview",query.title(),comment(query),style==null?null:style.representations(),
                style==null?null:style.assumeIndependent(),style==null?null:style.exploratorySmallCounts());
        var config=new ReportCustomization.Configuration("",query.title(),"",true,true,true,"",List.of(),List.of("preview"),List.of(setting));
        return ReportCustomization.displayCrosses(config,List.of(Map.of("id","preview","spec",crossSpec(frame,query),
                "result",result,"result_hash",CanonicalJson.hash(result)))).getFirst();
    }
    public Map<String,Object> preview(Snapshot frame,Query query){
        validate(query);query.questions().forEach(id->field(frame,id));
        return switch(query.type()){
            case "cross" -> crosses.calculate(frame.logical(),crossSpec(frame,query));
            case "scatter" -> reports.consultationScatter(frame.logical(),tabulation(query));
            default -> reports.consultationTabulation(frame.logical(),tabulation(query));
        };
    }
    /** Puntos por envío (una o dos categorías y una magnitud) y letras de una tabulación. */
    public Map<String,Object> extras(Snapshot frame,Query query){
        return reports.consultationExtras(frame.logical(),tabulation(query));
    }
    /** Pruebas entre las preguntas de una tabulación; solo las pide Relacionamiento. */
    public Map<String,Object> relation(Snapshot frame,Query query){
        return reports.consultationRelation(frame.logical(),tabulation(query),allowsIndependence(frame));
    }
    /** Prueba por barajado de un cruce. Vacía si el corte mezcla versiones u orígenes. */
    public Map<String,Object> shuffle(Snapshot frame,Query query){
        return allowsIndependence(frame)?ShuffleContrast.categories(crosses.selections(frame.logical(),crossSpec(frame,query)),ShuffleContrast.SHUFFLES):Map.of();
    }
    public List<Map<String,Object>> list(String actor){
        return jdbc.query("SELECT id,name,definition_json FROM consultation_recipe WHERE actor=? ORDER BY created_at DESC,id LIMIT 100",
                (row,index)->Map.of("id",row.getString(1),"name",row.getString(2),
                        "type",CanonicalJson.read(row.getString(3),Definition.class).query().type()),actor);
    }
    @Transactional
    public void remove(List<String> ids,String actor){
        if(ids==null||ids.isEmpty()||ids.size()>100||ids.stream().anyMatch(id->id==null||id.length()>36))
            throw new IllegalArgumentException("Selecciona las configuraciones que quieres quitar.");
        for(String id:new LinkedHashSet<>(ids))jdbc.update("DELETE FROM consultation_recipe WHERE id=? AND actor=?",id,actor);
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
        return save(frame,query,name,actor,null);
    }
    public String save(Snapshot frame,Query query,String name,String actor,String replace){
        if(name==null||name.isBlank()||name.strip().length()>200||name.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Escribe un nombre válido para la configuración.");
        preview(frame,query);
        if(query.cuts()!=null&&query.cuts().values().stream().anyMatch(c->"original-text".equals(c.source())))
            throw new IllegalArgumentException("Usa términos o cantidades para guardar un corte de texto reutilizable.");
        var definition=new Definition(fixed(query),query.questions().stream().map(id->fingerprint(frame,query,id)).toList());
        if(replace!=null&&!replace.isBlank()){
            int updated=jdbc.update("UPDATE consultation_recipe SET name=?,definition_json=?,definition_hash=? WHERE id=? AND actor=?",
                    name.strip(),CanonicalJson.json(definition),CanonicalJson.hash(definition),replace,actor);
            if(updated==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Configuración guardada no encontrada.");
            return replace;
        }
        String id=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO consultation_recipe(id,actor,name,created_at,definition_json,definition_hash) VALUES(?,?,?,?,?,?)",
                id,actor,name.strip(),OffsetDateTime.now(),CanonicalJson.json(definition),CanonicalJson.hash(definition));
        return id;
    }
    private Query fixed(Query query){
        if(query.cuts()==null)return query;
        var fixed=new LinkedHashMap<String,ReportCrossCuts.Cut>();
        query.cuts().forEach((id,cut)->fixed.put(id,new ReportCrossCuts.Cut(cut.source(),cut.values(),cut.ranges(),true,cut.selectedRanges())));
        return new Query(query.type(),query.title(),query.questions(),fixed,query.mean(),query.presentation());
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

package bo.edu.umss.mercado.web;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.statistics.*;
import bo.edu.umss.mercado.survey.*;
import bo.edu.umss.mercado.reporting.ReportCustomization;
import bo.edu.umss.mercado.reporting.ReportCrossCuts;
import bo.edu.umss.mercado.reporting.ResultConsultations;
import jakarta.servlet.http.*;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriUtils;
import org.springframework.http.*;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.context.Context;

@Controller @RequestMapping("/admin/espacio/{slug}/resultados")
public class WorkspaceResultsController {
    @ModelAttribute("resultsOwner")
    String resultsOwner(Principal actor){return CanonicalJson.hash(actor.getName());}
    private final WorkspaceResultsService results;
    private final SurveyWorkspaceService spaces;
    private final SurveyPublicationService publications;
    private final GenericAnalysisService analyses;
    private final SpringTemplateEngine templates;
    private final TextDictionaryService dictionaries;
    private final WikidataTerms wikidata;
    private final UniversalTermLookup lookup;
    private final bo.edu.umss.mercado.reporting.ResponseTableExport responseExport;
    private final ResultConsultations consultations;

    public WorkspaceResultsController(WorkspaceResultsService results,SurveyWorkspaceService spaces,SurveyPublicationService publications,GenericAnalysisService analyses,SpringTemplateEngine templates,TextDictionaryService dictionaries,WikidataTerms wikidata,UniversalTermLookup lookup,bo.edu.umss.mercado.reporting.ResponseTableExport responseExport,ResultConsultations consultations){this.results=results;this.spaces=spaces;this.publications=publications;this.analyses=analyses;this.templates=templates;this.dictionaries=dictionaries;this.wikidata=wikidata;this.lookup=lookup;this.responseExport=responseExport;this.consultations=consultations;}
    private static class Cache {final Map<String,WorkspaceResultsService.Snapshot> frames=new LinkedHashMap<>();final Map<String,WorkspaceResultsService.Snapshot> history=new LinkedHashMap<>();}
    private Cache cache(HttpSession session){synchronized(session){if(!(session.getAttribute("workspaceResultsCache") instanceof Cache))session.setAttribute("workspaceResultsCache",new Cache());return (Cache)session.getAttribute("workspaceResultsCache");}}
    private SurveyWorkspaceService.Workspace workspace(String slug,String version){var w=spaces.open(slug,version);if(w.legacy()||w.selected().draft())throw new IllegalArgumentException("Selecciona una versión publicada desde el editor.");return w;}
    private List<String> selection(SurveyWorkspaceService.Workspace w,List<String> ids,boolean all){
        var available=w.versions().stream().filter(v->!v.draft()&&!v.id().isBlank()).map(SurveyWorkspaceService.Version::id).toList();
        var selected=all?available:ids==null||ids.isEmpty()?List.of(w.selected().id()):ids;
        if(selected.isEmpty()||new HashSet<>(selected).size()!=selected.size()||!available.containsAll(selected))throw new IllegalArgumentException("Selecciona versiones de esta encuesta.");
        return available.stream().filter(selected::contains).toList();
    }
    private WorkspaceResultsService.Snapshot frame(String slug,String version,List<String> ids,boolean all,String from,String until,String origin,String cutId,boolean refresh,String actor,HttpSession session){
        var w=workspace(slug,version);WorkspaceResultsService.Cut cut=cutId.isBlank()?null:results.cut(slug,cutId);
        boolean full=cut==null?all:cut.snapshot().allVersions();List<String> selected=cut==null?selection(w,ids,all):refresh&&full?selection(w,null,true):cut.snapshot().versionIds();String first=cut==null?from:cut.snapshot().from(),last=cut==null?until:cut.snapshot().until(),filter=WorkspaceResultsService.originFilter(cut==null?origin:java.util.Objects.toString(cut.snapshot().logical().get("origin"),"TODOS"));
        String key=CanonicalJson.hash(cut==null?List.of(slug,selected,first,last,full,filter):List.of(slug,cutId));var cache=cache(session);
        synchronized(cache){
            if(!refresh&&cache.frames.containsKey(key))return cache.frames.get(key);
            var snapshot=cut!=null&&!refresh?cut.snapshot():results.load(slug,selected,first,last,actor,full,filter);
            cache.frames.put(key,snapshot);cache.history.put(snapshot.id(),snapshot);while(cache.frames.size()>12)cache.frames.remove(cache.frames.keySet().iterator().next());while(cache.history.size()>24)cache.history.remove(cache.history.keySet().iterator().next());return snapshot;
        }
    }
    private WorkspaceResultsService.Snapshot cached(String slug,String frameId,HttpSession session){var c=cache(session);synchronized(c){return c.history.values().stream().filter(f->f.slug().equals(slug)&&f.id().equals(frameId)).findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT,"La carga ya no está en esta sesión. Abre Resultados y vuelve a intentarlo."));}}
    @GetMapping("/consulta")
    String consultation(@PathVariable String slug,@RequestParam String frameId,@RequestParam String type,
                        HttpSession session,HttpServletResponse response,Principal actor,Model model){
        response.setHeader("Cache-Control","no-store");
        var current=cached(slug,frameId,session);
        if(!Set.of("cross","tabulation").contains(type))throw new IllegalArgumentException("Tipo de consulta no válido.");
        model.addAttribute("consultationSlug",slug);
        model.addAttribute("consultationBootstrap",CanonicalJson.json(Map.of("type",type,"frame",consultationFrame(current),"saved",consultations.list(actor.getName()))));
        return "results-consultation";
    }
    private Map<String,Object> consultationFrame(WorkspaceResultsService.Snapshot frame){
        return Map.of("id",frame.id(),"slug",frame.slug(),"cutoff",frame.cutoff(),"title",frame.result().get("title"),
                "questions",consultations.choices(frame),"allowsIndependence",consultations.allowsIndependence(frame));
    }
    @GetMapping("/consulta/aplicabilidad") @ResponseBody
    Map<String,Object> consultationCompatibility(@PathVariable String slug,@RequestParam String frameId,@RequestParam String row,
            @RequestParam(defaultValue="false") boolean exploratory,HttpSession session,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");
        return Map.of("choices",consultations.compatibility(cached(slug,frameId,session),row,exploratory));
    }
    @GetMapping("/consulta/asociaciones") @ResponseBody
    ResultConsultations.Associations consultationAssociations(@PathVariable String slug,@RequestParam String frameId,HttpSession session,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");
        return consultations.associations(cached(slug,frameId,session));
    }
    @GetMapping("/consulta/fuentes") @ResponseBody
    Map<String,Object> consultationSources(@PathVariable String slug,@RequestParam String frameId,@RequestParam String question,HttpSession session,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");
        return Map.of("sources",consultations.sources(cached(slug,frameId,session),question));
    }
    @PostMapping("/consulta/univariado") @ResponseBody
    Map<String,Object> questionPreview(@PathVariable String slug,@RequestParam String frameId,
            @RequestBody ReportCustomization.Question question,HttpSession session,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");
        var variable=consultations.questionPreview(cached(slug,frameId,session),question);
        var context=new Context(Locale.forLanguageTag("es"),Map.of("v",variable));
        return Map.of("variable",variable,"html",templates.process("fragments/consultation-question",Set.of("summary"),context));
    }
    @GetMapping("/consulta/analisis") @ResponseBody
    Map<String,Object> consultationAnalyses(@PathVariable String slug,@RequestParam String frameId,HttpSession session,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");
        return Map.of("analyses",consultations.analysisDestinations(cached(slug,frameId,session)),"newAnalysisId",UUID.randomUUID().toString());
    }
    public record ConsultationRequest(String frameId,ResultConsultations.Query query,String name,String expectedHash,String destination,String newAnalysisId,String recipeId,String attachmentId,Boolean relation) {}
    @GetMapping("/consulta/adjuntas") @ResponseBody
    Map<String,Object> attachedConsultations(@PathVariable String slug,@RequestParam String frameId,@RequestParam String analysisId,
            HttpSession session,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");
        return Map.of("queries",consultations.analysisQueries(cached(slug,frameId,session),analysisId));
    }
    @PostMapping("/consulta/adjuntas") @ResponseBody
    Map<String,Object> detachConsultations(@PathVariable String slug,@RequestParam String frameId,@RequestParam String analysisId,
            @RequestBody List<String> ids,HttpSession session,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");
        var current=cached(slug,frameId,session);
        consultations.detach(current,analysisId,ids);
        return Map.of("queries",consultations.analysisQueries(current,analysisId));
    }
    @PostMapping("/consulta/quitar-configuraciones") @ResponseBody
    Map<String,Object> removeConsultationRecipes(@RequestBody List<String> ids,Principal actor,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");
        consultations.remove(ids,actor.getName());
        return Map.of("saved",consultations.list(actor.getName()));
    }
    @SuppressWarnings("unchecked")
    private static Map<String,Object> shownTable(Map<String,Object> cross){return (Map<String,Object>)((Map<String,Object>)cross.get("result")).get("table");}
    @PostMapping("/consulta/{action:preview|save|adjuntar}") @ResponseBody
    Map<String,Object> consultationAction(@PathVariable String slug,@PathVariable String action,@RequestBody ConsultationRequest request,
            HttpSession session,Principal actor,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");
        var frame=cached(slug,request.frameId(),session);
        if(action.equals("save")){
            consultations.save(frame,request.query(),request.name(),actor.getName(),request.recipeId());
            return Map.of("saved",consultations.list(actor.getName()));
        }
        var result=consultations.preview(frame,request.query());
        var cross="cross".equals(request.query().type())?consultations.crossPresentation(frame,request.query(),result):null;
        String hash=CanonicalJson.hash(cross==null?result:cross.get("result"));
        if(action.equals("preview")){
            if(cross==null){
                var shown=new LinkedHashMap<String,Object>(Map.of("result",result,"hash",hash));
                if("tabulation".equals(request.query().type())){
                    if(Boolean.TRUE.equals(request.relation()))shown.put("relation",consultations.relation(frame,request.query()));
                    else shown.putAll(consultations.extras(frame,request.query()));
                }
                return shown;
            }
            var context=new Context(Locale.forLanguageTag("es"),Map.of("c",cross,"index",0,"charts",true));
            return Map.of("result",cross.get("result"),"hash",hash,"curve",bo.edu.umss.mercado.statistics.ChiSquareDetails.curve(shownTable(cross)),
                    "shuffle",consultations.shuffle(frame,request.query()),
                    "html",templates.process("fragments/report-results",Set.of("cross"),context));
        }
        if(!hash.equals(request.expectedHash()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"La consulta cambió. Revisa la vista previa antes de adjuntarla.");
        String destination=request.destination();
        if(destination==null||destination.isBlank())throw new IllegalArgumentException("Elige un análisis existente o crea uno nuevo.");
        boolean create="new".equals(destination);
        String analysisId=create?consultations.attachToNewAnalysis(frame,request.newAnalysisId(),request.query(),actor.getName()):destination;
        if(!create)consultations.attach(frame,analysisId,request.query(),actor.getName(),request.attachmentId());
        String section=switch(request.query().type()){
            case "cross" -> "cruces";
            case "scatter" -> "dispersion";
            default -> "tabulaciones";
        };
        return Map.of("url","/admin/reportes/nuevo?analysisId="+analysisId+"#"+section);
    }
    @GetMapping("/consulta/compatibles") @ResponseBody
    Map<String,Object> consultationTargets(@PathVariable String slug,@RequestParam String frameId,@RequestParam String recipeId,
            HttpSession session,Principal actor,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");
        var current=cached(slug,frameId,session);
        var definition=consultations.get(recipeId,actor.getName());
        var surveys=new ArrayList<Map<String,Object>>();
        for(var survey:spaces.all()){
            if(survey.legacy()||survey.draft()&&survey.versions()==0)continue;
            var workspace=spaces.open(survey.slug(),"");
            var options=new ArrayList<Map<String,String>>();
            if(survey.slug().equals(slug)&&current.versionIds().stream().anyMatch(id->compatible(definition,id)))
                options.add(Map.of("id","current","name","Corte actual"));
            for(var saved:results.cuts(survey.slug())){
                String id=(String)saved.get("id");
                if(results.cut(survey.slug(),id).snapshot().versionIds().stream().anyMatch(version->compatible(definition,version)))
                    options.add(Map.of("id","cut:"+id,"name",(String)saved.get("name")));
            }
            workspace.versions().stream().filter(version->!version.draft()&&compatible(definition,version.id())).forEach(version->
                    options.add(Map.of("id","version:"+version.id(),"name","Datos actuales · "+version.code())));
            if(!options.isEmpty())surveys.add(Map.of("slug",survey.slug(),"title",survey.title(),"cuts",options));
        }
        return Map.of("surveys",surveys);
    }
    private boolean compatible(ResultConsultations.Definition definition,String version){
        return definition.compatible(publications.get(version).content().definition().questions());
    }
    public record ConsultationApply(String frameId,String recipeId,String survey,String target,Boolean reviewed) {}
    @PostMapping("/consulta/aplicar") @ResponseBody
    Map<String,Object> applyConsultation(@PathVariable String slug,@RequestBody ConsultationApply request,
            HttpSession session,Principal actor,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");
        var current=cached(slug,request.frameId(),session);
        var definition=consultations.get(request.recipeId(),actor.getName());
        var target=Objects.toString(request.target(),"").split(":",2);
        WorkspaceResultsService.Snapshot selected;
        if("current".equals(request.target())&&slug.equals(request.survey()))selected=current;
        else if(target.length==2&&"cut".equals(target[0]))selected=results.cut(request.survey(),target[1]).snapshot();
        else if(target.length==2&&"version".equals(target[0])){
            if(!compatible(definition,target[1]))throw new IllegalArgumentException("Selecciona una versión compatible.");
            selected=results.load(request.survey(),List.of(target[1]),"","",actor.getName());
        }else throw new IllegalArgumentException("Selecciona una encuesta y un corte.");
        var warnings=consultations.review(selected,definition);
        if(!warnings.isEmpty()&&!Boolean.TRUE.equals(request.reviewed()))return Map.of("warnings",warnings);
        try{consultations.preview(selected,definition.query());}
        catch(IllegalArgumentException error){throw new IllegalArgumentException("Revisa las categorías y fuentes del corte. "+error.getMessage());}
        var storage=cache(session);synchronized(storage){
            storage.history.put(selected.id(),selected);
            while(storage.history.size()>24)storage.history.remove(storage.history.keySet().iterator().next());
        }
        return Map.of("frame",consultationFrame(selected),"query",definition.query());
    }
    @GetMapping("/datos") @ResponseBody
    Map<String,Object> data(@PathVariable String slug,@RequestParam String version,@RequestParam(required=false) List<String> versionId,@RequestParam(defaultValue="false") boolean allVersions,
            @RequestParam(defaultValue="") String from,@RequestParam(defaultValue="") String until,@RequestParam(defaultValue="TODOS") String origin,@RequestParam(defaultValue="") String cutId,@RequestParam(defaultValue="false") boolean refresh,
            Principal actor,HttpSession session,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");var f=frame(slug,version,versionId,allVersions,from,until,origin,cutId,refresh,actor.getName(),session);
        var result=DescriptiveProfile.enrich(f.result(),f.logical());
        var context=new Context(Locale.forLanguageTag("es"),Map.of("result",result));
        return Map.of("frameId",f.id(),"cutoff",f.cutoff(),"result",result,"cutQuestions",consultations.cutQuestions(f),
                "html",templates.process("fragments/workspace-result-questions",Set.of("questions"),context));
    }
    @GetMapping("/respuestas-pregunta") @ResponseBody
    Map<String,Object> questionAnswers(@PathVariable String slug,@RequestParam String frameId,@RequestParam String questionId,@RequestParam(required=false) String keywordRules,@RequestParam(defaultValue="false") boolean sensitiveAcknowledged,Principal actor,HttpSession session,HttpServletResponse response){response.setHeader("Cache-Control","no-store");var frame=cached(slug,frameId,session);var data=new LinkedHashMap<>(keywordRules==null?results.questionAnswers(frame,questionId,actor.getName(),sensitiveAcknowledged):results.questionAnswers(frame,questionId,actor.getName(),keywordRules,sensitiveAcknowledged));var numeric=(Map<?,?>)data.get("numericVariable");if(!numeric.isEmpty())data.put("numericHtml",templates.process("fragments/univariate",Set.of("summary"),new Context(Locale.forLanguageTag("es"),Map.of("v",numeric))));return data;}
    @PostMapping("/respuestas.{format:csv|xlsx}") @ResponseBody
    ResponseEntity<byte[]> exportResponses(@PathVariable String slug,@PathVariable String format,@RequestParam String frameId,@RequestParam(defaultValue="false") boolean sensitiveAcknowledged,HttpSession session,HttpServletResponse response) throws java.io.IOException {
        response.setHeader("Cache-Control","no-store");var frame=cached(slug,frameId,session);var rows=responseExport.rows(frame,sensitiveAcknowledged);
        boolean excel=format.equals("xlsx");byte[] body=excel?bo.edu.umss.mercado.reporting.ReportExport.xlsx(rows):bo.edu.umss.mercado.reporting.ReportExport.csv(rows);
        return ResponseEntity.ok().header("Cache-Control","no-store").header("Content-Disposition","attachment; filename=\"respuestas-"+frame.id()+"."+format+"\"")
                .contentType(MediaType.parseMediaType(excel?"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet":"text/csv;charset=UTF-8")).body(body);
    }
    @GetMapping("/sugerencias")
    String suggestions(@PathVariable String slug,@RequestParam String frameId,@RequestParam String questionId,@RequestParam(defaultValue="false") boolean sensitiveAcknowledged,Principal actor,HttpSession session,HttpServletResponse response,Model model){
        response.setHeader("Cache-Control","no-store");var frame=cached(slug,frameId,session);var answers=results.questionAnswers(frame,questionId,actor.getName(),sensitiveAcknowledged);if(!Boolean.TRUE.equals(answers.get("groupable")))throw new IllegalArgumentException(Boolean.TRUE.equals(answers.get("sensitive"))?"Confirma la advertencia de datos sensibles para esta pregunta.":"Esta pregunta no admite análisis de texto.");model.addAttribute("sensitiveAcknowledged",sensitiveAcknowledged);model.addAttribute("sensitiveContext",answers.get("sensitive"));model.addAttribute("dictionaryOnly",false);model.addAttribute("suggestedRules",bo.edu.umss.mercado.statistics.SuggestedDictionary.rules(frame.logical(),questionId));model.addAttribute("dictionaryAction","/admin/espacio/"+slug+"/resultados/sugerencias/guardar");model.addAttribute("answers",answers);var view=dictionaries.editor(frame.logical(),questionId,"");model.addAttribute("dictionary",new TextDictionaryService.Saved(((Number)view.get("revision")).intValue(),(String)view.get("rules")));model.addAttribute("scopedDictionary",true);model.addAttribute("dictionaryScope",view.get("dictionaryScope"));model.addAttribute("dictionaryMode",view.get("activeMode"));model.addAttribute("contextRevision",view.get("contextRevision"));model.addAttribute("frameId",frameId);model.addAttribute("questionId",questionId);model.addAttribute("slug",slug);return "text-suggestions";
    }
    @PostMapping("/sugerencias/{operation}") @ResponseBody
    @SuppressWarnings("unchecked")
    Map<String,Object> manage(@PathVariable String slug,@PathVariable String operation,@RequestParam String frameId,@RequestParam String questionId,@RequestParam(name="rules",defaultValue="") String rawRules,@RequestParam(defaultValue="0") int expectedRevision,@RequestParam(defaultValue="") String term,@RequestParam(defaultValue="") String concept,@RequestParam(defaultValue="") String incoming,@RequestParam(defaultValue="GLOBAL") String dictionaryScope,@RequestParam(defaultValue="0") int expectedContextRevision,@RequestParam(defaultValue="false") boolean clearNumeric,@RequestParam(defaultValue="0") int numericRevision,@RequestParam(defaultValue="false") boolean sensitiveAcknowledged,Principal actor,HttpSession session,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");var frame=cached(slug,frameId,session);dictionaries.get(frame,questionId);if(Set.of("consultar","buscar","alias").contains(operation))throw new IllegalArgumentException("Las consultas externas están desactivadas. Usa el prompt y pega las equivalencias para validarlas.");String rules=TextMentions.canonicalize(rawRules);var answers=results.questionAnswers(frame,questionId,actor.getName(),dictionaryScope.equals("GLOBAL")?TextDictionaryService.globalRules(rules):rules,sensitiveAcknowledged);if(!Boolean.TRUE.equals(answers.get("groupable")))throw new IllegalArgumentException(Boolean.TRUE.equals(answers.get("sensitive"))?"Confirma la advertencia de datos sensibles para esta pregunta.":"Esta pregunta no admite análisis de texto.");
        var rows=(List<Map<String,Object>>)answers.get("rows");var texts=rows.stream().filter(r->"CON_VALOR".equals(r.get("state"))).map(r->r.get("value").toString()).toList();
        return switch(operation){case "desactivar"->{if(!"true".equals(term))throw new IllegalArgumentException("Confirma la desactivación.");yield dictionaries.deactivateTerms(frame.logical(),questionId,expectedContextRevision,actor.getName());}case "scope"->dictionaries.editor(frame.logical(),questionId,dictionaryScope);case "extraer"->{var terms=TextDictionaryService.classify(TextDictionaryService.extract(texts),(String)dictionaries.editor(frame.logical(),questionId,dictionaryScope).get("rules"));yield Map.of("terms",terms,"base",texts.size());}
            case "alimentar"->dictionaries.scopedImport(frame.logical(),questionId,dictionaryScope,rawRules,incoming);
            case "guardar"->{if(!"true".equals(term))throw new IllegalArgumentException("Confirma que revisaste las agrupaciones y sus respuestas.");if(clearNumeric){if(!dictionaryScope.equals("PRIVATE")||!rules.isBlank())throw new IllegalArgumentException("El vaciado completo requiere el diccionario privado vacío.");yield dictionaries.clearPrivate(frame.logical(),questionId,expectedRevision,expectedContextRevision,numericRevision,actor.getName());}yield dictionaries.saveScoped(frame.logical(),questionId,dictionaryScope,expectedRevision,expectedContextRevision,rules,actor.getName());}
            case "previsualizar"->{var reviewed=rows.stream().filter(r->"CON_VALOR".equals(r.get("state"))).map(r->Map.of("text",r.get("value"),"matches",TextMentions.highlights(r.get("value").toString(),dictionaryScope.equals("GLOBAL")?TextDictionaryService.globalRules(rules):rules))).toList();yield Map.of("rules",rules,"keywords",answers.get("keywords"),"rows",reviewed);}
            default->throw new IllegalArgumentException("Operación de sugerencias no válida.");};
    }
    @SuppressWarnings("unchecked")
    @PostMapping("/sugerencias/numerico/{operation}") @ResponseBody
    Map<String,Object> numeric(@PathVariable String slug,@PathVariable String operation,@RequestParam String frameId,@RequestParam String questionId,@RequestParam(defaultValue="0") int revision,@RequestParam(defaultValue="false") boolean enabled,@RequestParam(defaultValue="años") String unit,@RequestParam(defaultValue="") String rules,@RequestParam(defaultValue="") String incoming,@RequestParam(defaultValue="false") boolean reviewed,@RequestParam(defaultValue="") String sharedId,@RequestParam(defaultValue="0") int sharedRevision,@RequestParam(defaultValue="") String groupName,@RequestParam(defaultValue="") String numericContext,@RequestParam(defaultValue="") String proportions,@RequestParam(defaultValue="false") boolean generic,Principal actor,HttpSession session,HttpServletResponse response){
        response.setHeader("Cache-Control","no-store");var frame=cached(slug,frameId,session);var answers=results.questionAnswers(frame,questionId,actor.getName(),false);
        if(!Boolean.TRUE.equals(answers.get("groupable"))||Boolean.TRUE.equals(answers.get("sensitive")))throw new IllegalArgumentException("Selecciona una pregunta de texto no identificativa.");
        if(operation.equals("muestras"))return Map.of("rows",answers.get("rows"));
        if(operation.equals("desactivar"))return dictionaries.deactivateNumeric(frame.logical(),questionId,revision,actor.getName());
        if(operation.equals("grupos"))return Map.of("groups",dictionaries.numericGroups());
        if(operation.equals("crear-grupo"))return dictionaries.createNumericGroup(groupName,unit,actor.getName(),numericContext,proportions,generic);
        if(operation.equals("cargar-grupo"))return dictionaries.numericGroup(sharedId);
        if(operation.equals("cargar"))return dictionaries.numericEditor(frame.logical(),questionId);
        if(operation.equals("importar"))return Map.of("rules",NumericNormalization.importProposal(incoming.isBlank()?rules:incoming,incoming.isBlank()?"":rules,unit,generic));
        var definition=generic?NumericNormalization.generic(enabled,unit,rules,numericContext,proportions):sharedId.isBlank()?NumericNormalization.definition(enabled,unit,rules):NumericNormalization.contextual(enabled,unit,rules);
        if(operation.equals("guardar")){if(!reviewed)throw new IllegalArgumentException("Confirma que revisaste las conversiones.");return dictionaries.saveNumericSelection(frame.logical(),questionId,revision,enabled,unit,rules,actor.getName(),sharedId,sharedRevision,numericContext,proportions,generic);}
        if(!operation.equals("previsualizar"))throw new IllegalArgumentException("Operación numérica inválida.");
        var texts=((List<Map<String,Object>>)answers.get("rows")).stream().filter(r->"CON_VALOR".equals(r.get("state"))).map(r->r.get("value").toString()).toList();
        var mappings=(Map<String,Object>)definition.get("mappings");
        return Map.of("definition",definition,"projection",NumericNormalization.project(definition,texts,answers.get("label").toString()),"rows",texts.stream().map(t->Map.of("original",t,"value",mappings.getOrDefault(NumericNormalization.key(t),"Pendiente: excluido"))).toList());
    }
    @GetMapping("/pregunta")
    @SuppressWarnings("unchecked")
    String questionPage(@PathVariable String slug,@RequestParam String frameId,@RequestParam String questionId,
                        @RequestParam(defaultValue="") String cut,@RequestParam(defaultValue="") String back,
                        Principal actor,HttpSession session,HttpServletResponse response,Model model){
        response.setHeader("Cache-Control","no-store");
        var snapshot=cached(slug,frameId,session);
        var answers=results.questionAnswers(snapshot,questionId,actor.getName(),true);
        var rows=(List<Map<String,Object>>)answers.get("rows");
        if(!cut.isBlank()){
            var selected=consultations.cutAnswers(snapshot,questionId,readCut(cut),rows);
            rows=selected.rows();
            model.addAttribute("cut",selected);
        }
        model.addAttribute("answers",answers);
        model.addAttribute("rows",rows);
        String target="/admin/espacio/"+slug+"/resultados";
        model.addAttribute("back",(back.startsWith(target)?back:target)+"#question="+UriUtils.encode(questionId,StandardCharsets.UTF_8));
        return "workspace-question-answers";
    }
    private static ReportCrossCuts.Cut readCut(String json){
        ReportCrossCuts.Cut cut=null;
        try{cut=CanonicalJson.read(json,ReportCrossCuts.Cut.class);}catch(RuntimeException ignored){}
        if(cut==null)throw new IllegalArgumentException("El corte no es válido.");
        return cut;
    }
    @GetMapping("/cortes/nuevo")
    String newCut(@PathVariable String slug,@RequestParam String version,@RequestParam(required=false) List<String> versionId,@RequestParam(defaultValue="false") boolean allVersions,
                  @RequestParam(defaultValue="") String from,@RequestParam(defaultValue="") String until,@RequestParam(defaultValue="TODOS") String origin,Model model,HttpServletResponse response){
        var w=workspace(slug,version);selection(w,versionId,allVersions);context(w,model,response);model.addAttribute("resultsMode","cut-new");model.addAttribute("selectedVersions",selection(w,versionId,allVersions));model.addAttribute("allVersions",allVersions);model.addAttribute("resultsFrom",from);model.addAttribute("resultsUntil",until);model.addAttribute("resultsOrigin",WorkspaceResultsService.originFilter(origin));return "workspace-results";
    }
    @GetMapping("/cortes/{id}")
    String cut(@PathVariable String slug,@PathVariable String id,Model model,HttpServletResponse response){var cut=results.cut(slug,id);var w=workspace(slug,publications.get(cut.snapshot().versionIds().getFirst()).code());context(w,model,response);model.addAttribute("resultsMode","cut-saved");model.addAttribute("resultCut",cut);model.addAttribute("cutState",results.cutState(slug,id));model.addAttribute("selectedVersions",cut.snapshot().versionIds());model.addAttribute("resultsFrom",cut.snapshot().from());model.addAttribute("resultsUntil",cut.snapshot().until());model.addAttribute("resultsOrigin",WorkspaceResultsService.originFilter(java.util.Objects.toString(cut.snapshot().logical().get("origin"),"TODOS")));return "workspace-results";}
    private void context(SurveyWorkspaceService.Workspace w,Model model,HttpServletResponse response){response.setHeader("Cache-Control","no-store");model.addAttribute("workspace",w);model.addAttribute("workspaceSection","resultados");model.addAttribute("publication",publications.get(w.selected().id()));model.addAttribute("resultCuts",results.cuts(w.slug()));}
    @PostMapping("/cortes") @ResponseBody
    Map<String,String> save(@PathVariable String slug,@RequestParam String frameId,@RequestParam(defaultValue="") String name,Principal actor,HttpSession session,HttpServletResponse response){response.setHeader("Cache-Control","no-store");String id=results.save(cached(slug,frameId,session),name,actor.getName());return Map.of("url","/admin/espacio/"+slug+"/resultados/cortes/"+id);}
    @PostMapping("/cortes/{id}/eliminar")
    String delete(@PathVariable String slug,@PathVariable String id,@RequestParam String expectedHash,@RequestParam(defaultValue="false") boolean confirm,Principal actor){if(!confirm)throw new IllegalArgumentException("Confirma la eliminación del corte y los productos indicados.");results.deleteCut(slug,id,expectedHash,actor.getName());return "redirect:/admin/espacio/"+slug+"/resultados";}
    @PostMapping("/reporte-total")
    @SuppressWarnings("unchecked")
    Object report(@PathVariable String slug,@RequestParam String version,@RequestParam(defaultValue="") String frameId,@RequestParam(defaultValue="{}") String representations,Principal actor,HttpSession session,HttpServletResponse response,HttpServletRequest request){
        response.setHeader("Cache-Control","no-store");var f=frameId.isBlank()?frame(slug,version,null,false,"","","TODOS","",false,actor.getName(),session):cached(slug,frameId,session);
        if(representations.length()>131072)throw new IllegalArgumentException("Demasiadas representaciones.");Map<?,?> prefs;try{prefs=CanonicalJson.read(representations,Map.class);}catch(RuntimeException ex){throw new IllegalArgumentException("Representaciones no válidas.");}if(prefs==null)throw new IllegalArgumentException("Representaciones no válidas.");
        var presentationResult=DescriptiveProfile.enrich(results.presentation(f,actor.getName()),f.logical());
        var defaults=ReportCustomization.defaults(Map.of("id",f.id(),"result",presentationResult),List.of());
        var labels=new HashMap<Object,String>();((List<Map<String,Object>>)presentationResult.get("variables")).forEach(v->labels.put(v.get("question_id"),(String)v.get("label")));
        var questions=defaults.questions().stream().map(q->{
            Object raw=prefs.get(q.id());
            Map<?,?> settings=raw instanceof Map<?,?> map?map:Map.of();
            Object requestedStyles=raw instanceof Map<?,?>?settings.get("representations"):raw;
            List<String> styles=requestedStyles==null?List.of("table","columns"):
                    requestedStyles instanceof List<?> values&&values.stream().allMatch(String.class::isInstance)?(List<String>)values:null;
            if(styles==null)throw new IllegalArgumentException("Representaciones no válidas.");
            // Sin título enviado se usa el nombre corto; un título borrado a propósito vuelve a la pregunta completa.
            String title=settings.get("title")==null?q.title():settings.get("title").toString().strip();
            if(title.isEmpty())title=labels.get(q.id());
            String comment=Objects.toString(settings.get("comment"),"");
            var cut=settings.get("cut")==null?null:CanonicalJson.read(CanonicalJson.json(settings.get("cut")),ReportCrossCuts.Cut.class);
            var question=new ReportCustomization.Question(q.id(),!styles.isEmpty(),title,comment,styles,false,cut);
            if(cut!=null&&question.included())consultations.questionPreview(f,question);
            return question;
        }).toList();
        var candidate=new ReportCustomization.Configuration(f.id(),defaults.title(),"",true,true,true,"",questions,List.of());ReportCustomization.validate(candidate,Map.of("id",f.id(),"result",presentationResult));
        String analysisId=results.materialize(f,actor.getName());var config=new ReportCustomization.Configuration(analysisId,candidate.title(),candidate.introduction(),candidate.context(),candidate.tables(),candidate.charts(),candidate.comment(),candidate.questions(),candidate.crossIds());
        synchronized(session){var previous=session.getAttribute("workspaceReportPreferences");var saved=previous instanceof Map<?,?>?new LinkedHashMap<>((Map<String,ReportCustomization.Configuration>)previous):new LinkedHashMap<String,ReportCustomization.Configuration>();saved.put(analysisId,config);while(saved.size()>12)saved.remove(saved.keySet().iterator().next());session.setAttribute("workspaceReportPreferences",saved);}
        String url="/admin/reportes/nuevo?analysisId="+analysisId;
        if(Objects.toString(request.getHeader("Accept"),"").contains("application/json"))return ResponseEntity.ok(Map.of("url",url));
        return "redirect:"+url;
    }
    @ExceptionHandler({IllegalArgumentException.class,IllegalStateException.class,java.time.DateTimeException.class,ResponseStatusException.class,org.springframework.dao.DataAccessException.class})
    Object error(Exception ex,HttpServletRequest request,HttpServletResponse response,Model model){int status=ex instanceof ResponseStatusException r?r.getStatusCode().value():ex instanceof IllegalStateException||ex instanceof org.springframework.dao.DataAccessException?409:400;String message=ex instanceof ResponseStatusException r?r.getReason():ex instanceof org.springframework.dao.DataAccessException?"No se pudo completar la operación de forma consistente. Los datos se conservan; vuelve a intentar.":ex.getMessage();response.setHeader("Cache-Control","no-store");
        if(ex instanceof WikidataTerms.RateLimited limited){response.setHeader("Retry-After",String.valueOf(limited.seconds()));return ResponseEntity.status(429).body(Map.of("message",limited.getMessage(),"retrySeconds",limited.seconds()));}
        if(request.getRequestURI().contains("/sugerencias/")||request.getRequestURI().contains("/consulta/")||request.getRequestURI().endsWith("/datos")||request.getRequestURI().endsWith("/respuestas-pregunta")||request.getRequestURI().endsWith("/cortes"))return ResponseEntity.status(status).body(Map.of("message",Objects.toString(message,"No se pudo completar la operación.")));
        response.setStatus(status);model.addAttribute("message",message);model.addAttribute("back","/admin/espacio");return "survey-editor-error";
    }
}

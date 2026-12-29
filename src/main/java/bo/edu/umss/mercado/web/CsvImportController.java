package bo.edu.umss.mercado.web;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.importing.CsvImportService;
import bo.edu.umss.mercado.importing.XlsxImportService;
import bo.edu.umss.mercado.importing.ImportSuggestions;
import bo.edu.umss.mercado.importing.ImportCatalogService;
import bo.edu.umss.mercado.importing.ImportAdaptationService;
import bo.edu.umss.mercado.response.DuplicateReviewService;
import bo.edu.umss.mercado.survey.SurveyPublicationService;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.security.Principal;
import java.util.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller @RequestMapping("/admin/importaciones")
public class CsvImportController {
    private final CsvImportService service;
    private final SurveyPublicationService publications;
    private final XlsxImportService excel;
    private final ImportCatalogService catalog;
    private final ImportAdaptationService adaptation;
    private final DuplicateReviewService duplicates;
    public CsvImportController(CsvImportService service,SurveyPublicationService publications,XlsxImportService excel,ImportCatalogService catalog,ImportAdaptationService adaptation,DuplicateReviewService duplicates) { this.service=service; this.publications=publications; this.excel=excel;this.catalog=catalog;this.adaptation=adaptation; this.duplicates=duplicates; }
    @GetMapping
    String scopedIndex(@RequestParam(defaultValue="") String versionId,Model model,HttpServletResponse response) {
        if(!versionId.isEmpty()) {
            var version=publications.get(versionId);
            response.setHeader("Cache-Control","no-store");
            model.addAttribute("selectedVersion",versionId);model.addAttribute("versions",version.status().equals("PUBLICADA")?List.of(version):List.of());
            model.addAttribute("batches",service.recentForVersion(versionId));model.addAttribute("workbooks",excel.recentForVersion(versionId));return "csv-imports";
        }
        return index(model,response);
    }
    private String index(Model model,HttpServletResponse response) {
        response.setHeader("Cache-Control","no-store"); model.addAttribute("batches",service.recent());
        model.addAttribute("workbooks",excel.recent());
        model.addAttribute("versions",publications.recent().stream().filter(v -> v.status().equals("PUBLICADA")).toList()); return "csv-imports";
    }
    @PostMapping
    String upload(@RequestParam String versionId,@RequestParam(defaultValue="AUTO") String delimiter,@RequestParam(defaultValue="GENERICO") String platform,@RequestParam MultipartFile file,
                  Principal actor,Model model,HttpServletResponse response,RedirectAttributes redirect) throws IOException {
        try {
            String name=file.getOriginalFilename()==null?"archivo.csv":file.getOriginalFilename();
            if(name.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
                String bookId=excel.upload(versionId,name,file.getBytes(),platform,actor.getName());
                var book=excel.get(bookId);
                if(book.sheets().size()==1)return placed(sheet(bookId,book.sheets().getFirst().index(),actor),redirect);
                return "redirect:/admin/importaciones/excel/"+bookId;
            }
            if(name.toLowerCase(Locale.ROOT).endsWith(".xls")) throw new IllegalArgumentException("Usa Excel .xlsx; no se admite el formato antiguo .xls.");
            return placed(adaptation.place(versionId,name,file.getBytes(),delimiter,platform,actor.getName()),redirect);
        }
        catch(IllegalArgumentException ex) { response.setStatus(400); model.addAttribute("error",ex.getMessage()); return scopedIndex(versionId,model,response); }
    }
    @GetMapping("/excel/{id}")
    String workbook(@PathVariable String id,Model model,HttpServletResponse response) {
        response.setHeader("Cache-Control","no-store"); var book=excel.get(id); model.addAttribute("book",book); model.addAttribute("version",publications.get(book.versionId())); return "xlsx-import-sheets";
    }
    @PostMapping("/excel/{id}/hoja")
    String sheet(@PathVariable String id,@RequestParam int sheet,Principal actor,Model model,HttpServletResponse response,RedirectAttributes redirect) {
        try { return placed(sheet(id,sheet,actor),redirect); }
        catch(IllegalArgumentException ex) { response.setStatus(400); model.addAttribute("error",ex.getMessage()); return workbook(id,model,response); }
    }
    private ImportAdaptationService.Placement sheet(String bookId,int sheet,Principal actor) {
        var book=excel.get(bookId);
        return adaptation.place(book.versionId(),book.fileName(),excel.original(bookId),"XLSX:"+sheet,book.platform(),actor.getName());
    }
    private String placed(ImportAdaptationService.Placement placement,RedirectAttributes redirect) {
        if(placement.moved()) redirect.addFlashAttribute("placement",placement);
        return "redirect:/admin/importaciones/"+placement.batchId();
    }
    /** Para un archivo oficial que ya se subió a una versión que pide sus datos de otra forma. */
    @PostMapping("/{id}/usar-preguntas-del-archivo")
    String useSource(@PathVariable String id,Principal actor,Model model,HttpServletResponse response,RedirectAttributes redirect) {
        try { return placed(adaptation.useSource(id,actor.getName()),redirect); }
        catch(IllegalArgumentException ex) { response.setStatus(400); model.addAttribute("error",ex.getMessage()); return batch(id,model,response); }
    }
    @GetMapping("/{id}")
    String batch(@PathVariable String id,Model model,HttpServletResponse response) {
        response.setHeader("Cache-Control","no-store"); var batch=service.batch(id); var version=publications.get(batch.versionId()); var revisions=service.revisions(id);
        model.addAttribute("batch",batch); model.addAttribute("version",version); model.addAttribute("revisions",revisions); model.addAttribute("expectedRevision",revisions.isEmpty()?0:revisions.getFirst().revision());
        var proposal=ImportSuggestions.propose(version.content().definition(),batch.table(),CsvImportService.sheet(batch.delimiter())>0);
        model.addAttribute("proposal",proposal);
        model.addAttribute("supportsHistoricalAx",version.content().definition().questions().stream()
                .anyMatch(ImportSuggestions::supportsHistoricalAx));
        if(!model.containsAttribute("mapping"))model.addAttribute("mapping",revisions.isEmpty()?proposal.mapping():revisions.getFirst().mapping());
        var shown=(CsvImportService.Mapping)model.getAttribute("mapping");
        model.addAttribute("mappingPending",shown.columns().stream().filter(c->c.index()<0).count());
        model.addAttribute("extraColumns",ImportAdaptationService.extraColumns(batch.table(),ImportAdaptationService.usedColumns(shown)));
        model.addAttribute("extraTypes",ImportAdaptationService.EXTRA_TYPES);
        var unmapped=new HashSet<String>();shown.columns().forEach(c->{if(c.index()<0)unmapped.add(c.questionId());});
        model.addAttribute("pendingQuestions",version.content().definition().questions().stream().filter(q->unmapped.contains(q.id())).toList());
        ImportCatalogService.Precheck precheck;
        try { precheck=catalog.precheck(id,shown); } catch(RuntimeException unreadable) { precheck=new ImportCatalogService.Precheck(List.of(),List.of()); }
        model.addAttribute("precheck",precheck);
        var headers=batch.table().getFirst(); var used=ImportAdaptationService.usedColumns(shown); var automatic=new ArrayList<String>();
        if(shown.externalIdColumn()>=0 && shown.externalIdColumn()<headers.size()) automatic.add(headers.get(shown.externalIdColumn()).strip()+": identificador externo de cada envío");
        if(shown.dateColumn()>=0 && shown.dateColumn()<headers.size()) automatic.add(headers.get(shown.dateColumn()).strip()+": fecha externa de cada envío");
        for(int c=0;c<headers.size();c++) {
            if(used.contains(c) || !CsvImportService.platformHeader(headers.get(c))) continue;
            int col=c; boolean filled=batch.table().stream().skip(1).anyMatch(r->col<r.size() && r.get(col)!=null && !r.get(col).isBlank());
            if(filled) automatic.add(headers.get(c).strip()+(CsvImportService.platformEmailHeader(headers.get(c))||Set.of("nombre","name").contains(ImportSuggestions.normalize(headers.get(c)))?": dato sensible de la plataforma, solo administración":": dato de la plataforma"));
        }
        model.addAttribute("ignoredColumns",ImportAdaptationService.ignoredColumns(batch.table(),used));
        model.addAttribute("automaticFields",automatic);
        model.addAttribute("consentReference",reference(shown.consentEvidence(),CONSENT_ACK));
        boolean historical=CsvImportService.historical(shown);
        model.addAttribute("historicalReceipt",historical || Boolean.TRUE.equals(model.getAttribute("suggestHistoricalReceipt")));
        model.addAttribute("historicalReference",historical?reference(shown.consentEvidence(),CsvImportService.HISTORICAL_ACK):"");
        model.addAttribute("compatibilityReference",reference(shown.compatibilityEvidence(),COMPATIBILITY_ACK));
        model.addAttribute("reusableVersions",publications.publishedForSurvey(version.surveyId()).stream().filter(v->!v.id().equals(batch.versionId())).toList());
        var imported=service.imported(id); model.addAttribute("imported",imported);
        model.addAttribute("sourceChanges",imported.isEmpty()?adaptation.sourceChanges(batch,version):List.of());
        if(!imported.isEmpty()) model.addAttribute("duplicateSituation",duplicates.situation(imported));
        return "csv-import-batch";
    }
    @GetMapping("/{id}/recepcion-historica")
    String reviewHistorical(@PathVariable String id,Model model,HttpServletResponse response) {
        // Suggest a mode without changing mappings or accepting the review on the administrator's behalf.
        model.addAttribute("suggestHistoricalReceipt",true);
        return batch(id,model,response);
    }
    @PostMapping("/{id}/correspondencias")
    String map(@PathVariable String id,@RequestParam MultiValueMap<String,String> values,Principal actor,Model model,HttpServletResponse response) {
        try {
            var batch=service.batch(id); var version=publications.get(batch.versionId()); var columns=new ArrayList<CsvImportService.Column>();
            for(var q:version.content().definition().questions()) columns.add(new CsvImportService.Column(q.id(),Integer.parseInt(one(values,"column."+q.id()))));
            String compatibility=optional(values,"compatibilityEvidence"),consent=optional(values,"consentEvidence");
            String reviewMode=optional(values,"reviewMode");
            if(!reviewMode.isEmpty() && !reviewMode.equals("CHECKBOX_V1"))throw new IllegalArgumentException("Modo de revisión no admitido.");
            if(reviewMode.equals("CHECKBOX_V1")) {
                compatibility=acknowledgement(flag(values,"compatible"),compatibility,COMPATIBILITY_ACK);
                consent=acknowledgement(flag(values,"consentReviewed"),consent,CONSENT_ACK);
            }else{
                if(flag(values,"compatible") && compatibility.isBlank())compatibility=COMPATIBILITY_ACK;
                if(flag(values,"consentReviewed") && consent.isBlank())consent=CONSENT_ACK;
            }
            int consentColumn=Integer.parseInt(one(values,"consentColumn")); String consentValue=one(values,"consentValue").strip();
            String sourceMode=optional(values,"sourceMode");
            if(!sourceMode.isEmpty() && !Set.of("CONSENTIMIENTO","HISTORICA").contains(sourceMode)) throw new IllegalArgumentException("Modo de recepción no admitido.");
            if(sourceMode.equals("HISTORICA")) {
                if(!flag(values,"historicalReviewed")) throw new IllegalArgumentException("Marca la recepción histórica documentada. No se declara aceptación del participante.");
                consentColumn=-2; consentValue=CsvImportService.HISTORICAL_VALUE;
                consent=acknowledgement(true,optional(values,"historicalEvidence"),CsvImportService.HISTORICAL_ACK);
            } else if(consentColumn==-2) throw new IllegalArgumentException("Selecciona explícitamente el modo de recepción histórica o una columna real de consentimiento.");
            var mapping=new CsvImportService.Mapping(columns,consentColumn,consentValue,Integer.parseInt(one(values,"dateColumn")),Integer.parseInt(one(values,"externalIdColumn")),
                    one(values,"optionMode"),one(values,"multipleSeparator"),flag(values,"compatible"),compatibility,consent);
            model.addAttribute("mapping",mapping);
            String revision=service.mapColumns(id,Integer.parseInt(one(values,"expectedRevision")),mapping,actor.getName()); return "redirect:/admin/importaciones/"+id+"/vista-previa?revisionId="+revision;
        } catch(IllegalArgumentException ex) { response.setStatus(400); model.addAttribute("error",ex.getMessage()); return batch(id,model,response); }
    }
    @PostMapping("/{id}/adaptar")
    String adapt(@PathVariable String id,@RequestParam(required=false) List<String> missing,@RequestParam(defaultValue="false") boolean confirmed,
                 Principal actor,Model model,HttpServletResponse response) {
        try {
            if(!confirmed) throw new IllegalArgumentException("Confirma que revisaste el archivo original antes de adaptar la encuesta.");
            var result=adaptation.withoutMissingQuestions(id,missing==null?Set.of():new LinkedHashSet<>(missing),actor.getName());
            return "redirect:/admin/importaciones/"+result.batchId();
        } catch(IllegalArgumentException ex) { response.setStatus(400); model.addAttribute("error",ex.getMessage()); return batch(id,model,response); }
    }
    @PostMapping("/{id}/ampliar")
    String extend(@PathVariable String id,@RequestParam(required=false) List<Integer> column,@RequestParam MultiValueMap<String,String> values,
                  @RequestParam(defaultValue="false") boolean confirmed,Principal actor,Model model,HttpServletResponse response) {
        try {
            if(!confirmed) throw new IllegalArgumentException("Confirma que revisaste las columnas y los tipos antes de crear las preguntas.");
            if(column==null || column.isEmpty() || new HashSet<>(column).size()!=column.size()) throw new IllegalArgumentException("Selecciona al menos una columna para crear su pregunta.");
            var batch=service.batch(id); var version=publications.get(batch.versionId()); var revisions=service.revisions(id);
            var shown=revisions.isEmpty()?ImportSuggestions.propose(version.content().definition(),batch.table(),CsvImportService.sheet(batch.delimiter())>0).mapping():revisions.getFirst().mapping();
            var types=new LinkedHashMap<Integer,String>();
            for(int c:column) types.put(c,one(values,"type."+c));
            return "redirect:/admin/importaciones/"+adaptation.withExtraColumns(id,types,ImportAdaptationService.usedColumns(shown),actor.getName()).batchId();
        } catch(IllegalArgumentException ex) { response.setStatus(400); model.addAttribute("error",ex.getMessage()); return batch(id,model,response); }
    }
    /** One action for the three cases: only the elements of the marked chips are applied, in one new version. */
    @PostMapping("/{id}/aplicar-adaptacion")
    String applyAdaptation(@PathVariable String id,@RequestParam MultiValueMap<String,String> values,Principal actor,Model model,HttpServletResponse response) {
        try {
            if(!flag(values,"confirmed")) throw new IllegalArgumentException("Revisa el resumen y confirma antes de aplicar los cambios.");
            var chips=new HashSet<>(values.getOrDefault("chip",List.of()));
            if(!Set.of("FALTAN","SOBRAN","FORMATO").containsAll(chips)) throw new IllegalArgumentException("Caso no admitido.");
            var batch=service.batch(id); var version=publications.get(batch.versionId()); var revisions=service.revisions(id);
            var shown=revisions.isEmpty()?ImportSuggestions.propose(version.content().definition(),batch.table(),CsvImportService.sheet(batch.delimiter())>0).mapping():revisions.getFirst().mapping();
            var remove=new LinkedHashSet<String>(); var add=new LinkedHashMap<Integer,String>(); var adjust=new LinkedHashMap<String,ImportAdaptationService.Adjust>();
            if(chips.contains("FALTAN")) remove.addAll(values.getOrDefault("missing",List.of()));
            if(chips.contains("SOBRAN")) for(String c:values.getOrDefault("column",List.of())) {
                int index; try { index=Integer.parseInt(c); } catch(NumberFormatException ex) { throw new IllegalArgumentException("Columna no válida."); }
                if(add.put(index,one(values,"type."+index))!=null) throw new IllegalArgumentException("Columna repetida.");
            }
            if(chips.contains("FORMATO")) for(String q:values.getOrDefault("adjust",List.of())) {
                String kind=one(values,"kind."+q);
                if(!Set.of("TEXTO","CATALOGO").contains(kind)) throw new IllegalArgumentException("Ajuste no admitido.");
                if(adjust.containsKey(q)) throw new IllegalArgumentException("Pregunta repetida.");
                adjust.put(q,kind.equals("TEXTO")?new ImportAdaptationService.Adjust(List.of(),false,true)
                        :new ImportAdaptationService.Adjust(values.getOrDefault("labels."+q,List.of()),flag(values,"multiple."+q),false));
            }
            var result=adaptation.apply(id,new ImportAdaptationService.Plan(remove,add,adjust),shown,catalog,actor.getName());
            return "redirect:/admin/importaciones/"+result.batchId();
        } catch(IllegalArgumentException ex) { response.setStatus(400); model.addAttribute("error",ex.getMessage()); return batch(id,model,response); }
    }
    @GetMapping("/{id}/vista-previa")
    String preview(@PathVariable String id,@RequestParam String revisionId,Model model,HttpServletResponse response) {
        response.setHeader("Cache-Control","no-store"); var batch=service.batch(id);var version=publications.get(batch.versionId());var preview=service.preview(id,revisionId);
        model.addAttribute("batch",batch);model.addAttribute("preview",preview);
        model.addAttribute("errorCount",preview.rows().stream().filter(r->!r.errors().isEmpty()).count());
        var labels=new LinkedHashMap<String,String>();version.content().definition().questions().forEach(q->labels.put(q.id(),q.label()));
        labels.put("consent","Consentimiento");labels.put("_fecha","Fecha externa");labels.put("_id","Identificador externo");labels.put("_form","Formulario");
        var mapping=service.revision(id,revisionId).mapping();var indexes=new HashMap<String,Integer>();mapping.columns().forEach(c->indexes.put(c.questionId(),c.index()));
        model.addAttribute("historicalReceipt",CsvImportService.historical(mapping));
        model.addAttribute("consentReviewPending",!CsvImportService.historical(mapping) && (mapping.consentColumn()<0 || mapping.consentEvidence().isBlank()));
        indexes.put("consent",mapping.consentColumn());indexes.put("_fecha",mapping.dateColumn());indexes.put("_id",mapping.externalIdColumn());
        var problems=new ArrayList<Problem>();
        for(var row:preview.rows())for(var error:row.errors().entrySet()) {
            int index=indexes.getOrDefault(error.getKey(),-1);
            problems.add(new Problem(row.number(),labels.getOrDefault(error.getKey(),error.getKey()),index<0?"Sin columna":row.cells().get(index),error.getValue()));
        }
        model.addAttribute("catalogProposals",problems.isEmpty() || !mapping.multipleSeparator().equals("MIXTO_V1")?List.of():catalog.proposals(id,revisionId));
        model.addAttribute("textConversions",problems.isEmpty()?List.of():catalog.textConversions(id,revisionId));
        model.addAttribute("problems",problems);model.addAttribute("groups",preview.valid()?service.comparisons(preview):List.of());
        if(!model.containsAttribute("choices")) model.addAttribute("choices",Map.of());
        return "csv-import-preview";
    }
    @GetMapping("/{id}/vista-previa.json")
    void json(@PathVariable String id,@RequestParam String revisionId,HttpServletResponse response) throws IOException {
        var preview=service.preview(id,revisionId); response.setContentType("application/json;charset=UTF-8"); response.setHeader("Cache-Control","no-store"); response.getWriter().write(CanonicalJson.json(preview));
    }
    @PostMapping("/{id}/confirmar")
    String confirm(@PathVariable String id,@RequestParam String revisionId,@RequestParam String previewHash,@RequestParam(defaultValue="false") boolean overlapReviewed,
                   @RequestParam(defaultValue="false") boolean decideLater,@RequestParam MultiValueMap<String,String> values,
                   Principal actor,Model model,HttpServletResponse response) {
        try {
            // «Importar y decidir después»: ningún grupo se decide y todos quedan pendientes en «Envíos duplicados».
            if(decideLater) service.confirm(id,revisionId,previewHash,overlapReviewed,true,List.of(),actor.getName());
            else service.confirm(id,revisionId,previewHash,overlapReviewed,choices(values),actor.getName());
            return "redirect:/admin/importaciones/"+id;
        }
        catch(IllegalArgumentException ex) { response.setStatus(400); model.addAttribute("error",ex.getMessage()); model.addAttribute("choices",values.toSingleValueMap()); return preview(id,revisionId,model,response); }
    }
    /** grupo.N = decisión del grupo; con ELEGIR, fila.F y envio.ID dicen qué hacer con cada envío. */
    private Map<Integer,CsvImportService.GroupChoice> choices(MultiValueMap<String,String> values) {
        var rows=new HashMap<Integer,String>();var stored=new HashMap<String,String>();var result=new HashMap<Integer,CsvImportService.GroupChoice>();
        values.keySet().forEach(key->{
            if(key.startsWith("fila.")) rows.put(number(key.substring(5)),one(values,key));
            else if(key.startsWith("envio.")) stored.put(key.substring(6),one(values,key));
        });
        values.keySet().stream().filter(key->key.startsWith("grupo.")).forEach(key->result.put(number(key.substring(6)),new CsvImportService.GroupChoice(one(values,key),rows,stored)));
        return result;
    }
    private int number(String value) {
        if(!value.matches("\\d{1,6}")) throw new IllegalArgumentException("Fila o grupo no válido.");
        return Integer.parseInt(value);
    }
    @GetMapping("/{id}/original.txt")
    void original(@PathVariable String id,HttpServletResponse response) throws IOException {
        byte[] bytes=service.original(id); boolean xlsx=CsvImportService.sheet(service.batch(id).delimiter())>0;
        response.setContentType(xlsx?"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet":"text/plain;charset=UTF-8"); response.setHeader("Cache-Control","no-store");
        response.setHeader("Content-Disposition","attachment; filename=\"original-"+id.replaceAll("[^A-Za-z0-9-]","_")+(xlsx?".xlsx":".txt")+"\""); response.getOutputStream().write(bytes);
    }
    private String one(MultiValueMap<String,String> values,String key) { var v=values.get(key); if(v==null || v.size()!=1) throw new IllegalArgumentException("Se requiere un valor único para "+key+"."); return v.getFirst(); }
    private String optional(MultiValueMap<String,String> values,String key) { return values.containsKey(key)?one(values,key):""; }
    private boolean flag(MultiValueMap<String,String> values,String key) {
        if(!values.containsKey(key))return false;
        String value=one(values,key);if(!value.equals("true") && !value.equals("false"))throw new IllegalArgumentException("Confirmación no válida.");return value.equals("true");
    }
    public static final String COMPATIBILITY_ACK="CHECKBOX_COMPATIBILIDAD_V1: Revisé preguntas, opciones, unidades, obligatoriedad y condiciones de la fuente frente a esta versión. No implica aprobación institucional.";
    public static final String CONSENT_ACK="CHECKBOX_CONSENTIMIENTO_V1: Revisé que la columna seleccionada registra aceptación del uso académico en la fuente. Esta revisión no sustituye el consentimiento de los participantes.";
    public record Problem(int row,String question,String value,String message) {}
    private String acknowledgement(boolean checked,String ref,String acknowledgement) {return !checked?"":acknowledgement+(ref.isBlank()?"":"\nReferencia: "+ref);}
    private String reference(String evidence,String acknowledgement) {return evidence.equals(acknowledgement)?"":evidence.startsWith(acknowledgement+"\nReferencia: ")?evidence.substring(acknowledgement.length()+13):evidence;}
    @ExceptionHandler(ResponseStatusException.class)
    String problem(ResponseStatusException ex,Model model,HttpServletResponse response) { response.setStatus(ex.getStatusCode().value()); response.setHeader("Cache-Control","no-store"); model.addAttribute("message",ex.getReason()); model.addAttribute("back","/admin/importaciones"); return "survey-editor-error"; }
}

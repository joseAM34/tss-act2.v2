package bo.edu.umss.mercado.importing;

import bo.edu.umss.mercado.data.*;
import bo.edu.umss.mercado.response.DuplicateReviewService;
import bo.edu.umss.mercado.response.StoredSubmissions;
import bo.edu.umss.mercado.response.SubmissionComparison;
import bo.edu.umss.mercado.response.SurveyResponseRepository;
import bo.edu.umss.mercado.survey.*;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CsvImportService {
    public static final String HISTORICAL_VALUE="RECEPCION_HISTORICA_V1";
    public static final String HISTORICAL_ACK="RECEPCION_HISTORICA_DOCUMENTADA_V1: Recibí este archivo histórico para revisión y análisis académico. La fuente no registra una aceptación individual; esta recepción administrativa no afirma consentimiento ni aprobación institucional.";
    public static boolean historical(Mapping mapping) {
        return mapping.consentColumn()==-2 && HISTORICAL_VALUE.equals(mapping.consentValue())
                && mapping.consentEvidence()!=null && (mapping.consentEvidence().equals(HISTORICAL_ACK)
                || mapping.consentEvidence().startsWith(HISTORICAL_ACK+"\nReferencia: "));
    }
    public record Column(String questionId,int index) {}
    public record Mapping(List<Column> columns,int consentColumn,String consentValue,int dateColumn,int externalIdColumn,
                          String optionMode,String multipleSeparator,boolean compatible,String compatibilityEvidence,String consentEvidence) {
        public Mapping { columns=List.copyOf(columns); }
    }
    public record Batch(String id,String versionId,String fileName,String sourceHash,String delimiter,String platform,List<List<String>> table) {}
    public record Revision(String id,int revision,String hash,Mapping mapping) {}
    public record Row(int number,List<String> cells,ValidationResult validation,Map<String,String> errors,String externalDate,String externalId) {}
    public record Candidate(String batchId,String fileName,String versionId,String reason,int matchingRows) {}
    public record Preview(String batchId,String revisionId,String hash,List<Row> rows,List<String> issues,int overlaps,List<Candidate> candidates,
                          List<ImportCoincidences.Review> coincidences,List<ImportCoincidences.Group> groups,boolean valid) {}
    /** Un grupo de coincidencias de la vista previa con todos los datos de sus envíos. */
    public record GroupView(ImportCoincidences.Group group,SubmissionComparison.Comparison comparison) {}
    /**
     * Decisión sobre un grupo antes de importar. {@code mode}: RECIENTE (solo cuenta el más reciente), TODOS (son
     * distintos), ELEGIR (envío por envío) o DESPUES (se importan y el grupo queda pendiente). Con ELEGIR, cada fila es
     * CONTAR, NO_CONTAR u OMITIR y cada envío ya guardado, CONTAR o NO_CONTAR.
     */
    public record GroupChoice(String mode,Map<Integer,String> rows,Map<String,String> responses) {}
    /** Resultado de esas decisiones: filas que no se importan y envíos decididos (true si cuentan). */
    private record Selection(SortedSet<Integer> skipped,Map<Integer,Boolean> rows,Map<String,Boolean> responses) {
        List<Integer> uncounted(){return rows.entrySet().stream().filter(e->!e.getValue()).map(Map.Entry::getKey).sorted().toList();}
    }
    public record Summary(String id,String fileName,String versionId,String createdAt) {}
    private final JdbcTemplate jdbc;
    private final SurveyPublicationService publications;
    private final SurveyResponseRepository responses;
    private final CaptureStore captures;
    private final SurveyValidator validator;
    private final DuplicateReviewService duplicates;
    public CsvImportService(JdbcTemplate jdbc,SurveyPublicationService publications,SurveyResponseRepository responses,CaptureStore captures,SurveyValidator validator,DuplicateReviewService duplicates) {
        this.jdbc=jdbc; this.publications=publications; this.responses=responses; this.captures=captures; this.validator=validator; this.duplicates=duplicates;
    }
    @Transactional
    public String upload(String versionId,String filename,byte[] bytes,String delimiter,String platform,String actor) {
        if("AUTO".equals(delimiter))delimiter=CsvFile.detectDelimiter(bytes);
        table(bytes,delimiter); require(Set.of("GENERICO","GOOGLE_FORMS","MICROSOFT_FORMS"),platform,"Plataforma no admitida.");
        actor=text(actor,100,true); filename=text(filename,200,true);
        var version=publications.lockForCapture(versionId);
        if(!version.status().equals("PUBLICADA")) throw new ResponseStatusException(HttpStatus.GONE,"La versión está cerrada.");
        String hash=CsvFile.hash(bytes);
        var existing=jdbc.queryForList("SELECT id, delimiter, platform FROM csv_import_batch WHERE version_id = ? AND source_hash = ? AND source_sheet = ?",versionId,hash,sheet(delimiter));
        if(!existing.isEmpty()) {
            var row=existing.getFirst();
            if(!delimiter.equals(row.get("delimiter")) || !platform.equals(row.get("platform"))) throw new ResponseStatusException(HttpStatus.CONFLICT,"El original ya está registrado con otro separador o plataforma declarada. Abre ese lote.");
            return (String)row.get("id");
        }
        String id=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO csv_import_batch (id, version_id, file_name, source_base64, source_hash, delimiter, platform, actor, created_at, source_sheet) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id,versionId,filename,Base64.getEncoder().encodeToString(bytes),hash,delimiter,platform,actor,OffsetDateTime.now(ZoneOffset.UTC),sheet(delimiter)); return id;
    }
    public static int sheet(String delimiter) {
        if(delimiter!=null && delimiter.matches("XLSX:[1-9][0-9]?")) return Integer.parseInt(delimiter.substring(5));
        return 0;
    }
    public static List<List<String>> table(byte[] bytes,String delimiter) {
        return sheet(delimiter)>0?XlsxFile.open(bytes).table(sheet(delimiter)):CsvFile.parse(bytes,delimiter);
    }
    public Batch batch(String id) {
        var rows=jdbc.queryForList("SELECT * FROM csv_import_batch WHERE id = ?",id);
        if(rows.isEmpty()) throw missing("Lote no encontrado."); var row=rows.getFirst();
        byte[] bytes=bytes(row); if(((Number)row.get("source_sheet")).intValue()!=sheet((String)row.get("delimiter"))) throw corrupt(); return new Batch(id,(String)row.get("version_id"),(String)row.get("file_name"),(String)row.get("source_hash"),
                (String)row.get("delimiter"),(String)row.get("platform"),table(bytes,(String)row.get("delimiter")));
    }
    public byte[] original(String id) {
        var rows=jdbc.queryForList("SELECT * FROM csv_import_batch WHERE id = ?",id); if(rows.isEmpty()) throw missing("Lote no encontrado."); return bytes(rows.getFirst());
    }
    private byte[] bytes(Map<String,Object> row) {
        byte[] bytes;
        try { bytes=Base64.getDecoder().decode((String)row.get("source_base64")); } catch(IllegalArgumentException ex) { throw corrupt(); }
        if(!CsvFile.hash(bytes).equals(row.get("source_hash"))) throw corrupt(); return bytes;
    }
    public Revision revision(String batchId,String id) {
        var rows=jdbc.queryForList("SELECT * FROM csv_import_mapping WHERE id = ? AND batch_id = ?",id,batchId);
        if(rows.isEmpty()) throw missing("Revisión de correspondencias no encontrada."); var row=rows.getFirst();
        Mapping m=CanonicalJson.read((String)row.get("mapping_json"),Mapping.class);
        if(!CanonicalJson.hash(m).equals(row.get("mapping_hash"))) throw corrupt();
        return new Revision(id,((Number)row.get("revision")).intValue(),(String)row.get("mapping_hash"),m);
    }
    public List<Revision> revisions(String batchId) {
        return jdbc.queryForList("SELECT id FROM csv_import_mapping WHERE batch_id = ? ORDER BY revision DESC",String.class,batchId).stream().map(id -> revision(batchId,id)).toList();
    }
    @Transactional
    public String mapColumns(String batchId,int expectedRevision,Mapping mapping,String actor) {
        var batch=batch(batchId); var version=publications.get(batch.versionId());
        jdbc.queryForMap("SELECT id FROM csv_import_batch WHERE id = ? FOR UPDATE",batchId);
        int current=jdbc.queryForObject("SELECT COALESCE(MAX(revision),0) FROM csv_import_mapping WHERE batch_id = ?",Integer.class,batchId);
        if(current!=expectedRevision) throw new ResponseStatusException(HttpStatus.CONFLICT,"Las correspondencias cambiaron. Abre nuevamente el lote.");
        validate(mapping,batch,version); actor=text(actor,100,true);
        String id=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO csv_import_mapping (id, batch_id, revision, actor, created_at, mapping_json, mapping_hash) VALUES (?, ?, ?, ?, ?, ?, ?)",
                id,batchId,current+1,actor,OffsetDateTime.now(ZoneOffset.UTC),CanonicalJson.json(mapping),CanonicalJson.hash(mapping)); return id;
    }
    private void validate(Mapping m,Batch b,SurveyPublicationService.Version v) {
        var questions=v.content().definition().questions();
        if(m.columns().size()!=questions.size()) throw invalid("Configura todas las preguntas de esta versión.");
        var used=new HashSet<Integer>(); int n=b.table().getFirst().size();
        for(int i=0;i<questions.size();i++) {
            Column c=m.columns().get(i); if(!questions.get(i).id().equals(c.questionId())) throw invalid("La correspondencia no pertenece a esta versión.");
            index(c.index(),n); if(c.index()>=0 && !used.add(c.index())) throw invalid("Una columna no puede asignarse a dos campos.");
        }
        if(m.consentColumn()==-2 && !historical(m)) throw invalid("La recepción histórica requiere su declaración administrativa explícita; no equivale a consentimiento.");
        if(!historical(m)) index(m.consentColumn(),n);
        index(m.dateColumn(),n); index(m.externalIdColumn(),n);
        for(int c:List.of(m.consentColumn(),m.dateColumn(),m.externalIdColumn())) if(c>=0 && !used.add(c)) throw invalid("Una columna no puede asignarse a dos campos.");
        text(m.consentValue(),80,true); text(m.compatibilityEvidence(),2000,false); text(m.consentEvidence(),2000,false);
        if (ImportSuggestions.HISTORICAL_AX.equals(m.optionMode())
                && (!historical(m) || questions.stream().noneMatch(ImportSuggestions::supportsHistoricalAx)))
            throw invalid("La equivalencia de estado laboral requiere recepción histórica y el catálogo compatible de titulados.");
        require(Set.of("CODIGOS","ETIQUETAS","AUTO",ImportSuggestions.HISTORICAL_AX),m.optionMode(),"Representación de opciones no admitida.");
        if(m.multipleSeparator()==null || !Set.of("","|",";",",","AUTO","JSON","MIXTO_V1").contains(m.multipleSeparator())) throw invalid("Separador de selección múltiple no admitido.");
    }
    /** Rows read with a mapping, saved or not; used by the preview and by the pre-review of adaptations. */
    List<Row> rows(Batch b,Mapping m,SurveyPublicationService.Version version) {
        boolean historical=historical(m); var questions=version.content().definition().questions();
        var rows=new ArrayList<Row>(); var seenIds=new HashSet<String>();
        for(int i=1;i<b.table().size();i++) {
            var cells=b.table().get(i); var fields=new LinkedMultiValueMap<String,String>(); var errors=new LinkedHashMap<String,String>();
            String consent=cell(cells,m.consentColumn()).strip();
            if(!historical) fields.set("consent",consent.equals(m.consentValue())?"SI":"");
            for(int q=0;q<questions.size();q++) {
                var question=questions.get(q); String raw=cell(cells,m.columns().get(q).index()); if(raw.isBlank()) continue;
                // Las revisiones anteriores conservan su conversión y huellas exactamente.
                if(ImportSuggestions.HISTORICAL_AX.equals(m.optionMode()) || m.optionMode().equals("AUTO") || Set.of("AUTO","JSON","MIXTO_V1").contains(m.multipleSeparator())) {
                    try {fields.put(question.id(),question.options().isEmpty()?List.of(question.type().equals("number")?raw.strip():raw):ImportSuggestions.options(question,raw,m.optionMode(),m.multipleSeparator()));}
                    catch(IllegalArgumentException ex){errors.put(question.id(),ex.getMessage());}
                } else {
                    var values=question.type().equals("checkbox") && !m.multipleSeparator().isEmpty() ? Arrays.asList(raw.split(java.util.regex.Pattern.quote(m.multipleSeparator()),-1)) : List.of(raw);
                    var converted=new ArrayList<String>();
                    for(String value:values) {
                        if(!question.options().isEmpty()) {
                            value=value.strip();
                            if(m.optionMode().equals("ETIQUETAS")) {
                                String label=value;var options=question.options().stream().filter(o->o.label().equals(label)).toList();
                                if(options.size()!=1){errors.put(question.id(),"Etiqueta inexistente o ambigua; revisa la fuente y representación.");continue;}value=options.getFirst().value();
                            }
                        }else if(question.type().equals("number"))value=value.strip();
                        converted.add(value);
                    }
                    fields.put(question.id(),converted);
                }
            }
            var validation=historical?validator.validateHistorical(version.content().definition(),fields):validator.validate(version.content().definition(),fields); validation.errors().forEach(errors::putIfAbsent);
            for(int q=0;q<questions.size();q++) if(validation.states().get(questions.get(q).id())==AnswerState.NO_APLICA && !cell(cells,m.columns().get(q).index()).isBlank()) errors.put(questions.get(q).id(),"La fuente trae un valor aunque la condición declarada indica No aplica; no se descarta automáticamente.");
            String date=cell(cells,m.dateColumn());
            // ISO values keep their original text; only Excel serial dates are rewritten as ISO in America/La_Paz.
            if(!date.isBlank()) try { OffsetDateTime.parse(date.strip()); } catch(java.time.format.DateTimeParseException ex) {
                try { date=ImportSuggestions.externalDate(date,sheet(b.delimiter())>0); }
                catch(IllegalArgumentException invalid) { errors.put("_fecha",invalid.getMessage()); }
            }
            String externalId=cell(cells,m.externalIdColumn()).strip();
            if(externalId.length()>200) errors.put("_id","Identificador externo demasiado largo.");
            if(!externalId.isBlank() && !seenIds.add(externalId)) errors.put("_id","Identificador externo repetido en el lote; resuelve la ambigüedad antes de importar.");
            rows.add(new Row(i+1,cells,validation,Map.copyOf(errors),date,externalId));
        }
        return rows;
    }
    public Preview preview(String batchId,String revisionId) {
        var b=batch(batchId); var revision=revision(batchId,revisionId); var m=revision.mapping(); var version=publications.get(b.versionId()); validate(m,b,version);
        var issues=new ArrayList<String>();
        if(!m.compatible() || m.compatibilityEvidence().isBlank()) issues.add("Falta revisión documentada de preguntas, opciones, unidades, obligatoriedad y condiciones del instrumento externo.");
        boolean historical=historical(m);
        if(!historical && (m.consentColumn()<0 || m.consentEvidence().isBlank())) issues.add("Falta columna y evidencia de consentimiento académico en la fuente. El lote solo puede conservarse para revisión.");
        if(m.columns().stream().anyMatch(c -> c.index()<0)) issues.add("Todas las preguntas, incluidas las opcionales, requieren columna de origen; no se infieren estados de campos no recolectados.");
        var questions=version.content().definition().questions();
        var rows=rows(b,m,version); var rowHashes=new HashSet<String>(); rows.forEach(r->rowHashes.add(CanonicalJson.hash(r.cells())));
        var matching=new HashMap<String,Integer>();
        for(var row:jdbc.queryForList("SELECT batch_id, raw_row_hash FROM csv_import_row WHERE batch_id <> ?",batchId)) if(rowHashes.contains(row.get("raw_row_hash"))) matching.merge((String)row.get("batch_id"),1,Integer::sum);
        var candidates=new ArrayList<Candidate>();
        for(var row:jdbc.queryForList("SELECT id, file_name, version_id, source_hash FROM csv_import_batch WHERE id <> ? ORDER BY id",batchId)) {
            boolean same=b.sourceHash().equals(row.get("source_hash")); int count=matching.getOrDefault(row.get("id"),0);
            if(same || count>0) candidates.add(new Candidate((String)row.get("id"),(String)row.get("file_name"),(String)row.get("version_id"),same?"MISMO_ORIGINAL_EXACTO":"FILAS_ORIGINALES_COINCIDENTES",count));
        }
        boolean valid=issues.isEmpty() && rows.stream().allMatch(r -> r.errors().isEmpty());
        var found=ImportCoincidences.find(duplicates.stored(),version.surveyId(),b,rows,questions); var coincidences=found.reviews();
        var fingerprint=map("batch_id",batchId,"source_hash",b.sourceHash(),"source_selection",b.delimiter(),"publication_hash",version.hash(),"mapping_id",revisionId,"mapping_hash",revision.hash(),"rows",rows,"issues",issues,"overlap_candidates",candidates);
        if(!coincidences.isEmpty())fingerprint.put("coincidences",coincidences);
        return new Preview(batchId,revisionId,CanonicalJson.hash(fingerprint),List.copyOf(rows),List.copyOf(issues),candidates.size(),List.copyOf(candidates),coincidences,found.groups(),valid);
    }
    /** Los grupos de envíos parecidos de la vista previa, con todos sus datos lado a lado. */
    public List<GroupView> comparisons(Preview preview) {
        if(preview.groups().isEmpty()) return List.of();
        var b=batch(preview.batchId()); var mapping=revision(b.id(),preview.revisionId()).mapping(); var questions=publications.get(b.versionId()).content().definition().questions();
        var excluded=duplicates.excluded();
        var stored=duplicates.stored().members(preview.groups().stream().flatMap(g->g.responseIds().stream()).toList(),id->!excluded.contains(id));
        var rows=new HashMap<Integer,Row>(); preview.rows().forEach(r->rows.put(r.number(),r));
        return preview.groups().stream().map(group->{
            var members=new ArrayList<SubmissionComparison.Member>();
            for(int number:group.rows()) {
                var row=rows.get(number); var cells=new LinkedHashMap<String,SubmissionComparison.Cell>();
                for(var question:questions) {
                    var texts=row.validation().answers().getOrDefault(question.id(),List.of()).stream()
                            .map(value->question.options().stream().filter(o->o.value().equals(value)).map(Question.Option::label).findFirst().orElse(value)).toList();
                    cells.put(StoredSubmissions.question(question.id()),new SubmissionComparison.Cell(question.label(),
                            SubmissionComparison.text(texts,String.valueOf(row.validation().states().get(question.id()))),true));
                }
                cells.putAll(StoredSubmissions.sourceCells(b.table().getFirst(),row.cells(),mapping));
                members.add(new SubmissionComparison.Member(String.valueOf(number),null,number,b.fileName(),StoredSubmissions.date(row.externalDate()),true,cells));
            }
            group.responseIds().forEach(id->members.add(stored.get(id)));
            return new GroupView(group,SubmissionComparison.of(members));
        }).toList();
    }
    @Transactional
    public List<String> confirm(String batchId,String revisionId,String previewHash,boolean overlapReviewed,String actor) {
        return confirm(batchId,revisionId,previewHash,overlapReviewed,overlapReviewed,List.of(),actor);
    }
    /** Importa sin decidir los grupos: las filas indicadas se omiten y las demás coincidencias quedan pendientes de revisión. */
    @Transactional
    public List<String> confirm(String batchId,String revisionId,String previewHash,boolean overlapReviewed,
                                boolean coincidencesReviewed,List<Integer> skippedRows,String actor) {
        return confirm(batchId,revisionId,previewHash,overlapReviewed,coincidencesReviewed,
                preview->new Selection(new TreeSet<>(skippedRows==null?List.<Integer>of():skippedRows),Map.of(),Map.of()),actor);
    }
    /** Importa con una decisión para cada grupo de envíos parecidos, tomada con todos sus datos a la vista. */
    @Transactional
    public List<String> confirm(String batchId,String revisionId,String previewHash,boolean overlapReviewed,Map<Integer,GroupChoice> choices,String actor) {
        return confirm(batchId,revisionId,previewHash,overlapReviewed,true,preview->selection(preview,choices),actor);
    }
    private Selection selection(Preview preview,Map<Integer,GroupChoice> choices) {
        var skipped=new TreeSet<Integer>(); var rows=new TreeMap<Integer,Boolean>(); var responseIds=new TreeMap<String,Boolean>();
        for(var view:comparisons(preview)) {
            var group=view.group(); String name="grupo "+group.number(); var choice=choices.get(group.number());
            if(choice==null || choice.mode()==null) throw invalid("Elige qué hacer con el "+name+" de envíos parecidos antes de confirmar.");
            switch(choice.mode()) {
                case "DESPUES" -> { }
                case "TODOS" -> { group.rows().forEach(row->rows.put(row,true)); group.responseIds().forEach(id->responseIds.put(id,true)); }
                case "RECIENTE" -> {
                    var recent=view.comparison().mostRecent();
                    if(recent==null) throw invalid("En el "+name+" falta la fecha de algún envío o hay un empate; elige envío por envío.");
                    for(var member:view.comparison().members()) {
                        boolean counts=member.key().equals(recent.key());
                        if(member.stored()) responseIds.put(member.responseId(),counts); else rows.put(member.fileRow(),counts);
                    }
                }
                case "ELEGIR" -> {
                    for(int row:group.rows()) switch(Objects.toString(choice.rows().get(row),"")) {
                        case "CONTAR" -> rows.put(row,true);
                        case "NO_CONTAR" -> rows.put(row,false);
                        case "OMITIR" -> skipped.add(row);
                        default -> throw invalid("Elige qué hacer con la fila "+row+".");
                    }
                    for(String id:group.responseIds()) switch(Objects.toString(choice.responses().get(id),"")) {
                        case "CONTAR" -> responseIds.put(id,true);
                        case "NO_CONTAR" -> responseIds.put(id,false);
                        default -> throw invalid("Elige si los envíos ya guardados del "+name+" cuentan.");
                    }
                    if(group.rows().stream().noneMatch(row->rows.getOrDefault(row,false)) && group.responseIds().stream().noneMatch(id->responseIds.getOrDefault(id,false)))
                        throw invalid("En el "+name+" al menos un envío debe contar en los resultados.");
                }
                default -> throw invalid("Decisión no admitida para el "+name+".");
            }
        }
        return new Selection(skipped,rows,responseIds);
    }
    private List<String> confirm(String batchId,String revisionId,String previewHash,boolean overlapReviewed,boolean coincidencesReviewed,
                                 java.util.function.Function<Preview,Selection> choose,String actor) {
        var b=batch(batchId); publications.lockForCapture(b.versionId()); jdbc.queryForMap("SELECT id FROM csv_import_batch WHERE id = ? FOR UPDATE",batchId);
        var confirmed=jdbc.queryForList("SELECT mapping_id, preview_hash FROM csv_import_confirmation WHERE batch_id = ?",batchId);
        if(!confirmed.isEmpty()) {
            var prior=confirmed.getFirst(); if(!revisionId.equals(prior.get("mapping_id"))) throw new ResponseStatusException(HttpStatus.CONFLICT,"Este lote ya se confirmó con otra revisión. Se conserva la vista previa nueva, pero su incorporación requiere reconciliar las respuestas existentes.");
            var current=preview(batchId,revisionId);
            if(!previewHash.equals(prior.get("preview_hash")) && !previewHash.equals(current.hash())) throw new ResponseStatusException(HttpStatus.CONFLICT,"La vista previa no corresponde al lote confirmado.");
            var evidence=jdbc.queryForList("SELECT evidence_json FROM csv_import_row WHERE batch_id=? ORDER BY row_number LIMIT 1",String.class,batchId);
            var saved=evidence.isEmpty()?null:CanonicalJson.read(evidence.getFirst(),Map.class).get("skipped_rows");
            if(!List.copyOf(choose.apply(current).skipped()).equals(saved==null?List.of():saved))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"Este lote ya se confirmó con otra selección de filas.");
            List<String> ids=imported(batchId); ids.forEach(captures::input); return ids;
        }
        var preview=preview(batchId,revisionId);
        if(!preview.hash().equals(previewHash)) throw new ResponseStatusException(HttpStatus.CONFLICT,"La vista previa cambió. Revísala antes de confirmar.");
        if(!preview.valid()) throw invalid("Hay errores o evidencia pendiente; no se importó ninguna fila.");
        if(preview.overlaps()>0 && !overlapReviewed) throw invalid("Revisa los candidatos a solapamiento antes de confirmar. No se deduplican personas por coincidencias.");
        var selection=choose.apply(preview); var skipped=selection.skipped();
        if(!preview.coincidences().isEmpty()&&!coincidencesReviewed)throw invalid("Revisa las coincidencias de filas y datos personales antes de confirmar.");
        var reviewable=preview.coincidences().stream().map(ImportCoincidences.Review::row).toList();
        if(!reviewable.containsAll(skipped)||skipped.size()==preview.rows().size())
            throw invalid("Solo puedes omitir filas con coincidencias y debes conservar al menos un envío.");
        actor=text(actor,100,true); var mapping=revision(batchId,revisionId); var created=new LinkedHashMap<Integer,String>();
        for(Row row:preview.rows()) {
            if(skipped.contains(row.number()))continue;
            String token=UUID.nameUUIDFromBytes(("csv:"+batchId+":"+row.number()).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            boolean historical=historical(mapping.mapping());
            String id=historical?responses.saveHistoricalImport(b.versionId(),token,row.validation()):responses.savePublished(b.versionId(),token,row.validation());
            created.put(row.number(),id);
            String captureHash=jdbc.queryForObject("SELECT capture_hash FROM response_capture WHERE response_id=?",String.class,id);
            String rawHash=CanonicalJson.hash(row.cells());
            var evidence=map("batch_id",batchId,"mapping_id",revisionId,"row_number",row.number(),"response_id",id,"source_hash",b.sourceHash(),"mapping_hash",mapping.hash(),"raw_row_hash",rawHash,
                    "capture_hash",captureHash,"platform_declared",b.platform(),"external_date",row.externalDate(),"date_precision",mapping.mapping().dateColumn()<0?"SIN_COLUMNA_DECLARADA":datePrecision(row.externalDate()),
                    "external_id",row.externalId(),"external_id_status",mapping.mapping().externalIdColumn()<0?"SIN_COLUMNA_DECLARADA":row.externalId().isBlank()?"VACIO_EN_FUENTE":"PROPORCIONADO_EN_FUENTE",
                    "overlap_reviewed",overlapReviewed,"overlap_candidates",preview.candidates());
            if(!preview.coincidences().isEmpty()){
                evidence.put("skipped_rows",List.copyOf(skipped));
                if(!selection.uncounted().isEmpty())evidence.put("uncounted_rows",selection.uncounted());
                evidence.put("coincidences_reviewed",coincidencesReviewed);
                evidence.put("coincidence_review_hash",CanonicalJson.hash(preview.coincidences()));
            }
            if(historical) { evidence.put("receipt_mode",HISTORICAL_VALUE); evidence.put("consent_status","NO_REGISTRADO_EN_FUENTE"); evidence.put("receipt_evidence",mapping.mapping().consentEvidence()); }
            if(sheet(b.delimiter())>0) { evidence.put("source_format","XLSX"); evidence.put("source_sheet",sheet(b.delimiter())); evidence.put("source_sheet_name",XlsxFile.open(original(batchId)).sheets().get(sheet(b.delimiter())-1).name()); }
            jdbc.update("INSERT INTO csv_import_row (batch_id, row_number, mapping_id, response_id, raw_row_json, raw_row_hash, capture_hash, evidence_json, evidence_hash) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    batchId,row.number(),revisionId,id,CanonicalJson.json(row.cells()),rawHash,captureHash,CanonicalJson.json(evidence),CanonicalJson.hash(evidence));
        }
        jdbc.update("INSERT INTO csv_import_confirmation (batch_id, mapping_id, preview_hash, overlap_reviewed, actor, created_at) VALUES (?, ?, ?, ?, ?, ?)",batchId,revisionId,previewHash,overlapReviewed,actor,OffsetDateTime.now(ZoneOffset.UTC));
        if(!preview.groups().isEmpty()) {
            // Cada coincidencia queda en «Envíos duplicados»: decidida si se decidió aquí o pendiente si no.
            duplicates.register(created.values());
            var counts=new LinkedHashMap<>(selection.responses());
            selection.rows().forEach((row,value)->counts.put(created.get(row),value));
            if(!counts.isEmpty()) duplicates.choose(counts,actor);
        }
        var ids=imported(batchId); ids.forEach(captures::input); return ids;
    }
    /** Contact field a form platform recorded automatically (not a survey question), kept in the stored original row. */
    public record PlatformField(String header,String value) {}
    public static boolean platformEmailHeader(String header){return header!=null && PLATFORM_EMAIL_HEADERS.contains(ImportSuggestions.normalize(header));}
    private static final Set<String> PLATFORM_EMAIL_HEADERS=Set.of("direccion de correo electronico","correo electronico","email address","email","correo");
    /** Columns that Google or Microsoft Forms add by themselves: kept as platform data, never as questions. */
    private static final Set<String> PLATFORM_OTHER_HEADERS=Set.of("nombre","name","id","hora de inicio","start time","hora de finalizacion","completion time","marca temporal","timestamp");
    public static boolean platformHeader(String header){return platformEmailHeader(header) || header!=null && PLATFORM_OTHER_HEADERS.contains(ImportSuggestions.normalize(header));}
    /**
     * Reads, from the verified original row of an imported response, the platform e-mail column that no question
     * uses. It is shown to administrators only; it is not an answer, a question or part of an analysis set.
     */
    public List<PlatformField> platformFields(String responseId) {
        var rows=jdbc.queryForList("SELECT r.batch_id, r.raw_row_json, m.mapping_json FROM csv_import_row r JOIN csv_import_mapping m ON m.id = r.mapping_id AND m.batch_id = r.batch_id WHERE r.response_id = ?",responseId);
        if(rows.isEmpty()) return List.of();
        var row=rows.getFirst();
        List<?> cells=CanonicalJson.read((String)row.get("raw_row_json"),List.class);
        Mapping mapping=CanonicalJson.read((String)row.get("mapping_json"),Mapping.class);
        var used=new HashSet<Integer>(); mapping.columns().forEach(c->used.add(c.index()));
        used.add(mapping.consentColumn()); used.add(mapping.dateColumn()); used.add(mapping.externalIdColumn());
        var headers=batch((String)row.get("batch_id")).table().getFirst();
        var result=new ArrayList<PlatformField>();
        for(int i=0;i<headers.size() && i<cells.size();i++)
            if(!used.contains(i) && platformHeader(headers.get(i)) && !String.valueOf(cells.get(i)).isBlank())
                result.add(new PlatformField(headers.get(i).strip(),String.valueOf(cells.get(i)).strip()));
        return List.copyOf(result);
    }
    public List<String> imported(String batchId) { return jdbc.queryForList("SELECT response_id FROM csv_import_row WHERE batch_id = ? ORDER BY row_number",String.class,batchId); }
    public List<Summary> recent() { return jdbc.query("SELECT id, file_name, version_id, created_at FROM csv_import_batch ORDER BY created_at DESC, id DESC LIMIT 100",(rs,n)->new Summary(rs.getString(1),rs.getString(2),rs.getString(3),rs.getObject(4,OffsetDateTime.class).toInstant().toString())); }
    public List<Summary> recentForVersion(String versionId) { return jdbc.query("SELECT id, file_name, version_id, created_at FROM csv_import_batch WHERE version_id = ? ORDER BY created_at DESC, id DESC LIMIT 100",(rs,n)->new Summary(rs.getString(1),rs.getString(2),rs.getString(3),rs.getObject(4,OffsetDateTime.class).toInstant().toString()),versionId); }
    private String cell(List<String> cells,int index) { return index<0?"":cells.get(index); }
    private String datePrecision(String date) {
        if(date.isBlank()) return "NO_PROPORCIONADA";
        var match=java.util.regex.Pattern.compile("(?i)T\\d{2}:\\d{2}(?::(\\d{2})(?:\\.(\\d+))?)?").matcher(date);
        if(!match.find()) return "SIN_PRECISION_IDENTIFICADA";
        return match.group(1)==null?"MINUTO":match.group(2)==null?"SEGUNDO":"FRACCION_SEGUNDO_"+match.group(2).length();
    }
    private void index(int i,int n) { if(i < -1 || i>=n) throw invalid("Índice de columna no válido."); }
    private void require(Set<String> allowed,String value,String message) { if(value==null || !allowed.contains(value)) throw invalid(message); }
    private String text(String value,int max,boolean required) { if(value==null || value.length()>max || required && value.isBlank() || value.indexOf('\0')>=0) throw invalid("Texto requerido ausente o demasiado largo."); return value; }
    private IllegalArgumentException invalid(String m) { return new IllegalArgumentException(m); }
    private ResponseStatusException missing(String m) { return new ResponseStatusException(HttpStatus.NOT_FOUND,m); }
    private IllegalStateException corrupt() { return new IllegalStateException("El original o las correspondencias no coinciden con sus huellas."); }
    public static Map<String,Object> map(Object... pairs) { var m=new LinkedHashMap<String,Object>(); for(int i=0;i<pairs.length;i+=2) m.put((String)pairs[i],pairs[i+1]); return m; }
}

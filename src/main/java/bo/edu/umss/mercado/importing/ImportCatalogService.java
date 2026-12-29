package bo.edu.umss.mercado.importing;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.survey.DraftSurveyService;
import bo.edu.umss.mercado.survey.Question;
import bo.edu.umss.mercado.survey.SurveyPublicationService;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Receives observed labels into a draft without rewriting the source publication or file. */
@Service
public class ImportCatalogService {
    /** convertToMultiple: a single-choice question received cells with several recognized options. */
    public record Proposal(String questionId, String question, List<String> labels, boolean convertToMultiple) {
        public Proposal { labels = List.copyOf(labels); }
        public Proposal(String questionId, String question, List<String> labels) { this(questionId, question, labels, false); }
    }

    private static boolean single(Question q) { return q.type().equals("radio") || q.type().equals("select"); }

    private static Question asMultiple(Question q, List<Question.Option> options) {
        return new Question(q.id(), q.section(), q.label(), "checkbox", q.required(), options, q.dependsOn(), q.dependsValue(),
                q.required() ? 1 : 0, options.size(), q.hint(), q.min(), q.max());
    }

    private final CsvImportService imports;
    private final SurveyPublicationService publications;
    private final DraftSurveyService drafts;

    public ImportCatalogService(CsvImportService imports, SurveyPublicationService publications, DraftSurveyService drafts) {
        this.imports = imports;
        this.publications = publications;
        this.drafts = drafts;
    }

    @Transactional(readOnly = true)
    public List<Proposal> proposals(String batchId, String revisionId) {
        var preview = imports.preview(batchId, revisionId);
        var batch = imports.batch(batchId);
        var mapping = imports.revision(batchId, revisionId).mapping();
        return proposals(publications.get(batch.versionId()).content().definition(), mapping, preview.rows());
    }

    /** Format differences found with a mapping that need not be saved yet: the pre-review of the batch page. */
    public record Precheck(List<Proposal> catalog, List<TextConversion> text) {
        public Precheck { catalog = List.copyOf(catalog); text = List.copyOf(text); }
        public boolean isEmpty() { return catalog.isEmpty() && text.isEmpty(); }
    }

    @Transactional(readOnly = true)
    public Precheck precheck(String batchId, CsvImportService.Mapping shown) {
        var batch = imports.batch(batchId);
        var version = publications.get(batch.versionId());
        var mapping = lenient(shown);
        var rows = imports.rows(batch, mapping, version);
        var definition = version.content().definition();
        return new Precheck(proposals(definition, mapping, rows), textConversions(definition, mapping, rows));
    }

    /** Reads choices with the lenient mixed rules and without consent, so only format differences remain. */
    static CsvImportService.Mapping lenient(CsvImportService.Mapping shown) {
        return new CsvImportService.Mapping(shown.columns(), -2, CsvImportService.HISTORICAL_VALUE, shown.dateColumn(), shown.externalIdColumn(),
                shown.optionMode(), Set.of("AUTO", "JSON").contains(shown.multipleSeparator()) ? "MIXTO_V1" : shown.multipleSeparator(),
                false, "", CsvImportService.HISTORICAL_ACK);
    }

    static List<Proposal> proposals(bo.edu.umss.mercado.survey.SurveyDefinition definition, CsvImportService.Mapping mapping, List<CsvImportService.Row> rows) {
        var proposals = new ArrayList<Proposal>();
        for (var question : definition.questions()) {
            boolean singleChoice = single(question);
            if (!question.type().equals("checkbox") && !singleChoice) continue;
            var column = mapping.columns().stream().filter(c -> c.questionId().equals(question.id())).findFirst();
            if (column.isEmpty() || column.get().index() < 0) continue;
            // A single-choice question is read with the multiple-choice rules only to detect several selections.
            var probe = singleChoice ? asMultiple(question, question.options()) : question;
            var labels = new LinkedHashSet<String>();
            boolean multiple = false;
            for (var row : rows) {
                if (!row.errors().containsKey(question.id())) continue;
                String raw = row.cells().get(column.get().index());
                if (singleChoice) {
                    try {
                        if (ImportSuggestions.options(probe, raw, mapping.optionMode(), mapping.multipleSeparator()).size() > 1) { multiple = true; continue; }
                    } catch (IllegalArgumentException ignored) { }
                }
                var unknown = ImportSuggestions.unrecognizedOptions(probe, raw, mapping.optionMode(), mapping.multipleSeparator());
                if (singleChoice && !unknown.isEmpty()) multiple = true;
                if (singleChoice && unknown.isEmpty() && mapping.multipleSeparator().equals("MIXTO_V1") && !mapping.optionMode().equals("CODIGOS")
                        && raw != null && !raw.isBlank() && ImportSuggestions.matchingSourceOptions(question.options(), raw, mapping.optionMode()).isEmpty())
                    unknown = List.of(raw.replace(' ', ' ').replace(' ', ' ').strip());
                labels.addAll(unknown);
                if (labels.size() >= 100) break;
            }
            var bounded = labels.stream().filter(s -> s != null && !s.isBlank() && s.length() <= 1000).limit(100).toList();
            if (!bounded.isEmpty() || multiple) proposals.add(new Proposal(question.id(), question.label(), bounded, multiple));
        }
        return List.copyOf(proposals);
    }

    @Transactional
    public String prepare(String batchId, String revisionId, String expectedHash, String questionId,
                          List<String> labels, String actor) {
        return prepare(batchId, revisionId, expectedHash, questionId, labels, false, actor);
    }

    @Transactional
    public String prepare(String batchId, String revisionId, String expectedHash, String questionId,
                          List<String> labels, boolean convertToMultiple, String actor) {
        actor(actor);
        var preview = imports.preview(batchId, revisionId);
        if (!Objects.equals(preview.hash(), expectedHash))
            throw conflict("La vista previa cambió. Revisa las discrepancias antes de preparar la adaptación.");
        var optionMode = imports.revision(batchId, revisionId).mapping().optionMode();
        if (labels == null) labels = List.of();
        if ((labels.isEmpty() && !convertToMultiple) || labels.size() > 100 || new HashSet<>(labels).size() != labels.size())
            throw new IllegalArgumentException("Selecciona los valores observados que deseas conservar en el borrador.");
        var proposal = proposals(batchId, revisionId).stream().filter(p -> p.questionId().equals(questionId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No hay valores nuevos reconocibles para esta pregunta."));
        if (!proposal.labels().containsAll(labels))
            throw new IllegalArgumentException("La selección no coincide con los valores observados en esta vista previa.");
        if (convertToMultiple && !proposal.convertToMultiple())
            throw new IllegalArgumentException("Esta vista previa no muestra varias selecciones en esta pregunta; no se cambia su tipo.");

        var batch = imports.batch(batchId);
        var source = publications.get(batch.versionId());
        var sourceQuestion = source.content().definition().questions().stream().filter(q -> q.id().equals(questionId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Pregunta de origen no encontrada."));
        String draftId = publications.successor(source.id(), actor);
        var draft = drafts.get(draftId);
        var item = draft.items().stream().filter(i -> i.question().id().equals(questionId)).findFirst()
                .orElseThrow(() -> conflict("La pregunta ya no existe en el borrador. Revisa sus cambios antes de adaptar la importación."));
        var question = item.question();
        if (!draft.surveyId().equals(source.surveyId()) || !question.type().equals(sourceQuestion.type())
                || !question.options().containsAll(sourceQuestion.options()))
            throw conflict("El borrador cambió las opciones originales de esta pregunta. Revisa sus cambios antes de adaptar la importación.");
        Question updated = adjusted(question, labels, convertToMultiple, optionMode);
        if (updated.equals(question)) return draftId;
        drafts.question(draftId, draft.revision(), item.sectionId(), updated, false, actor);
        return draftId;
    }

    /** Adds observed labels with OBS_ codes and, if asked, turns a single-choice question into multiple choice. */
    static Question adjusted(Question question, List<String> labels, boolean convertToMultiple, String optionMode) {
        var options = new ArrayList<>(question.options());
        for (String label : labels) {
            var existing = ImportSuggestions.matchingSourceOptions(options, label, optionMode);
            if (existing.size() > 1)
                throw conflict("El borrador tiene opciones ambiguas para este valor observado. Revisa las opciones antes de continuar.");
            if (existing.size() == 1) continue;
            String code = "OBS_" + CanonicalJson.hash(label).substring(0, 12);
            if (options.stream().anyMatch(o -> o.value().equals(code)))
                throw conflict("El código del valor observado ya tiene otro texto en el borrador. Revisa las opciones.");
            options.add(new Question.Option(code, label));
        }
        if (options.size() > 100) throw new IllegalArgumentException("La adaptación superaría las 100 opciones por pregunta.");
        if (options.equals(question.options()) && (!convertToMultiple || question.type().equals("checkbox"))) return question;
        Question updated;
        if (convertToMultiple) updated = asMultiple(question, options);
        else {
            int maximum = question.maxSelections() == question.options().size() ? options.size() : question.maxSelections();
            updated = new Question(question.id(), question.section(), question.label(), question.type(), question.required(),
                    options, question.dependsOn(), question.dependsValue(), question.minSelections(), maximum,
                    question.hint(), question.min(), question.max());
        }
        return updated;
    }

    static Question asText(Question q, String target) {
        return new Question(q.id(), q.section(), q.label(), target, q.required(), List.of(), q.dependsOn(), q.dependsValue(), 0, 1, q.hint(), null, null);
    }

    /** A number, email, phone or URL question whose source values do not fit its format. */
    public record TextConversion(String questionId, String question, String type, List<String> examples, String target) {
        public TextConversion { examples = List.copyOf(examples); }
    }
    private static final Set<String> FORMATTED = Set.of("number", "email", "tel", "url");

    @Transactional(readOnly = true)
    public List<TextConversion> textConversions(String batchId, String revisionId) {
        var preview = imports.preview(batchId, revisionId);
        var mapping = imports.revision(batchId, revisionId).mapping();
        var definition = publications.get(imports.batch(batchId).versionId()).content().definition();
        return textConversions(definition, mapping, preview.rows());
    }

    static List<TextConversion> textConversions(bo.edu.umss.mercado.survey.SurveyDefinition definition, CsvImportService.Mapping mapping, List<CsvImportService.Row> rows) {
        var result = new ArrayList<TextConversion>();
        for (var question : definition.questions()) {
            if (!FORMATTED.contains(question.type())) continue;
            var column = mapping.columns().stream().filter(c -> c.questionId().equals(question.id())).findFirst();
            if (column.isEmpty() || column.get().index() < 0) continue;
            var examples = new LinkedHashSet<String>();
            boolean anyLong = false;
            for (var row : rows) {
                String raw = row.cells().get(column.get().index());
                if (raw == null || raw.isBlank()) continue;
                if (raw.length() > 1000 || raw.contains("\n")) anyLong = true;
                if (row.errors().containsKey(question.id()) && examples.size() < 5) examples.add(raw.strip());
            }
            if (!examples.isEmpty()) result.add(new TextConversion(question.id(), question.label(), question.type(), List.copyOf(examples), anyLong ? "textarea" : "text"));
        }
        return List.copyOf(result);
    }

    /** Converts a formatted question to free text in a successor draft; the source values are kept as written. */
    @Transactional
    public String convertToText(String batchId, String revisionId, String expectedHash, String questionId, String actor) {
        actor(actor);
        if (!Objects.equals(imports.preview(batchId, revisionId).hash(), expectedHash))
            throw conflict("La vista previa cambió. Revisa las discrepancias antes de preparar la adaptación.");
        var conversion = textConversions(batchId, revisionId).stream().filter(c -> c.questionId().equals(questionId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Esta vista previa no muestra valores con otro formato en esta pregunta; no se cambia su tipo."));
        var source = publications.get(imports.batch(batchId).versionId());
        String draftId = publications.successor(source.id(), actor);
        var draft = drafts.get(draftId);
        var item = draft.items().stream().filter(i -> i.question().id().equals(questionId)).findFirst()
                .orElseThrow(() -> conflict("La pregunta ya no existe en el borrador. Revisa sus cambios antes de adaptar la importación."));
        var q = item.question();
        if (!q.type().equals(conversion.type()))
            throw conflict("El borrador cambió el tipo de esta pregunta. Revísalo antes de adaptar la importación.");
        var updated = asText(q, conversion.target());
        drafts.question(draftId, draft.revision(), item.sectionId(), updated, false, actor);
        return draftId;
    }

    @Transactional
    public String reuse(String batchId, String targetVersion, String actor) {
        actor(actor);
        var batch = imports.batch(batchId);
        var source = publications.get(batch.versionId());
        var target = publications.lockForCapture(targetVersion);
        if (!target.surveyId().equals(source.surveyId()))
            throw new IllegalArgumentException("Selecciona una versión de la misma encuesta para reutilizar este archivo.");
        if (!target.status().equals("PUBLICADA"))
            throw conflict("Publica primero la versión adaptada antes de revisar el archivo en ella.");
        return imports.upload(target.id(), batch.fileName(), imports.original(batchId), batch.delimiter(), batch.platform(), actor);
    }

    private static void actor(String actor) {
        if (actor == null || actor.isBlank() || actor.length() > 100)
            throw new IllegalArgumentException("El administrador no es válido.");
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}

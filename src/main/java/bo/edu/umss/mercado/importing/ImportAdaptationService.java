package bo.edu.umss.mercado.importing;

import bo.edu.umss.mercado.survey.DraftSurveyService;
import bo.edu.umss.mercado.survey.OfficialSurveyTemplates;
import bo.edu.umss.mercado.survey.PublishedSurvey;
import bo.edu.umss.mercado.survey.Question;
import bo.edu.umss.mercado.survey.SurveyDefinition;
import bo.edu.umss.mercado.survey.SurveyPublicationService;
import bo.edu.umss.mercado.survey.VariableNames;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Adapts a survey to a source file that did not collect some of its questions. The published version is never
 * modified: a successor version without those questions is published (not activated) and the same original
 * file is registered as a new batch for it. No answer is invented for the removed questions.
 */
@Service
public class ImportAdaptationService {
    public record Adaptation(String versionId, String batchId, Set<String> removed) {}
    private final CsvImportService imports;
    private final SurveyPublicationService publications;
    private final DraftSurveyService drafts;
    private final JdbcTemplate jdbc;
    private final OfficialSurveyTemplates templates;
    public ImportAdaptationService(CsvImportService imports, SurveyPublicationService publications, DraftSurveyService drafts, JdbcTemplate jdbc, OfficialSurveyTemplates templates) {
        this.imports = imports; this.publications = publications; this.drafts = drafts; this.jdbc = jdbc; this.templates = templates;
    }

    /** Lote registrado y, si el archivo se llevó a otra versión, los códigos de la elegida y de la usada y qué cambia entre ellas. */
    public record Placement(String batchId, String chosen, String used, List<String> changes) {
        public Placement { changes = List.copyOf(changes); }
        public boolean moved() { return !chosen.equals(used); }
    }

    /**
     * Registra un archivo en la versión que tiene sus mismas preguntas. Las versiones para recibir respuestas nuevas de las
     * dos encuestas oficiales piden algunos datos de otra forma (años y desempleo como números, preguntas añadidas), así que
     * el archivo oficial no encaja en ellas: se usa la versión publicada con las preguntas del archivo o, si no existe, se
     * publica una sin activarla. La versión elegida, su enlace y sus respuestas no cambian.
     */
    @Transactional
    public Placement place(String versionId, String name, byte[] bytes, String delimiter, String platform, String actor) {
        String separator = "AUTO".equals(delimiter) ? CsvFile.detectDelimiter(bytes) : delimiter;
        // Bloquea la encuesta: dos subidas a la vez no publican dos versiones iguales.
        var version = publications.lockForCapture(versionId);
        String target = versionId;
        var batch = new CsvImportService.Batch("", versionId, name, CsvFile.hash(bytes), separator, platform, CsvImportService.table(bytes, separator));
        var questions = version.status().equals("PUBLICADA") && !importedHere(batch) ? sourceQuestions(batch, version) : Optional.<List<Question>>empty();
        if (questions.isPresent()) target = published(version, questions.get(), batch)
                .or(() -> hasDraft(version.surveyId()) ? Optional.empty() : Optional.of(publishSource(version, questions.get(), name, actor))).orElse(versionId);
        String id = imports.upload(target, name, bytes, separator, platform, actor);
        return new Placement(id, version.code(), publications.get(target).code(), target.equals(versionId) ? List.of() : changes(questions.orElseThrow(), version, batch));
    }

    /** Cambia a la versión con las preguntas del archivo un lote que ya estaba registrado en otra. */
    @Transactional
    public Placement useSource(String batchId, String actor) {
        var batch = imports.batch(batchId);
        var version = publications.lockForCapture(batch.versionId());
        if (!version.status().equals("PUBLICADA")) throw new ResponseStatusException(HttpStatus.GONE, "La versión está cerrada.");
        var questions = sourceQuestions(batch, version)
                .orElseThrow(() -> new IllegalArgumentException("Este archivo no corresponde a las preguntas de la encuesta oficial. Revisa las columnas una por una."));
        String target = published(version, questions, batch).orElse(null);
        if (target == null) { requireNoDraft(version.surveyId()); target = publishSource(version, questions, batch.fileName(), actor); }
        String id = imports.upload(target, batch.fileName(), imports.original(batchId), batch.delimiter(), batch.platform(), actor);
        return new Placement(id, version.code(), publications.get(target).code(), changes(questions, version, batch));
    }

    /** Qué cambiaría al usar las preguntas del archivo; vacío si la versión del lote ya le sirve o no es una encuesta oficial. */
    public List<String> sourceChanges(CsvImportService.Batch batch, SurveyPublicationService.Version version) {
        if (!version.status().equals("PUBLICADA")) return List.of();
        return sourceQuestions(batch, version).map(target -> changes(target, version, batch)).orElse(List.of());
    }

    /** Los campos que se guardan de otra forma y los que no se incluyen; lo que falta en el archivo lo muestra el panel. */
    private static List<String> changes(List<Question> target, SurveyPublicationService.Version version, CsvImportService.Batch batch) {
        var current = version.content().definition().questions();
        var now = byId(current); var then = byId(target);
        var proposal = propose(target, version, batch);
        // El desempleo es el mismo dato pedido de otra forma: no se anuncia como un campo que se pierde.
        boolean months = now.containsKey("meses_desempleado") && then.containsKey("tiempo_desempleado");
        var changes = new ArrayList<String>();
        for (var q : target) {
            if (missing(proposal, q.id())) continue;
            String title = VariableNames.of(q.label());
            if (!now.containsKey(q.id())) changes.add(title + ": se guarda como viene en el archivo" + (months && q.id().equals("tiempo_desempleado") ? ", no en meses." : "."));
            else if (!now.get(q.id()).type().equals(q.type())) changes.add(title + ": se guarda como texto, como viene en el archivo.");
        }
        for (var q : current) if (!then.containsKey(q.id()) && !(months && q.id().equals("meses_desempleado")))
            changes.add(VariableNames.of(q.label()) + ": no se incluye, porque el archivo no lo trae.");
        return changes.isEmpty() ? List.of("Las preguntas quedan sin las condiciones que se usan para recibir respuestas nuevas.") : List.copyOf(changes);
    }

    private static Map<String, Question> byId(List<Question> questions) {
        var result = new LinkedHashMap<String, Question>();
        questions.forEach(q -> result.put(q.id(), q));
        return result;
    }

    /** Las preguntas del archivo oficial, solo si se parecen a las de la versión y con ellas quedan menos diferencias. */
    private Optional<List<Question>> sourceQuestions(CsvImportService.Batch batch, SurveyPublicationService.Version version) {
        String key = version.content().sourceSlug();
        if (!OfficialSurveyTemplates.hasCollectionDefaults(key) || batch.table().size() < 2) return Optional.empty();
        try {
            var current = version.content().definition().questions();
            var shown = propose(current, version, batch);
            var mapped = new HashSet<String>();
            shown.mapping().columns().forEach(c -> { if (c.index() >= 0) mapped.add(c.questionId()); });
            if (OfficialSurveyTemplates.collectionOnly(key, current).stream().anyMatch(mapped::contains)) return Optional.empty();
            var target = templates.sourceQuestions(key, current, true);
            var proposal = propose(target, version, batch);
            if (missing(proposal, "tiempo_desempleado")) {
                target = templates.sourceQuestions(key, current, false);
                proposal = propose(target, version, batch);
            }
            if (target.equals(current) || proposal.matched() * 2 < target.size()) return Optional.empty();
            return differences(target, proposal, version, batch) < differences(current, shown, version, batch) ? Optional.of(target) : Optional.empty();
        } catch (IllegalArgumentException unreadable) {
            return Optional.empty();
        }
    }

    private static boolean missing(ImportSuggestions.Proposal proposal, String id) {
        return proposal.mapping().columns().stream().anyMatch(c -> c.questionId().equals(id) && c.index() < 0);
    }

    private static SurveyDefinition with(SurveyPublicationService.Version version, List<Question> questions) {
        var d = version.content().definition();
        return new SurveyDefinition(d.slug(), d.title(), d.description(), d.version(), questions);
    }

    private static ImportSuggestions.Proposal propose(List<Question> questions, SurveyPublicationService.Version version, CsvImportService.Batch batch) {
        return ImportSuggestions.propose(with(version, questions), batch.table(), CsvImportService.sheet(batch.delimiter()) > 0);
    }

    /** Preguntas sin columna, columnas sin pregunta y preguntas con valores que no admiten, con recepción histórica. */
    private int differences(List<Question> questions, ImportSuggestions.Proposal proposal, SurveyPublicationService.Version version, CsvImportService.Batch batch) {
        var content = version.content();
        var candidate = new SurveyPublicationService.Version(version.id(), version.surveyId(), version.slug(), version.code(), version.title(), version.status(),
                version.revision(), version.publishedAt(), version.closedAt(), version.hash(), new PublishedSurvey(content.schemaVersion(), content.surveyId(),
                content.studyId(), with(version, questions), content.sections(), content.items(), content.sourceSlug(), content.sourceVersion()), version.active());
        var mapping = ImportCatalogService.lenient(proposal.mapping());
        var affected = new HashSet<String>();
        mapping.columns().forEach(c -> { if (c.index() < 0) affected.add(c.questionId()); });
        imports.rows(batch, mapping, candidate).forEach(row -> affected.addAll(row.errors().keySet()));
        return affected.size() + extraColumns(batch.table(), usedColumns(mapping)).size();
    }

    /** Una versión ya publicada de la misma encuesta con esas preguntas; primero la que ya tiene este archivo. */
    private Optional<String> published(SurveyPublicationService.Version version, List<Question> questions, CsvImportService.Batch batch) {
        var same = publications.publishedForSurvey(version.surveyId()).stream().map(SurveyPublicationService.Summary::id)
                .filter(id -> publications.get(id).content().definition().questions().equals(questions)).toList();
        var holding = jdbc.queryForList("SELECT version_id FROM csv_import_batch WHERE source_hash = ? AND source_sheet = ?", String.class,
                batch.sourceHash(), CsvImportService.sheet(batch.delimiter()));
        return same.stream().filter(holding::contains).findFirst().or(() -> same.stream().findFirst());
    }

    private String publishSource(SurveyPublicationService.Version version, List<Question> questions, String fileName, String actor) {
        String successor = publications.successor(version.id(), actor);
        drafts.sourceForImport(successor, drafts.get(successor).revision(), questions, "Versión con las preguntas como vienen en el archivo «" + fileName
                + "», a partir de " + version.code() + ". Sirve para importar ese archivo; no se inventan respuestas.", actor);
        publications.publish(successor, drafts.get(successor).revision(), actor);
        return successor;
    }

    private boolean importedHere(CsvImportService.Batch batch) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM csv_import_batch b JOIN csv_import_row r ON r.batch_id = b.id WHERE b.version_id = ? AND b.source_hash = ? AND b.source_sheet = ?",
                Integer.class, batch.versionId(), batch.sourceHash(), CsvImportService.sheet(batch.delimiter())) > 0;
    }

    /** A source column without a question, with the type inferred from its observed values. */
    public record ExtraColumn(int index, String header, String suggestedType, List<String> sample, int filled) {
        public ExtraColumn { sample = List.copyOf(sample); }
    }
    public static final List<String> EXTRA_TYPES = List.of("text", "textarea", "number", "email", "radio");

    public static List<ExtraColumn> extraColumns(List<List<String>> table, Set<Integer> used) {
        var result = new ArrayList<ExtraColumn>();
        if (table.isEmpty()) return result;
        var headers = table.getFirst();
        for (int c = 0; c < headers.size(); c++) {
            if (used.contains(c) || headers.get(c) == null || headers.get(c).isBlank() || CsvImportService.platformHeader(headers.get(c))) continue;
            var values = values(table, c);
            if (ignorable(headers.get(c), values)) continue;
            result.add(new ExtraColumn(c, headers.get(c).strip(), infer(values), values.stream().distinct().limit(3).toList(), values.size()));
        }
        return result;
    }

    /**
     * Unused columns with no data: entirely empty, or quiz scores of Microsoft Forms holding only 0. They are not
     * offered as questions and stay in the original file; any other value makes the column an extra column again.
     */
    public static List<String> ignoredColumns(List<List<String>> table, Set<Integer> used) {
        var result = new ArrayList<String>();
        if (table.isEmpty()) return result;
        var headers = table.getFirst();
        for (int c = 0; c < headers.size(); c++) {
            if (used.contains(c) || headers.get(c) == null || headers.get(c).isBlank() || CsvImportService.platformHeader(headers.get(c))) continue;
            if (ignorable(headers.get(c), values(table, c))) result.add(headers.get(c).strip());
        }
        return result;
    }

    public static boolean ignorable(String header, List<String> values) {
        if (values.isEmpty()) return true;
        String h = ImportSuggestions.normalize(header);
        boolean score = h.startsWith("puntos") || h.startsWith("total de puntos") || h.startsWith("points") || h.startsWith("total points");
        return score && values.stream().allMatch("0"::equals);
    }

    private static List<String> values(List<List<String>> table, int column) {
        var values = new ArrayList<String>();
        for (int r = 1; r < table.size(); r++) {
            var row = table.get(r);
            String v = column < row.size() && row.get(column) != null ? row.get(column).strip() : "";
            if (!v.isEmpty()) values.add(v);
        }
        return values;
    }

    static String infer(List<String> values) {
        if (values.isEmpty()) return "text";
        if (values.stream().allMatch(v -> v.matches("\\d{1,9}"))) return "number";
        if (values.stream().allMatch(v -> v.length() <= 254 && v.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+"))) return "email";
        long distinct = values.stream().distinct().count();
        if (distinct <= 12 && distinct < values.size() && values.stream().allMatch(v -> v.length() <= 200)) return "radio";
        return values.stream().anyMatch(v -> v.length() > 200 || v.contains("\n")) ? "textarea" : "text";
    }

    static String questionId(String header, Set<String> taken) {
        String base = java.text.Normalizer.normalize(header, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (base.isEmpty() || !Character.isLetter(base.charAt(0))) base = "col_" + base;
        if (base.length() > 50) base = base.substring(0, 50).replaceAll("_+$", "");
        if (Set.of("consent", "formtoken").contains(base)) base = "col_" + base;
        String id = base; int n = 2;
        while (taken.contains(id)) id = base + "_" + n++;
        taken.add(id);
        return id;
    }

    /**
     * Publishes a successor with one new question per selected source column, in a final section, and registers
     * the same original as a new batch. Options of a new choice question are the observed values, coded OBS_.
     */
    @Transactional
    public Adaptation withExtraColumns(String batchId, Map<Integer, String> types, Set<Integer> used, String actor) {
        if (types == null || types.isEmpty()) throw new IllegalArgumentException("Selecciona al menos una columna para crear su pregunta.");
        var batch = imports.batch(batchId);
        var version = publications.get(batch.versionId());
        if (!version.status().equals("PUBLICADA")) throw new ResponseStatusException(HttpStatus.GONE, "La versión está cerrada.");
        var added = newQuestions(batch, version, types, used);
        requireNoDraft(version.surveyId());
        String successor = publications.successor(batch.versionId(), actor);
        String note = "Versión ampliada con columnas del archivo «" + batch.fileName() + "» a partir de " + version.code()
                + ": las preguntas nuevas toman el enunciado del encabezado y, si son de selección, los valores observados como opciones.";
        drafts.extendForImport(successor, drafts.get(successor).revision(), "Columnas adicionales del archivo", added, note, actor);
        publications.publish(successor, drafts.get(successor).revision(), actor);
        String newBatch = imports.upload(successor, batch.fileName(), imports.original(batchId), batch.delimiter(), batch.platform(), actor);
        var ids = new LinkedHashSet<String>(); added.forEach(q -> ids.add(q.id()));
        return new Adaptation(successor, newBatch, ids);
    }

    private static List<Question> newQuestions(CsvImportService.Batch batch, SurveyPublicationService.Version version, Map<Integer, String> types, Set<Integer> used) {
        var available = new HashMap<Integer, ExtraColumn>();
        extraColumns(batch.table(), used).forEach(c -> available.put(c.index(), c));
        var taken = new HashSet<String>();
        version.content().definition().questions().forEach(q -> taken.add(q.id()));
        var added = new ArrayList<Question>();
        for (var entry : new TreeMap<>(types).entrySet()) {
            var column = available.get(entry.getKey());
            if (column == null) throw new IllegalArgumentException("La columna elegida ya está relacionada o no existe en el archivo.");
            String type = entry.getValue();
            if (!EXTRA_TYPES.contains(type)) throw new IllegalArgumentException("Tipo de pregunta no admitido para la columna «" + column.header() + "».");
            var options = new ArrayList<Question.Option>();
            if (type.equals("radio")) {
                var observed = new LinkedHashSet<>(values(batch.table(), column.index()));
                if (observed.isEmpty() || observed.size() > 100)
                    throw new IllegalArgumentException("La columna «" + column.header() + "» necesita entre 1 y 100 valores distintos para ser de selección única.");
                for (String label : observed)
                    options.add(new Question.Option("OBS_" + bo.edu.umss.mercado.data.CanonicalJson.hash(label).substring(0, 12), label));
            }
            added.add(new Question(questionId(column.header(), taken), "Columnas adicionales del archivo", column.header().length() > 2000 ? column.header().substring(0, 2000) : column.header(), type,
                    false, options, null, null, 0, 1, "", null, null));
        }
        return added;
    }

    /** Requested adjustment of one question with format differences (case 3). */
    public record Adjust(List<String> labels, boolean multiple, boolean text) {
        public Adjust { labels = labels == null ? List.of() : List.copyOf(labels); }
    }
    /** Everything the administrator selected in the three cases; applied together in one successor version. */
    public record Plan(Set<String> remove, Map<Integer, String> add, Map<String, Adjust> adjust) {
        public Plan {
            remove = remove == null ? Set.of() : Set.copyOf(remove);
            add = add == null ? Map.of() : Map.copyOf(add);
            adjust = adjust == null ? Map.of() : Map.copyOf(adjust);
        }
        public boolean isEmpty() { return remove.isEmpty() && add.isEmpty() && adjust.isEmpty(); }
    }

    /** Columns already in use by a mapping: questions, consent, external date and external identifier. */
    public static Set<Integer> usedColumns(CsvImportService.Mapping m) {
        var used = new HashSet<Integer>();
        m.columns().forEach(c -> { if (c.index() >= 0) used.add(c.index()); });
        for (int i : new int[]{m.consentColumn(), m.dateColumn(), m.externalIdColumn()}) if (i >= 0) used.add(i);
        return used;
    }

    /**
     * Applies the selected cases in one successor version: removes questions without column (and their
     * dependents), adjusts questions with format differences and appends questions for extra columns. The version
     * is published without activating it and the same original is registered as a new batch. Every selection is
     * checked again against the file and the mapping shown, so nothing is applied that the file does not support.
     */
    @Transactional
    public Adaptation apply(String batchId, Plan plan, CsvImportService.Mapping shown, ImportCatalogService catalog, String actor) {
        if (plan == null || plan.isEmpty()) throw new IllegalArgumentException("Marca al menos un caso y un elemento antes de aplicar los cambios.");
        var batch = imports.batch(batchId);
        var version = publications.get(batch.versionId());
        if (!version.status().equals("PUBLICADA")) throw new ResponseStatusException(HttpStatus.GONE, "La versión está cerrada.");
        var pending = new HashSet<String>();
        shown.columns().forEach(c -> { if (c.index() < 0) pending.add(c.questionId()); });
        if (!pending.containsAll(plan.remove()))
            throw new IllegalArgumentException("Solo se pueden quitar preguntas que no tienen columna en el archivo.");
        var precheck = plan.adjust().isEmpty() ? null : catalog.precheck(batchId, shown);
        for (var entry : plan.adjust().entrySet()) {
            String id = entry.getKey(); var adjust = entry.getValue();
            if (plan.remove().contains(id)) throw new IllegalArgumentException("Una pregunta marcada para quitar no se puede ajustar a la vez.");
            if (adjust.text()) {
                if (adjust.multiple() || !adjust.labels().isEmpty())
                    throw new IllegalArgumentException("Elige un solo ajuste por pregunta: convertir a texto, o agregar opciones y convertir a selección múltiple.");
                if (precheck.text().stream().noneMatch(t -> t.questionId().equals(id)))
                    throw new IllegalArgumentException("El archivo no muestra valores con otro formato en esa pregunta; no se cambia su tipo.");
            } else {
                var proposal = precheck.catalog().stream().filter(p -> p.questionId().equals(id)).findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("El archivo no muestra diferencias de opciones en esa pregunta."));
                if (!proposal.labels().containsAll(adjust.labels()) || new HashSet<>(adjust.labels()).size() != adjust.labels().size())
                    throw new IllegalArgumentException("Las opciones elegidas no coinciden con los valores observados en el archivo.");
                if (adjust.multiple() && !proposal.convertToMultiple())
                    throw new IllegalArgumentException("El archivo no muestra varias selecciones en esa pregunta; no se cambia su tipo.");
                if (adjust.labels().isEmpty() && !adjust.multiple()) throw new IllegalArgumentException("Elige qué ajustar en cada pregunta marcada.");
            }
        }
        var added = plan.add().isEmpty() ? List.<Question>of() : newQuestions(batch, version, plan.add(), usedColumns(shown));
        requireNoDraft(version.surveyId());

        String successor = publications.successor(batch.versionId(), actor);
        var affected = new LinkedHashSet<String>();
        if (!plan.remove().isEmpty()) affected.addAll(drafts.adaptForImport(successor, drafts.get(successor).revision(), plan.remove(), "", actor));
        String optionMode = shown.optionMode();
        for (var entry : new TreeMap<>(plan.adjust()).entrySet()) {
            var draft = drafts.get(successor);
            var item = draft.items().stream().filter(i -> i.question().id().equals(entry.getKey())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("La pregunta a ajustar depende de una pregunta quitada; desmárcala o no quites su pregunta de control."));
            var adjust = entry.getValue();
            var updated = adjust.text()
                    ? ImportCatalogService.asText(item.question(), precheck.text().stream().filter(t -> t.questionId().equals(entry.getKey())).findFirst().orElseThrow().target())
                    : ImportCatalogService.adjusted(item.question(), adjust.labels(), adjust.multiple(), optionMode);
            if (!updated.equals(item.question())) drafts.question(successor, draft.revision(), item.sectionId(), updated, false, actor);
            affected.add(entry.getKey());
        }
        if (!added.isEmpty()) {
            drafts.extendForImport(successor, drafts.get(successor).revision(), "Columnas adicionales del archivo", added, "", actor);
            added.forEach(q -> affected.add(q.id()));
        }
        var parts = new ArrayList<String>();
        if (!plan.remove().isEmpty()) parts.add("se quitaron preguntas que la fuente no recogió, sin asignarles respuestas");
        if (!plan.adjust().isEmpty()) parts.add("se ajustaron preguntas con valores de otro formato (opciones observadas con código OBS_, selección múltiple o texto)");
        if (!added.isEmpty()) parts.add("se crearon preguntas a partir de columnas del archivo, con el encabezado como enunciado");
        var draft = drafts.get(successor);
        String note = "Versión adaptada al archivo «" + batch.fileName() + "» a partir de " + version.code() + ": " + String.join("; ", parts) + ".";
        drafts.updateHeader(successor, draft.revision(), draft.title(), DraftSurveyService.withNote(draft.description(), note), actor);
        publications.publish(successor, drafts.get(successor).revision(), actor);
        String newBatch = imports.upload(successor, batch.fileName(), imports.original(batchId), batch.delimiter(), batch.platform(), actor);
        return new Adaptation(successor, newBatch, affected);
    }

    private boolean hasDraft(String surveyId) {
        var draft = jdbc.queryForList("SELECT draft_version_id FROM survey WHERE id = ?", String.class, surveyId);
        return !draft.isEmpty() && draft.getFirst() != null;
    }

    private void requireNoDraft(String surveyId) {
        if (hasDraft(surveyId))
            throw new IllegalArgumentException("La encuesta ya tiene un borrador en edición. Publícalo o descártalo antes de adaptar la encuesta al archivo.");
    }

    @Transactional
    public Adaptation withoutMissingQuestions(String batchId, Set<String> missing, String actor) {
        var batch = imports.batch(batchId);
        var version = publications.get(batch.versionId());
        if (!version.status().equals("PUBLICADA")) throw new ResponseStatusException(HttpStatus.GONE, "La versión está cerrada.");
        var draft = jdbc.queryForList("SELECT draft_version_id FROM survey WHERE id = ?", String.class, version.surveyId());
        if (!draft.isEmpty() && draft.getFirst() != null)
            throw new IllegalArgumentException("La encuesta ya tiene un borrador en edición. Publícalo o descártalo antes de adaptar la encuesta al archivo.");
        String successor = publications.successor(batch.versionId(), actor);
        String note = "Versión adaptada al archivo «" + batch.fileName() + "» a partir de " + version.code()
                + ": se quitaron preguntas que la fuente no recogió. No se asignaron respuestas a esas preguntas.";
        var removed = drafts.adaptForImport(successor, drafts.get(successor).revision(), missing, note, actor);
        publications.publish(successor, drafts.get(successor).revision(), actor);
        String newBatch = imports.upload(successor, batch.fileName(), imports.original(batchId), batch.delimiter(), batch.platform(), actor);
        return new Adaptation(successor, newBatch, removed);
    }
}

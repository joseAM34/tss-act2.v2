package bo.edu.umss.mercado.importing;

import bo.edu.umss.mercado.survey.DraftSurveyService;
import bo.edu.umss.mercado.survey.SurveyPublicationService;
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
    public ImportAdaptationService(CsvImportService imports, SurveyPublicationService publications, DraftSurveyService drafts, JdbcTemplate jdbc) {
        this.imports = imports; this.publications = publications; this.drafts = drafts; this.jdbc = jdbc;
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

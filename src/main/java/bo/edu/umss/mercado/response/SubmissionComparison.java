package bo.edu.umss.mercado.response;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Todos los datos de varios envíos, uno al lado del otro, para que una persona decida si son el mismo. */
public final class SubmissionComparison {
    /** Con más envíos la tabla deja de ser legible; los demás se listan y se abren por separado. */
    static final int MAX_COLUMNS = 12;
    private static final ZoneId ZONE = ZoneId.of("America/La_Paz");
    private static final DateTimeFormatter SHOWN = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private SubmissionComparison() {}

    /** Un dato del envío: respuesta a una pregunta o columna del archivo que no es pregunta. */
    public record Cell(String label, String text, boolean question) {}

    /**
     * Un envío guardado ({@code responseId}) o una fila del archivo todavía sin importar.
     * {@code date} es cuándo se respondió, o null si la fuente no lo registra.
     */
    public record Member(String key, String responseId, Integer fileRow, String fileName, OffsetDateTime date, boolean counts, Map<String, Cell> cells) {
        public boolean stored() { return responseId != null; }
        public String title() {
            if (!stored()) return "Fila " + fileRow;
            return fileRow == null ? "Envío del formulario" : "Fila " + fileRow + " de " + fileName;
        }
        public String shownDate() { return date == null ? "sin fecha en la fuente" : shown(date); }
    }

    public record Line(String label, boolean question, boolean different, List<String> values) {}

    public record Comparison(List<Member> members, List<Member> columns, List<Line> lines, long questions, long differentQuestions) {
        /** El envío respondido al último, o null si falta alguna fecha o hay empate: en ese caso no se presume cuál es. */
        public Member mostRecent() {
            if (members.stream().anyMatch(m -> m.date() == null)) return null;
            var latest = members.stream().max(Comparator.comparing(m -> m.date().toInstant())).orElseThrow();
            return members.stream().filter(m -> m.date().toInstant().equals(latest.date().toInstant())).count() == 1 ? latest : null;
        }
        public long counted() { return members.stream().filter(Member::counts).count(); }
    }

    /** Compara los envíos ordenados por fecha; primero las preguntas y después las demás columnas con datos. */
    public static Comparison of(List<Member> submissions) {
        var members = submissions.stream().sorted(Comparator.comparing(m -> m.date() == null ? OffsetDateTime.MAX.toInstant() : m.date().toInstant())).toList();
        var columns = members.stream().limit(MAX_COLUMNS).toList();
        var labels = new LinkedHashMap<String, Cell>();
        for (boolean question : new boolean[]{true, false}) for (var member : columns)
            member.cells().forEach((key, cell) -> { if (cell.question() == question) labels.putIfAbsent(key, cell); });
        var lines = labels.entrySet().stream().map(entry -> {
            var values = columns.stream().map(m -> m.cells().containsKey(entry.getKey()) ? m.cells().get(entry.getKey()).text() : "—").toList();
            return new Line(entry.getValue().label(), entry.getValue().question(),
                    values.stream().map(DuplicateReviewService::normalized).distinct().count() > 1, values);
        }).toList();
        return new Comparison(members, columns, lines, lines.stream().filter(Line::question).count(),
                lines.stream().filter(line -> line.question() && line.different()).count());
    }

    static String shown(OffsetDateTime date) { return date.atZoneSameInstant(ZONE).format(SHOWN); }

    /** Texto de una respuesta para la tabla, con los estados sin valor escritos de forma explícita. */
    public static String text(List<String> values, String state) {
        if (values != null && !values.isEmpty()) return String.join(" · ", values);
        return "NO_APLICA".equals(state) ? "No aplica" : "Sin respuesta";
    }
}

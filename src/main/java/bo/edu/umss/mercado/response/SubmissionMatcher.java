package bo.edu.umss.mercado.response;

import bo.edu.umss.mercado.response.DuplicateReviewService.Signal;
import java.util.*;

/**
 * Relaciona envíos que podrían ser la misma participación: comparten un dato de contacto o tienen todas o casi todas
 * sus respuestas iguales. Sirve tanto para filas todavía sin importar como para envíos guardados y no decide nada.
 */
public final class SubmissionMatcher {
    private SubmissionMatcher() {}

    /** Un envío comparable. {@code answers} son filas (código, enunciado, valor); {@code contacts}, (encabezado, valor) del archivo original. */
    public record Submission(String key, List<String[]> answers, List<String[]> contacts) {}
    /** Par relacionado; {@code first} aparece antes que {@code second} en la lista recibida. */
    public record Link(String first, String second, List<Signal> signals) {}

    /**
     * Pares que conectan los envíos relacionados, considerando solo relaciones en las que participa algún envío de
     * {@code fresh}. Entre varios envíos con el mismo dato se enlaza cada uno con el primero: basta para reunirlos en
     * un grupo y evita registrar todas las combinaciones.
     */
    public static List<Link> links(List<Submission> submissions, Set<String> fresh) {
        var signals = new HashMap<String, Map<Signal, String>>();
        var buckets = new LinkedHashMap<Signal, List<String>>();
        for (var submission : submissions) {
            var own = DuplicateReviewService.signals(submission, DuplicateReviewService.MIN_SIMILAR_QUESTIONS);
            signals.put(submission.key(), own);
            own.keySet().forEach(signal -> buckets.computeIfAbsent(signal, k -> new ArrayList<>()).add(submission.key()));
        }
        var pairs = new LinkedHashMap<List<String>, List<Signal>>();
        var groups = new Groups();
        buckets.forEach((signal, members) -> {
            if (members.size() < 2 || members.stream().noneMatch(fresh::contains)) return;
            String first = members.getFirst();
            for (String other : members.subList(1, members.size())) {
                pairs.computeIfAbsent(List.of(first, other), k -> new ArrayList<>()).add(new Signal(signal.field(), signals.get(other).get(signal)));
                groups.join(first, other);
            }
        });
        var vectors = vectors(submissions);
        for (int i = 0; i < submissions.size(); i++) {
            for (int j = i + 1; j < submissions.size(); j++) {
                var a = submissions.get(i); var b = submissions.get(j);
                if (!fresh.contains(a.key()) && !fresh.contains(b.key())) continue;
                if (!close(vectors[i], vectors[j])) continue;
                var pair = List.of(a.key(), b.key());
                if (!pairs.containsKey(pair) && groups.same(a.key(), b.key())) continue; // ya están en el mismo grupo
                var similar = DuplicateReviewService.similarity(a.answers(), b.answers());
                if (similar == null) continue;
                pairs.computeIfAbsent(pair, k -> new ArrayList<>()).add(similar);
                groups.join(a.key(), b.key());
            }
        }
        return pairs.entrySet().stream().map(e -> new Link(e.getKey().getFirst(), e.getKey().getLast(), List.copyOf(e.getValue()))).toList();
    }

    /** Envíos conectados directa o indirectamente, en el orden en que aparecen en los pares. */
    public static List<List<String>> groups(Collection<List<String>> pairs) {
        var groups = new Groups();
        pairs.forEach(pair -> groups.join(pair.getFirst(), pair.getLast()));
        var members = new LinkedHashMap<String, List<String>>();
        for (String key : List.copyOf(groups.parent.keySet())) members.computeIfAbsent(groups.root(key), k -> new ArrayList<>()).add(key);
        return List.copyOf(members.values());
    }

    private static final class Groups {
        final Map<String, String> parent = new LinkedHashMap<>();
        String root(String key) {
            String root = parent.computeIfAbsent(key, k -> k);
            while (!root.equals(parent.get(root))) root = parent.get(root);
            for (String next = key; !next.equals(root); ) { String up = parent.put(next, root); next = up; }
            return root;
        }
        void join(String a, String b) { parent.put(root(b), root(a)); }
        boolean same(String a, String b) { return parent.containsKey(a) && parent.containsKey(b) && root(a).equals(root(b)); }
    }

    /** Cada respuesta como número por posición (0 = sin respuesta), para descartar rápido los pares muy distintos. */
    private static int[][] vectors(List<Submission> submissions) {
        var positions = new HashMap<String, Integer>(); var values = new HashMap<List<String>, Integer>();
        var grouped = submissions.stream().map(s -> DuplicateReviewService.grouped(s.answers())).toList();
        grouped.forEach(all -> all.keySet().forEach(q -> positions.putIfAbsent(q, positions.size())));
        var result = new int[submissions.size()][positions.size()];
        for (int i = 0; i < result.length; i++) {
            int row = i;
            grouped.get(i).forEach((question, answer) -> result[row][positions.get(question)] = values.computeIfAbsent(answer, k -> values.size() + 1));
        }
        return result;
    }

    private static boolean close(int[] a, int[] b) {
        double allowed = (1 - DuplicateReviewService.SIMILAR_SHARE) * a.length + 1e-9;
        int different = 0;
        for (int i = 0; i < a.length; i++) if (a[i] != b[i] && ++different > allowed) return false;
        return true;
    }
}

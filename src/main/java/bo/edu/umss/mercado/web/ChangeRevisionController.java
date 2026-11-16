package bo.edu.umss.mercado.web;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

@RestController
public class ChangeRevisionController {
    private final JdbcTemplate jdbc;
    public ChangeRevisionController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @GetMapping("/admin/sincronizacion/revision")
    public ResponseEntity<Void> revision(WebRequest request) {
        String etag = "\"" + jdbc.queryForObject("SELECT revision FROM app_change_revision WHERE id = 1", String.class) + "\"";
        boolean unchanged = request.checkNotModified(etag);
        return ResponseEntity.status(unchanged ? 304 : 200)
                .header("Cache-Control", "private, no-store").eTag(etag).build();
    }
}

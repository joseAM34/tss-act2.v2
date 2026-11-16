package bo.edu.umss.mercado.web;

import bo.edu.umss.mercado.data.CanonicalJson;
import java.security.Principal;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Renovación explícita del editor; no mantiene viva la sesión mediante sondeo. */
@RestController
public class EditorSessionController {
    @GetMapping("/admin/sesion-editor")
    public ResponseEntity<Map<String,String>> session(Principal actor, CsrfToken csrf) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of(
                "owner", CanonicalJson.hash(actor.getName()),
                "csrfToken", csrf.getToken(), "csrfHeader", csrf.getHeaderName()));
    }
}

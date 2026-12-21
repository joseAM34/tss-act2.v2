package bo.edu.umss.mercado.web;

import bo.edu.umss.mercado.response.DuplicateReviewService;
import java.security.Principal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** CP-C4-38: revisión administrativa de posibles envíos duplicados. No borra respuestas. */
@Controller
public class DuplicateReviewController {
    private final DuplicateReviewService duplicates;
    public DuplicateReviewController(DuplicateReviewService duplicates) { this.duplicates = duplicates; }

    @GetMapping("/admin/duplicados")
    String list(Model model) {
        model.addAttribute("pending", duplicates.pending());
        model.addAttribute("reviewed", duplicates.reviewed());
        return "duplicates";
    }

    /** decision: DUPLICADO_NUEVO, DUPLICADO_ANTERIOR (DUPLICADO equivale a NUEVO) o DISTINTOS. */
    @PostMapping("/admin/duplicados/{id}")
    String decide(@PathVariable String id, @RequestParam String decision, Principal principal, RedirectAttributes redirect) {
        boolean duplicate = decision.equals("DUPLICADO") || decision.startsWith("DUPLICADO_");
        String excluded = decision.startsWith("DUPLICADO_") ? decision.substring("DUPLICADO_".length()) : null;
        duplicates.decide(id, duplicate ? "DUPLICADO" : decision, excluded, principal.getName());
        redirect.addFlashAttribute("message", duplicate
                ? "Duplicado confirmado: el envío " + ("ANTERIOR".equals(excluded) ? "anterior" : "nuevo")
                  + " deja de contar en los resultados y reportes que se calculen desde ahora. No se borró ninguna respuesta."
                : "Registrado como envíos distintos: ambos cuentan en los resultados.");
        return "redirect:/admin/duplicados";
    }
}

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
        return "duplicates";
    }

    @PostMapping("/admin/duplicados/{id}")
    String decide(@PathVariable String id, @RequestParam String decision, Principal principal, RedirectAttributes redirect) {
        duplicates.decide(id, decision, principal.getName());
        redirect.addFlashAttribute("message", "DUPLICADO".equals(decision)
                ? "Coincidencia registrada como duplicado. Las respuestas se conservan."
                : "Coincidencia registrada como envíos distintos.");
        return "redirect:/admin/duplicados";
    }
}

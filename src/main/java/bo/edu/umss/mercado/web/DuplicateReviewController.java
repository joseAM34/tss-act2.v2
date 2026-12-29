package bo.edu.umss.mercado.web;

import bo.edu.umss.mercado.response.DuplicateReviewService;
import java.security.Principal;
import java.util.List;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** CP-C4-38: revisión administrativa de posibles envíos duplicados. No borra respuestas. */
@Controller
public class DuplicateReviewController {
    private final DuplicateReviewService duplicates;
    public DuplicateReviewController(DuplicateReviewService duplicates) { this.duplicates = duplicates; }

    /** Los archivos importados antes de que existiera este registro también se avisan; solo crea pendientes. */
    @EventListener(ApplicationReadyEvent.class)
    void announceEarlierImports() {
        try { duplicates.scan(true); }
        catch (RuntimeException ex) { LoggerFactory.getLogger(getClass()).warn("No se pudieron buscar envíos repetidos en las importaciones anteriores", ex); }
    }

    @GetMapping("/admin/duplicados")
    String list(Model model) {
        model.addAttribute("groups", duplicates.groups());
        return "duplicates";
    }

    @PostMapping("/admin/duplicados/buscar")
    String scan(RedirectAttributes redirect) {
        int pending = duplicates.scan(false);
        redirect.addFlashAttribute("message", pending == 0 ? "Se compararon todos los envíos guardados: no hay repetidos por revisar."
                : "Se compararon todos los envíos guardados: hay " + (pending == 1 ? "1 grupo" : pending + " grupos") + " por revisar.");
        return "redirect:/admin/duplicados";
    }

    /** modo: RECIENTE, TODOS o ELEGIR (con {@code cuenta} = envíos que cuentan). */
    @PostMapping("/admin/duplicados/grupo")
    String decideGroup(@RequestParam List<String> envio, @RequestParam(defaultValue = "") String modo, @RequestParam(required = false) List<String> cuenta,
                       Principal principal, RedirectAttributes redirect) {
        var counted = switch (modo) {
            case "TODOS" -> envio;
            case "ELEGIR" -> cuenta == null ? List.<String>of() : cuenta;
            case "RECIENTE" -> List.of(duplicates.mostRecent(envio).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Falta la fecha de algún envío; elige envío por envío.")));
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Elige qué hacer con este grupo.");
        };
        int uncounted;
        try { uncounted = duplicates.decideGroup(envio, counted, principal.getName()); }
        catch (IllegalArgumentException ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage()); }
        redirect.addFlashAttribute("message", uncounted == 0 ? "Registrado como envíos distintos: todos cuentan en los resultados."
                : (uncounted == 1 ? "Duplicado confirmado: 1 envío deja" : "Duplicados confirmados: " + uncounted + " envíos dejan")
                  + " de contar en los resultados y reportes que se calculen desde ahora. No se borró ninguna respuesta.");
        return "redirect:/admin/duplicados";
    }

    /** Decisión sobre un solo par: DUPLICADO_NUEVO, DUPLICADO_ANTERIOR (DUPLICADO equivale a NUEVO) o DISTINTOS. */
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

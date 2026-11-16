package bo.edu.umss.mercado;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.survey.*;
import bo.edu.umss.mercado.response.SurveyResponseRepository;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.LinkedMultiValueMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:results-recovery;MODE=PostgreSQL;DB_CLOSE_DELAY=-1","spring.datasource.username=sa","spring.datasource.password="})
@AutoConfigureMockMvc @WithMockUser(username="results-review",roles="ADMIN")
class ResultsRecoveryIntegrationTest {
    @Autowired MockMvc mvc;@Autowired DraftSurveyService drafts;@Autowired SurveyPublicationService publications;
    @Autowired SurveyResponseRepository responses;@Autowired SurveyValidator validator;
    @Test void resultsRecoverInPlaceAndAjaxReportDoesNotNeedBrowserPostNavigation() throws Exception {
        String actor="results-review",v=drafts.create("Encuesta sintética de recuperación","Prueba",actor);drafts.section(v,0,null,"Datos",actor);
        String section=drafts.get(v).sections().getFirst().id();
        drafts.question(v,1,section,new Question("q1","Datos","Pregunta sintética","radio",false,List.of(new Question.Option("SI","Sí"),new Question.Option("NO","No")),null,null,0,1,"",null,null),true,actor);
        var published=publications.publish(v,2,actor);var values=new LinkedMultiValueMap<String,String>();values.set("consent","SI");values.set("q1","SI");
        responses.savePublished(v,UUID.randomUUID().toString(),validator.validate(publications.get(v).content().definition(),values));
        String slug=publications.get(v).slug(),path="/admin/espacio/"+slug+"/resultados";var session=new MockHttpSession();
        String page=mvc.perform(get(path).param("version",publications.get(v).code()).session(session)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(page).contains("data-results-session-notice","data-results-session-reconnect","/js/report-session.js",CanonicalJson.hash(actor));
        var loaded=mvc.perform(get(path+"/datos").param("version",publications.get(v).code()).session(session)).andExpect(status().isOk()).andReturn();
        var payload=CanonicalJson.read(loaded.getResponse().getContentAsString(),Map.class);String frame=payload.get("frameId").toString();
        mvc.perform(post(path+"/reporte-total").accept("application/json").session(session).param("version",publications.get(v).code()).param("frameId",frame)).andExpect(status().isForbidden());
        var generated=mvc.perform(post(path+"/reporte-total").accept("application/json").with(csrf()).session(session).param("version",publications.get(v).code()).param("frameId",frame))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith("application/json")).andReturn();
        assertThat(CanonicalJson.read(generated.getResponse().getContentAsString(),Map.class).get("url").toString()).startsWith("/admin/reportes/nuevo?analysisId=");
        var dir=java.nio.file.Path.of(".codex-tmp/results-recovery-browser");java.nio.file.Files.createDirectories(dir);java.nio.file.Files.writeString(dir.resolve("page.html"),page);java.nio.file.Files.writeString(dir.resolve("data.json"),loaded.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }
}

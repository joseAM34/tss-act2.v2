package bo.edu.umss.mercado;

import bo.edu.umss.mercado.importing.*;
import bo.edu.umss.mercado.survey.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Caso 2: la encuesta tiene preguntas que el archivo no recoge. Fixture sintético, sin datos de campo. */
@SpringBootTest(properties={"spring.datasource.url=${TEST_DATABASE_URL:jdbc:h2:mem:import-adaptation-tests;MODE=PostgreSQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${TEST_DATABASE_USERNAME:sa}","spring.datasource.password=${TEST_DATABASE_PASSWORD:}"})
@AutoConfigureMockMvc @ActiveProfiles("test") @WithMockUser(username="adapt-admin",roles="ADMIN") @Transactional
class ImportAdaptationIntegrationTest {
    static final String ACTOR="adapt-admin";
    @Autowired DraftSurveyService drafts;
    @Autowired SurveyPublicationService publications;
    @Autowired CsvImportService imports;
    @Autowired ImportAdaptationService adaptation;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    String version,batch;

    @BeforeEach void setup() {
        version=drafts.create("Adaptación ficticia","Fixture sintético",ACTOR);
        drafts.section(version,0,null,"Datos",ACTOR);
        drafts.section(version,1,null,"Informante",ACTOR);
        var sections=drafts.get(version).sections();
        drafts.question(version,2,sections.get(0).id(),new Question("tipo","Datos","Tipo de organización","radio",false,
                List.of(new Question.Option("PUBLICA","Pública"),new Question.Option("PRIVADA","Privada")),null,null,0,1,"",null,null),true,ACTOR);
        drafts.question(version,3,sections.get(1).id(),new Question("cargo","Informante","Cargo de quien responde","radio",false,
                List.of(new Question.Option("GERENCIA","Gerencia"),new Question.Option("OTRO","Otro")),null,null,0,1,"",null,null),true,ACTOR);
        drafts.question(version,4,sections.get(1).id(),new Question("otro_cargo","Informante","Indique el cargo","text",false,
                List.of(),"cargo","OTRO",0,1,"",null,null),true,ACTOR);
        publications.publish(version,5,ACTOR);
        batch=imports.upload(version,"empleadores-ficticio.csv","Tipo de organización\nPública\nPrivada\n".getBytes(StandardCharsets.UTF_8),"COMA","GENERICO",ACTOR);
    }

    @Test void removesMissingQuestionsAndDependentsInANewPublishedVersion() {
        String originalHash=publications.get(version).hash();
        var result=adaptation.withoutMissingQuestions(batch,Set.of("cargo"),ACTOR);

        assertThat(result.removed()).containsExactlyInAnyOrder("cargo","otro_cargo");
        var adapted=publications.get(result.versionId());
        assertThat(adapted.status()).isEqualTo("PUBLICADA");
        assertThat(adapted.active()).isFalse();
        assertThat(adapted.content().definition().questions()).extracting(Question::id).containsExactly("tipo");
        assertThat(adapted.content().sections()).extracting(DraftSurveyService.Section::title).containsExactly("Datos");
        assertThat(adapted.content().definition().description()).contains("empleadores-ficticio.csv").contains("No se asignaron respuestas");

        var original=publications.get(version);
        assertThat(original.hash()).isEqualTo(originalHash);
        assertThat(original.content().definition().questions()).hasSize(3);

        var newBatch=imports.batch(result.batchId());
        assertThat(newBatch.versionId()).isEqualTo(result.versionId());
        assertThat(newBatch.sourceHash()).isEqualTo(imports.batch(batch).sourceHash());
        var proposal=ImportSuggestions.propose(adapted.content().definition(),newBatch.table()).mapping();
        assertThat(proposal.columns()).allMatch(c->c.index()>=0);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_definition_event WHERE version_id=? AND operation='ADAPTAR_IMPORTACION' AND actor=?",Integer.class,result.versionId(),ACTOR)).isEqualTo(1);
    }

    @Test void refusesWhenADraftIsInProgressOrSelectionIsInvalid() {
        assertThatThrownBy(()->adaptation.withoutMissingQuestions(batch,Set.of(),ACTOR)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->adaptation.withoutMissingQuestions(batch,Set.of("tipo","cargo"),ACTOR)).isInstanceOf(IllegalArgumentException.class);
        publications.successor(version,ACTOR);
        assertThatThrownBy(()->adaptation.withoutMissingQuestions(batch,Set.of("cargo"),ACTOR))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("borrador");
    }

    @Test void batchPageOffersAdaptationAndPostRequiresConfirmationAndCsrf() throws Exception {
        mvc.perform(get("/admin/importaciones/"+batch)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Adaptar la encuesta al archivo")))
                .andExpect(content().string(containsString("Cargo de quien responde")));
        mvc.perform(post("/admin/importaciones/"+batch+"/adaptar").param("missing","cargo").param("confirmed","true")).andExpect(status().isForbidden());
        mvc.perform(post("/admin/importaciones/"+batch+"/adaptar").with(csrf()).param("missing","cargo")).andExpect(status().isBadRequest());
        mvc.perform(post("/admin/importaciones/"+batch+"/adaptar").with(csrf()).param("missing","cargo").param("confirmed","true"))
                .andExpect(status().is3xxRedirection());
    }
}

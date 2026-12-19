package bo.edu.umss.mercado;

import bo.edu.umss.mercado.data.CaptureStore;
import bo.edu.umss.mercado.importing.*;
import bo.edu.umss.mercado.survey.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** El correo que la plataforma recopiló automáticamente se conserva sin ser pregunta. Fixture sintético. */
@SpringBootTest(properties={"spring.datasource.url=${TEST_DATABASE_URL:jdbc:h2:mem:import-platform-email-tests;MODE=PostgreSQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${TEST_DATABASE_USERNAME:sa}","spring.datasource.password=${TEST_DATABASE_PASSWORD:}"})
@AutoConfigureMockMvc @ActiveProfiles("test") @WithMockUser(username="platform-admin",roles="ADMIN") @Transactional
class ImportPlatformEmailIntegrationTest {
    static final String ACTOR="platform-admin";
    @Autowired DraftSurveyService drafts;
    @Autowired SurveyPublicationService publications;
    @Autowired CsvImportService imports;
    @Autowired CaptureStore captures;
    @Autowired MockMvc mvc;

    @Test void platformEmailIsShownToAdministratorsButIsNotAnAnswer() throws Exception {
        String version=drafts.create("Correo de plataforma ficticio","Fixture sintético",ACTOR);
        drafts.section(version,0,null,"Datos",ACTOR);
        drafts.question(version,1,drafts.get(version).sections().getFirst().id(),new Question("tipo","Datos","Tipo de organización","radio",false,
                List.of(new Question.Option("PUBLICA","Pública"),new Question.Option("PRIVADA","Privada")),null,null,0,1,"",null,null),true,ACTOR);
        publications.publish(version,2,ACTOR);
        String batch=imports.upload(version,"plataforma.csv","Dirección de correo electrónico;Tipo de organización\nficticio@ejemplo.test;Pública\n".getBytes(StandardCharsets.UTF_8),"PUNTO_COMA","GOOGLE_FORMS",ACTOR);
        var proposal=ImportSuggestions.propose(publications.get(version).content().definition(),imports.batch(batch).table()).mapping();
        var mapping=new CsvImportService.Mapping(proposal.columns(),-2,CsvImportService.HISTORICAL_VALUE,-1,-1,"AUTO","MIXTO_V1",true,"Revisión ficticia",CsvImportService.HISTORICAL_ACK);
        String revision=imports.mapColumns(batch,0,mapping,ACTOR);
        String response=imports.confirm(batch,revision,imports.preview(batch,revision).hash(),true,ACTOR).getFirst();

        assertThat(imports.platformFields(response)).containsExactly(new CsvImportService.PlatformField("Dirección de correo electrónico","ficticio@ejemplo.test"));
        assertThat(captures.input(response).answers()).containsOnlyKeys("tipo");
        mvc.perform(get("/admin/respuestas/"+response)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Registrado por la plataforma de origen")))
                .andExpect(content().string(containsString("ficticio@ejemplo.test")));
    }

    @Test void responsesCollectedInTheToolShowNoPlatformField() {
        assertThat(imports.platformFields("sin-importacion")).isEmpty();
    }
}

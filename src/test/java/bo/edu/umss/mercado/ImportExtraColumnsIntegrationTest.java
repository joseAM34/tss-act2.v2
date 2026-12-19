package bo.edu.umss.mercado;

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
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Caso 1: el archivo trae columnas que la encuesta no tiene. Fixture sintético, sin datos de campo. */
@SpringBootTest(properties={"spring.datasource.url=${TEST_DATABASE_URL:jdbc:h2:mem:import-extra-tests;MODE=PostgreSQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${TEST_DATABASE_USERNAME:sa}","spring.datasource.password=${TEST_DATABASE_PASSWORD:}"})
@AutoConfigureMockMvc @ActiveProfiles("test") @WithMockUser(username="extra-admin",roles="ADMIN") @Transactional
class ImportExtraColumnsIntegrationTest {
    static final String ACTOR="extra-admin";
    @Autowired DraftSurveyService drafts;
    @Autowired SurveyPublicationService publications;
    @Autowired CsvImportService imports;
    @Autowired ImportAdaptationService adaptation;
    @Autowired MockMvc mvc;
    String version,batch;

    @BeforeEach void setup() {
        version=drafts.create("Ampliación ficticia","Fixture sintético",ACTOR);
        drafts.section(version,0,null,"Datos",ACTOR);
        drafts.question(version,1,drafts.get(version).sections().getFirst().id(),new Question("tipo","Datos","Tipo de organización","radio",false,
                List.of(new Question.Option("PUBLICA","Pública"),new Question.Option("PRIVADA","Privada")),null,null,0,1,"",null,null),true,ACTOR);
        publications.publish(version,2,ACTOR);
        String csv="Tipo de organización;Número de empleados;Sector económico;Comentario\n"
                +"Pública;120;Banca;Sin observaciones\nPrivada;15;Banca;Buen desempeño\nPrivada;8;Salud;Ampliar prácticas\n";
        batch=imports.upload(version,"ampliacion-ficticia.csv",csv.getBytes(StandardCharsets.UTF_8),"PUNTO_COMA","GENERICO",ACTOR);
    }

    @Test void infersTypesForColumnsWithoutQuestion() {
        var extra=ImportAdaptationService.extraColumns(imports.batch(batch).table(),Set.of(0));
        assertThat(extra).extracting(ImportAdaptationService.ExtraColumn::header).containsExactly("Número de empleados","Sector económico","Comentario");
        assertThat(extra).extracting(ImportAdaptationService.ExtraColumn::suggestedType).containsExactly("number","radio","text");
    }

    @Test void createsQuestionsInANewPublishedVersionAndTheFileMapsCompletely() {
        var result=adaptation.withExtraColumns(batch,Map.of(1,"number",2,"radio",3,"text"),Set.of(0),ACTOR);
        var adapted=publications.get(result.versionId());
        assertThat(adapted.active()).isFalse();
        assertThat(adapted.content().definition().questions()).extracting(Question::id).containsExactly("tipo","numero_de_empleados","sector_economico","comentario");
        var sector=adapted.content().definition().questions().get(2);
        assertThat(sector.options()).extracting(Question.Option::label).containsExactly("Banca","Salud");
        assertThat(publications.get(version).content().definition().questions()).hasSize(1);

        var proposal=ImportSuggestions.propose(adapted.content().definition(),imports.batch(result.batchId()).table()).mapping();
        assertThat(proposal.columns()).allMatch(c->c.index()>=0);
        var mapping=new CsvImportService.Mapping(proposal.columns(),-2,CsvImportService.HISTORICAL_VALUE,-1,-1,"AUTO","MIXTO_V1",true,"Revisión ficticia",CsvImportService.HISTORICAL_ACK);
        var preview=imports.preview(result.batchId(),imports.mapColumns(result.batchId(),0,mapping,ACTOR));
        assertThat(preview.rows()).allMatch(r->r.errors().isEmpty());
    }

    @Test void refusesMappedColumnsUnknownTypesAndInProgressDrafts() {
        assertThatThrownBy(()->adaptation.withExtraColumns(batch,Map.of(0,"text"),Set.of(0),ACTOR)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->adaptation.withExtraColumns(batch,Map.of(1,"date"),Set.of(0),ACTOR)).isInstanceOf(IllegalArgumentException.class);
        publications.successor(version,ACTOR);
        assertThatThrownBy(()->adaptation.withExtraColumns(batch,Map.of(1,"number"),Set.of(0),ACTOR)).hasMessageContaining("borrador");
    }

    @Test void batchPageOffersColumnsAndPostRequiresConfirmation() throws Exception {
        mvc.perform(get("/admin/importaciones/"+batch)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Crear preguntas a partir de columnas")))
                .andExpect(content().string(containsString("Sector económico")));
        mvc.perform(post("/admin/importaciones/"+batch+"/ampliar").with(csrf()).param("column","1").param("type.1","number")).andExpect(status().isBadRequest());
        mvc.perform(post("/admin/importaciones/"+batch+"/ampliar").with(csrf()).param("column","1").param("type.1","number").param("confirmed","true"))
                .andExpect(status().is3xxRedirection());
    }
}

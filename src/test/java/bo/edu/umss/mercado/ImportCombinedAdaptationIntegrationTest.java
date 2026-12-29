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
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Los tres casos marcados a la vez se aplican en una sola versión nueva. Fixture sintético, sin datos de campo. */
@SpringBootTest(properties={"spring.datasource.url=${TEST_DATABASE_URL:jdbc:h2:mem:import-combined-tests;MODE=PostgreSQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${TEST_DATABASE_USERNAME:sa}","spring.datasource.password=${TEST_DATABASE_PASSWORD:}"})
@AutoConfigureMockMvc @ActiveProfiles("test") @WithMockUser(username="combined-admin",roles="ADMIN") @Transactional
class ImportCombinedAdaptationIntegrationTest {
    static final String ACTOR="combined-admin";
    @Autowired DraftSurveyService drafts;
    @Autowired SurveyPublicationService publications;
    @Autowired CsvImportService imports;
    @Autowired ImportAdaptationService adaptation;
    @Autowired ImportCatalogService catalog;
    @Autowired CaptureStore captures;
    @Autowired MockMvc mvc;
    String version,batch;

    @BeforeEach void setup() {
        version=drafts.create("Adaptación combinada ficticia","Fixture sintético",ACTOR);
        drafts.section(version,0,null,"Datos",ACTOR);
        String section=drafts.get(version).sections().getFirst().id();
        drafts.question(version,1,section,new Question("tipo","Datos","Tipo de organización","radio",false,
                List.of(new Question.Option("PUBLICA","Pública"),new Question.Option("PRIVADA","Privada")),null,null,0,1,"",null,null),true,ACTOR);
        drafts.question(version,2,section,new Question("cargo","Datos","Cargo de quien responde","radio",false,
                List.of(new Question.Option("GERENCIA","Gerencia"),new Question.Option("OTRO","Otro")),null,null,0,1,"",null,null),true,ACTOR);
        drafts.question(version,3,section,new Question("otro_cargo","Datos","Indique el cargo","text",false,List.of(),"cargo","OTRO",0,1,"",null,null),true,ACTOR);
        publications.publish(version,4,ACTOR);
        String csv="Tipo de organización;Número de empleados\nPública;120\n\"Pública, Privada\";15\nCooperativa;8\n";
        batch=imports.upload(version,"combinado-ficticio.csv",csv.getBytes(StandardCharsets.UTF_8),"PUNTO_COMA","GENERICO",ACTOR);
    }
    CsvImportService.Mapping shown() {
        return ImportSuggestions.propose(publications.get(version).content().definition(),imports.batch(batch).table()).mapping();
    }

    @Test void precheckFindsFormatDifferencesBeforeAnyMappingIsSaved() {
        var precheck=catalog.precheck(batch,shown());
        assertThat(precheck.catalog()).singleElement().satisfies(p->{assertThat(p.questionId()).isEqualTo("tipo");assertThat(p.convertToMultiple()).isTrue();assertThat(p.labels()).containsExactly("Cooperativa");});
        assertThat(imports.revisions(batch)).isEmpty();
    }

    @Test void appliesTheThreeCasesInOneVersionAndTheFileImportsCompletely() {
        var plan=new ImportAdaptationService.Plan(Set.of("cargo"),Map.of(1,"number"),
                Map.of("tipo",new ImportAdaptationService.Adjust(List.of("Cooperativa"),true,false)));
        var result=adaptation.apply(batch,plan,shown(),catalog,ACTOR);
        var adapted=publications.get(result.versionId());
        assertThat(adapted.active()).isFalse();
        assertThat(adapted.content().definition().questions()).extracting(Question::id).containsExactly("tipo","numero_de_empleados");
        assertThat(adapted.content().definition().questions().getFirst().type()).isEqualTo("checkbox");
        assertThat(adapted.content().definition().description()).contains("se quitaron","se ajustaron","se crearon");
        assertThat(publications.get(version).content().definition().questions()).hasSize(3);
        assertThat(publications.publishedForSurvey(adapted.surveyId())).hasSize(2);

        var mapping=ImportSuggestions.propose(adapted.content().definition(),imports.batch(result.batchId()).table()).mapping();
        assertThat(mapping.columns()).allMatch(c->c.index()>=0);
        var historical=new CsvImportService.Mapping(mapping.columns(),-2,CsvImportService.HISTORICAL_VALUE,-1,-1,"AUTO","MIXTO_V1",true,"Revisión ficticia",CsvImportService.HISTORICAL_ACK);
        String revision=imports.mapColumns(result.batchId(),0,historical,ACTOR);
        var preview=imports.preview(result.batchId(),revision);
        assertThat(preview.rows()).allMatch(r->r.errors().isEmpty());
        var ids=imports.confirm(result.batchId(),revision,preview.hash(),true,ACTOR);
        assertThat(captures.input(ids.get(1)).answers().get("tipo")).containsExactlyInAnyOrder("PUBLICA","PRIVADA");
    }

    @Test void refusesSelectionsTheFileDoesNotSupport() {
        assertThatThrownBy(()->adaptation.apply(batch,new ImportAdaptationService.Plan(Set.of(),Map.of(),Map.of()),shown(),catalog,ACTOR)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->adaptation.apply(batch,new ImportAdaptationService.Plan(Set.of("tipo"),Map.of(),Map.of()),shown(),catalog,ACTOR))
                .hasMessageContaining("no tienen columna");
        assertThatThrownBy(()->adaptation.apply(batch,new ImportAdaptationService.Plan(Set.of(),Map.of(),Map.of("tipo",new ImportAdaptationService.Adjust(List.of("Inventada"),false,false))),shown(),catalog,ACTOR))
                .hasMessageContaining("valores observados");
        assertThatThrownBy(()->adaptation.apply(batch,new ImportAdaptationService.Plan(Set.of(),Map.of(),Map.of("tipo",new ImportAdaptationService.Adjust(List.of(),false,true))),shown(),catalog,ACTOR))
                .hasMessageContaining("otro formato");
        assertThat(publications.publishedForSurvey(publications.get(version).surveyId())).hasSize(1);
    }

    @Test void absentCasesAreGreyAndWithoutCasesTheSectionDoesNotAppear() throws Exception {
        String only=imports.upload(version,"solo-tipo.csv","Tipo de organización\nPública\n".getBytes(StandardCharsets.UTF_8),"PUNTO_COMA","GENERICO",ACTOR);
        String page=mvc.perform(get("/admin/importaciones/"+only)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(page).contains("data-import-adapt","value=\"FALTAN\"").doesNotContain("value=\"SOBRAN\"","value=\"FORMATO\"");
        assertThat(page.split("No se presenta",-1)).hasSize(3);

        String plain=drafts.create("Sin diferencias","Fixture sintético",ACTOR);
        drafts.section(plain,0,null,"Datos",ACTOR);
        drafts.question(plain,1,drafts.get(plain).sections().getFirst().id(),new Question("tipo","Datos","Tipo de organización","radio",false,
                List.of(new Question.Option("PUBLICA","Pública")),null,null,0,1,"",null,null),true,ACTOR);
        publications.publish(plain,2,ACTOR);
        String exact=imports.upload(plain,"exacto.csv","Tipo de organización\nPública\n".getBytes(StandardCharsets.UTF_8),"PUNTO_COMA","GENERICO",ACTOR);
        mvc.perform(get("/admin/importaciones/"+exact)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("data-import-adapt"))))
                .andExpect(content().string(containsString("Validar y continuar")));
    }

    @Test void pageShowsChipsAtTheTopAndOnlyMarkedChipsAreApplied() throws Exception {
        String page=mvc.perform(get("/admin/importaciones/"+batch)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Faltan columnas")))
                .andExpect(content().string(containsString("Sobran columnas")))
                .andExpect(content().string(containsString("Formato incorrecto")))
                .andExpect(content().string(containsString("Aplicar cambios seleccionados")))
                .andReturn().getResponse().getContentAsString();
        assertThat(page.indexOf("data-import-adapt")).isLessThan(page.indexOf("data-csv-mapping"));

        // Items of an unmarked chip are ignored: nothing is applied without a marked case.
        mvc.perform(post("/admin/importaciones/"+batch+"/aplicar-adaptacion").with(csrf()).param("missing","cargo").param("confirmed","true"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/admin/importaciones/"+batch+"/aplicar-adaptacion").with(csrf()).param("chip","FALTAN").param("missing","cargo"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/admin/importaciones/"+batch+"/aplicar-adaptacion").with(csrf()).param("chip","FALTAN","FORMATO").param("missing","cargo")
                        .param("adjust","tipo").param("kind.tipo","CATALOGO").param("labels.tipo","Cooperativa").param("multiple.tipo","true").param("confirmed","true"))
                .andExpect(status().is3xxRedirection());
        var versions=publications.publishedForSurvey(publications.get(version).surveyId());
        assertThat(versions).hasSize(2);
        var adapted=publications.get(versions.stream().filter(v->!v.id().equals(version)).findFirst().orElseThrow().id());
        assertThat(adapted.content().definition().questions()).extracting(Question::id).containsExactly("tipo");
    }
}

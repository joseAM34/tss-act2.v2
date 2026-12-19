package bo.edu.umss.mercado;

import bo.edu.umss.mercado.data.CanonicalJson;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Caso 3: una pregunta de selección única recibe varias opciones u opciones no catalogadas. Fixture sintético. */
@SpringBootTest(properties={"spring.datasource.url=${TEST_DATABASE_URL:jdbc:h2:mem:import-type-tests;MODE=PostgreSQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${TEST_DATABASE_USERNAME:sa}","spring.datasource.password=${TEST_DATABASE_PASSWORD:}"})
@AutoConfigureMockMvc @ActiveProfiles("test") @Transactional @WithMockUser(username="type-admin",roles="ADMIN")
class ImportTypeConversionIntegrationTest {
    static final String ACTOR="type-admin";
    @Autowired ImportCatalogService catalog;
    @Autowired CsvImportService imports;
    @Autowired DraftSurveyService drafts;
    @Autowired SurveyPublicationService publications;
    @Autowired CaptureStore captures;
    @Autowired MockMvc mvc;
    String version,batch,revision;

    @BeforeEach void setup() {
        version=drafts.create("Conversión ficticia","Fixture sintético",ACTOR);
        drafts.section(version,0,null,"Datos",ACTOR);
        String section=drafts.get(version).sections().getFirst().id();
        drafts.question(version,1,section,new Question("tipo","Datos","Tipo de organización","radio",false,
                List.of(new Question.Option("PUBLICA","Pública"),new Question.Option("PRIVADA","Privada")),null,null,0,1,"",null,null),true,ACTOR);
        publications.publish(version,2,ACTOR);
        batch=imports.upload(version,"tipos-ficticios.csv","Tipo de organización\nPública\n\"Pública, Privada\"\nCooperativa\n".getBytes(StandardCharsets.UTF_8),"PUNTO_COMA","GOOGLE_FORMS",ACTOR);
        revision=imports.mapColumns(batch,0,mapping(),ACTOR);
    }
    CsvImportService.Mapping mapping() {
        return new CsvImportService.Mapping(List.of(new CsvImportService.Column("tipo",0)),-2,CsvImportService.HISTORICAL_VALUE,-1,-1,
                "AUTO","MIXTO_V1",true,"Revisión ficticia",CsvImportService.HISTORICAL_ACK);
    }

    @Test void singleChoiceWithSeveralSelectionsProposesConversionAndNewLabel() {
        var proposals=catalog.proposals(batch,revision);
        assertThat(proposals).singleElement().satisfies(p->{
            assertThat(p.questionId()).isEqualTo("tipo");
            assertThat(p.convertToMultiple()).isTrue();
            assertThat(p.labels()).containsExactly("Cooperativa");
        });
    }

    @Test void conversionCreatesACheckboxSuccessorAndTheFileImportsWithoutErrors() {
        String draft=catalog.prepare(batch,revision,imports.preview(batch,revision).hash(),"tipo",List.of("Cooperativa"),true,ACTOR);
        var q=drafts.get(draft).items().getFirst().question();
        assertThat(q.type()).isEqualTo("checkbox");
        assertThat(q.options()).extracting(Question.Option::label).containsExactly("Pública","Privada","Cooperativa");
        assertThat(q.maxSelections()).isEqualTo(3);
        assertThat(publications.get(version).content().definition().questions().getFirst().type()).isEqualTo("radio");

        publications.publish(draft,drafts.get(draft).revision(),ACTOR);
        String reused=catalog.reuse(batch,draft,ACTOR);
        String fresh=imports.mapColumns(reused,0,mapping(),ACTOR);
        var preview=imports.preview(reused,fresh);
        assertThat(preview.rows()).allMatch(r->r.errors().isEmpty());
        var ids=imports.confirm(reused,fresh,preview.hash(),true,ACTOR);
        assertThat(captures.input(ids.get(1)).answers().get("tipo")).containsExactlyInAnyOrder("PUBLICA","PRIVADA");
        assertThat(captures.input(ids.get(2)).answers().get("tipo")).containsExactly("OBS_"+CanonicalJson.hash("Cooperativa").substring(0,12));
    }

    @Test void addingOnlyALabelKeepsSingleChoiceAndConversionIsRefusedWithoutEvidence() {
        String draft=catalog.prepare(batch,revision,imports.preview(batch,revision).hash(),"tipo",List.of("Cooperativa"),false,ACTOR);
        assertThat(drafts.get(draft).items().getFirst().question().type()).isEqualTo("radio");

        String other=drafts.create("Sin varias selecciones","Fixture sintético",ACTOR);
        drafts.section(other,0,null,"Datos",ACTOR);
        drafts.question(other,1,drafts.get(other).sections().getFirst().id(),new Question("tipo","Datos","Tipo de organización","radio",false,
                List.of(new Question.Option("PUBLICA","Pública")),null,null,0,1,"",null,null),true,ACTOR);
        publications.publish(other,2,ACTOR);
        String b=imports.upload(other,"una.csv","Tipo de organización\nMixta\n".getBytes(StandardCharsets.UTF_8),"PUNTO_COMA","GOOGLE_FORMS",ACTOR);
        String r=imports.mapColumns(b,0,mapping(),ACTOR);
        assertThat(catalog.proposals(b,r)).singleElement().satisfies(p->{assertThat(p.convertToMultiple()).isFalse();assertThat(p.labels()).containsExactly("Mixta");});
        assertThatThrownBy(()->catalog.prepare(b,r,imports.preview(b,r).hash(),"tipo",List.of(),true,ACTOR)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void previewShowsTheConversionOption() throws Exception {
        mvc.perform(get("/admin/importaciones/"+batch+"/vista-previa").param("revisionId",revision)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Convertir a selección múltiple")))
                .andExpect(content().string(containsString("Cooperativa")));
    }

    @Test void numberWithFreeTextValuesConvertsToTextKeepingValuesAsWritten() throws Exception {
        String other=drafts.create("Número ficticio","Fixture sintético",ACTOR);
        drafts.section(other,0,null,"Datos",ACTOR);
        drafts.question(other,1,drafts.get(other).sections().getFirst().id(),new Question("empleados","Datos","Número de empleados","number",false,
                List.of(),null,null,0,1,"",0,100000),true,ACTOR);
        publications.publish(other,2,ACTOR);
        String b=imports.upload(other,"numeros.csv","Número de empleados\n120\nunos 50\n".getBytes(StandardCharsets.UTF_8),"PUNTO_COMA","GENERICO",ACTOR);
        var m=new CsvImportService.Mapping(List.of(new CsvImportService.Column("empleados",0)),-2,CsvImportService.HISTORICAL_VALUE,-1,-1,
                "AUTO","MIXTO_V1",true,"Revisión ficticia",CsvImportService.HISTORICAL_ACK);
        String r=imports.mapColumns(b,0,m,ACTOR);
        assertThat(catalog.textConversions(b,r)).singleElement().satisfies(c->{
            assertThat(c.type()).isEqualTo("number");assertThat(c.examples()).containsExactly("unos 50");assertThat(c.target()).isEqualTo("text");});
        mvc.perform(get("/admin/importaciones/"+b+"/vista-previa").param("revisionId",r)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Convertir a texto en un borrador")));

        String draft=catalog.convertToText(b,r,imports.preview(b,r).hash(),"empleados",ACTOR);
        var q=drafts.get(draft).items().getFirst().question();
        assertThat(q.type()).isEqualTo("text");assertThat(q.min()).isNull();assertThat(q.max()).isNull();
        assertThat(publications.get(other).content().definition().questions().getFirst().type()).isEqualTo("number");
        publications.publish(draft,drafts.get(draft).revision(),ACTOR);
        String reused=catalog.reuse(b,draft,ACTOR);
        var preview=imports.preview(reused,imports.mapColumns(reused,0,m,ACTOR));
        assertThat(preview.rows()).allMatch(row->row.errors().isEmpty());
    }

    @Test void textConversionIsRefusedWhenValuesFitTheFormat() {
        String other=drafts.create("Número válido","Fixture sintético",ACTOR);
        drafts.section(other,0,null,"Datos",ACTOR);
        drafts.question(other,1,drafts.get(other).sections().getFirst().id(),new Question("empleados","Datos","Número de empleados","number",false,
                List.of(),null,null,0,1,"",null,null),true,ACTOR);
        publications.publish(other,2,ACTOR);
        String b=imports.upload(other,"validos.csv","Número de empleados\n120\n".getBytes(StandardCharsets.UTF_8),"PUNTO_COMA","GENERICO",ACTOR);
        String r=imports.mapColumns(b,0,new CsvImportService.Mapping(List.of(new CsvImportService.Column("empleados",0)),-2,CsvImportService.HISTORICAL_VALUE,-1,-1,
                "AUTO","MIXTO_V1",true,"Revisión ficticia",CsvImportService.HISTORICAL_ACK),ACTOR);
        assertThat(catalog.textConversions(b,r)).isEmpty();
        assertThatThrownBy(()->catalog.convertToText(b,r,imports.preview(b,r).hash(),"empleados",ACTOR)).isInstanceOf(IllegalArgumentException.class);
    }
}

package bo.edu.umss.mercado;

import bo.edu.umss.mercado.data.CaptureTimeline;
import bo.edu.umss.mercado.importing.*;
import bo.edu.umss.mercado.response.DuplicateReviewService;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** CP-C4-38: los repetidos se muestran con todos sus datos antes de importar y se pueden decidir ahí o después. */
@SpringBootTest(properties={"spring.datasource.url=${TEST_DATABASE_URL:jdbc:h2:mem:import-duplicates-tests;MODE=PostgreSQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${TEST_DATABASE_USERNAME:sa}","spring.datasource.password=${TEST_DATABASE_PASSWORD:}"})
@AutoConfigureMockMvc @ActiveProfiles("test") @WithMockUser(username="duplicates-admin",roles="ADMIN") @Transactional
class ImportDuplicatesIntegrationTest {
    @Autowired DraftSurveyService drafts;
    @Autowired SurveyPublicationService publications;
    @Autowired CsvImportService csv;
    @Autowired DuplicateReviewService duplicates;
    @Autowired bo.edu.umss.mercado.statistics.WorkspaceResultsService results;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    String version,surveyId,slug;
    static final String HEADERS="Marca temporal;Dirección de correo electrónico;Consentimiento;Trabaja;Cargo\n";
    // Ana respondió tres veces; Luz, dos; Eva, una.
    static final String FILE=HEADERS+"2026-07-09T10:00:00-04:00;ana@example.test;Sí;No;<b>Practicante</b>\n"
            +"2026-10-02T09:00:00-04:00;luz@example.test;Sí;Sí;Analista\n"
            +"2026-10-05T08:00:00-04:00;ANA@example.test ;Sí;Sí;Tester\n"
            +"2026-10-06T08:00:00-04:00;eva@example.test;Sí;Sí;Docente\n"
            +"2026-10-13T20:30:00-04:00;ana@example.test;Sí;Sí;Desarrolladora\n"
            +"2026-10-02T09:05:00-04:00;luz@example.test;Sí;Sí;Analista de datos\n";

    @BeforeEach void setup() { publish(); }
    void publish() {
        version=drafts.create("Encuesta con repetidos "+UUID.randomUUID(),"Datos ficticios","duplicates-admin");
        drafts.section(version,0,null,"Datos","duplicates-admin");String section=drafts.get(version).sections().getFirst().id();
        drafts.question(version,1,section,new Question("trabaja","Datos","Trabaja","radio",true,List.of(new Question.Option("SI","Sí"),new Question.Option("NO","No")),null,null,0,1,"",null,null),true,"duplicates-admin");
        drafts.question(version,2,section,new Question("cargo","Datos","Cargo","text",false,List.of(),null,null,0,1,"",null,null),true,"duplicates-admin");
        publications.publish(version,3,"duplicates-admin");
        surveyId=publications.get(version).surveyId();slug=publications.get(version).slug();
    }
    String upload(String name,String content) { return csv.upload(version,name,content.getBytes(StandardCharsets.UTF_8),"AUTO","GOOGLE_FORMS","duplicates-admin"); }
    String map(String batch) {
        var p=ImportSuggestions.propose(publications.get(version).content().definition(),csv.batch(batch).table()).mapping();
        return csv.mapColumns(batch,0,new CsvImportService.Mapping(p.columns(),p.consentColumn(),"Sí",p.dateColumn(),p.externalIdColumn(),"AUTO","AUTO",true,"Revisado","Revisado"),"duplicates-admin");
    }
    ResultActions confirm(String batch,String revision,String... params) throws Exception {
        var request=post("/admin/importaciones/"+batch+"/confirmar").with(csrf()).param("revisionId",revision).param("previewHash",csv.preview(batch,revision).hash());
        for(int i=0;i<params.length;i+=2) request.param(params[i],params[i+1]);
        return mvc.perform(request);
    }
    Set<String> excluded() { return duplicates.confirmedAt(surveyId,CaptureTimeline.now()).keySet(); }
    @SuppressWarnings("unchecked") int counted() {
        return ((List<Object>)results.load(slug,List.of(version),"","","duplicates-admin",false).logical().get("matrix")).size();
    }

    @Test void previewShowsEveryRepeatedSubmissionWithAllItsDataBeforeImporting() throws Exception {
        String batch=upload("titulados.csv",FILE),revision=map(batch);
        var preview=csv.preview(batch,revision);
        assertThat(preview.groups()).extracting(ImportCoincidences.Group::rows).containsExactly(List.of(2,4,6),List.of(3,7));
        assertThat(preview.groups()).allSatisfy(g->assertThat(g.signals()).containsExactly("Correo electrónico"));
        mvc.perform(get("/admin/importaciones/"+batch+"/vista-previa").param("revisionId",revision)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Hay 2 grupos de envíos que parecen repetidos")))
                .andExpect(content().string(containsString("Contar solo el más reciente")))
                .andExpect(content().string(containsString("Fila 6 · 13/10/2026 20:30")))
                .andExpect(content().string(containsString("Dirección de correo electrónico")))
                .andExpect(content().string(containsString("Desarrolladora")))
                .andExpect(content().string(containsString("&lt;b&gt;Practicante&lt;/b&gt;")))
                .andExpect(content().string(not(containsString("<b>Practicante</b>"))));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_response WHERE dynamic_survey_id=?",Integer.class,surveyId)).isZero();
        assertThat(duplicates.pendingGroupCount(surveyId)).isZero();
    }

    @Test void onlyTheMostRecentCountsAndTheRestStaysStored() throws Exception {
        String batch=upload("titulados.csv",FILE),revision=map(batch);
        confirm(batch,revision).andExpect(status().isBadRequest()).andExpect(content().string(containsString("Elige qué hacer con el grupo 1")));
        confirm(batch,revision,"grupo.1","RECIENTE").andExpect(status().isBadRequest()).andExpect(content().string(containsString("Elige qué hacer con el grupo 2")));
        assertThat(csv.imported(batch)).isEmpty();
        String hash=csv.preview(batch,revision).hash();
        confirm(batch,revision,"grupo.1","RECIENTE","grupo.2","TODOS").andExpect(redirectedUrl("/admin/importaciones/"+batch));
        var ids=csv.imported(batch);
        assertThat(ids).hasSize(6);
        assertThat(excluded()).containsExactlyInAnyOrder(ids.get(0),ids.get(2)); // las filas 2 y 4 de Ana
        assertThat(counted()).isEqualTo(4);
        assertThat(duplicates.pendingGroupCount(surveyId)).isZero();
        assertThat(jdbc.queryForList("SELECT DISTINCT actor FROM response_duplicate_decision x JOIN response_duplicate_review d ON d.id=x.review_id JOIN survey_response r ON r.id=d.response_id WHERE r.dynamic_survey_id=?",String.class,surveyId))
                .containsExactly("duplicates-admin");
        mvc.perform(get("/admin/importaciones/"+batch)).andExpect(content().string(containsString("Los envíos parecidos ya están revisados")))
                .andExpect(content().string(containsString("2 envíos de este archivo no cuentan en los resultados por estar repetidos")));
        // Un doble clic devuelve lo ya importado sin registrar otra decisión.
        int decisions=jdbc.queryForObject("SELECT COUNT(*) FROM response_duplicate_decision",Integer.class);
        mvc.perform(post("/admin/importaciones/"+batch+"/confirmar").with(csrf()).param("revisionId",revision).param("previewHash",hash).param("grupo.1","RECIENTE").param("grupo.2","TODOS"))
                .andExpect(redirectedUrl("/admin/importaciones/"+batch));
        assertThat(csv.imported(batch)).isEqualTo(ids);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM response_duplicate_decision",Integer.class)).isEqualTo(decisions);
    }

    @Test void eachRowCanBeCountedStoredWithoutCountingOrLeftOut() throws Exception {
        String batch=upload("titulados.csv",FILE),revision=map(batch);
        String[] none={"grupo.1","ELEGIR","fila.2","OMITIR","fila.4","NO_CONTAR","fila.6","NO_CONTAR","grupo.2","TODOS"};
        confirm(batch,revision,none).andExpect(status().isBadRequest()).andExpect(content().string(containsString("al menos un envío debe contar")));
        confirm(batch,revision,"grupo.1","ELEGIR","fila.2","OMITIR","fila.4","BORRAR","fila.6","CONTAR","grupo.2","TODOS").andExpect(status().isBadRequest());
        assertThat(csv.imported(batch)).isEmpty();
        confirm(batch,revision,"grupo.1","ELEGIR","fila.2","OMITIR","fila.4","CONTAR","fila.6","NO_CONTAR","grupo.2","TODOS").andExpect(status().is3xxRedirection());
        var ids=csv.imported(batch);
        assertThat(ids).hasSize(5); // la fila 2 no se importó
        assertThat(jdbc.queryForList("SELECT row_number FROM csv_import_row WHERE batch_id=? ORDER BY row_number",Integer.class,batch)).containsExactly(3,4,5,6,7);
        assertThat(excluded()).containsExactly(ids.get(3)); // fila 6
        assertThat(counted()).isEqualTo(4);
    }

    @Test void decidingLaterImportsEverythingAndKeepsANoticeUntilTheGroupIsReviewed() throws Exception {
        String batch=upload("titulados.csv",FILE),revision=map(batch);
        confirm(batch,revision,"decideLater","true").andExpect(redirectedUrl("/admin/importaciones/"+batch));
        var ids=csv.imported(batch);
        assertThat(ids).hasSize(6);assertThat(counted()).isEqualTo(6);assertThat(duplicates.pendingGroupCount(surveyId)).isEqualTo(2);
        mvc.perform(get("/admin/importaciones/"+batch)).andExpect(content().string(containsString("Quedan 2 grupos de envíos parecidos por revisar")));
        for(String section:List.of("","/respuestas","/resultados"))
            mvc.perform(get("/admin/espacio/"+slug+section)).andExpect(content().string(containsString("Hay 2 grupos de envíos que parecen repetidos")));
        mvc.perform(get("/admin/duplicados")).andExpect(status().isOk())
                .andExpect(content().string(containsString("2 grupos por revisar"))).andExpect(content().string(containsString("Envíos duplicados (2)")))
                .andExpect(content().string(containsString("Fila 6 de titulados.csv"))).andExpect(content().string(containsString("Desarrolladora")))
                .andExpect(content().string(containsString("&lt;b&gt;Practicante&lt;/b&gt;")));

        String ana1=ids.get(0),ana2=ids.get(2),ana3=ids.get(4);
        mvc.perform(post("/admin/duplicados/grupo").param("envio",ana1,ana2,ana3).param("modo","RECIENTE")).andExpect(status().isForbidden());
        mvc.perform(post("/admin/duplicados/grupo").with(csrf()).param("envio",ana1,ana2).param("modo","TODOS")).andExpect(status().isConflict()); // falta un envío del grupo
        mvc.perform(post("/admin/duplicados/grupo").with(csrf()).param("envio",ana1,ana2,ana3).param("modo","ELEGIR")).andExpect(status().isBadRequest()); // ninguno contaría
        mvc.perform(post("/admin/duplicados/grupo").with(csrf()).param("envio",ana1,ana2,ana3)).andExpect(status().isBadRequest());
        assertThat(excluded()).isEmpty();
        mvc.perform(post("/admin/duplicados/grupo").with(csrf()).param("envio",ana1,ana2,ana3).param("modo","RECIENTE"))
                .andExpect(redirectedUrl("/admin/duplicados")).andExpect(flash().attribute("message",containsString("2 envíos dejan de contar")));
        assertThat(excluded()).containsExactlyInAnyOrder(ana1,ana2);assertThat(counted()).isEqualTo(4);assertThat(duplicates.pendingGroupCount(surveyId)).isEqualTo(1);
        // Cambiar de opinión registra otra revisión y no borra nada.
        mvc.perform(post("/admin/duplicados/grupo").with(csrf()).param("envio",ana1,ana2,ana3).param("modo","ELEGIR").param("cuenta",ana1)).andExpect(status().is3xxRedirection());
        assertThat(excluded()).containsExactlyInAnyOrder(ana2,ana3);
        mvc.perform(post("/admin/duplicados/grupo").with(csrf()).param("envio",ana1,ana2,ana3).param("modo","TODOS")).andExpect(status().is3xxRedirection());
        assertThat(excluded()).isEmpty();assertThat(counted()).isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_response WHERE dynamic_survey_id=?",Integer.class,surveyId)).isEqualTo(6);
    }

    @Test void newRowsAreComparedWithStoredSubmissionsAndCanReplaceThem() throws Exception {
        String first=upload("primero.csv",HEADERS+"2026-07-09T10:00:00-04:00;ana@example.test;Sí;No;Practicante\n2026-07-10T10:00:00-04:00;eva@example.test;Sí;Sí;Docente\n"),firstRevision=map(first);
        confirm(first,firstRevision).andExpect(status().is3xxRedirection());
        String ana=csv.imported(first).getFirst();
        String second=upload("segundo.csv",HEADERS+"2026-10-13T10:00:00-04:00;ana@example.test;Sí;Sí;Desarrolladora\n"),revision=map(second);
        assertThat(csv.preview(second,revision).groups()).singleElement().satisfies(g->{assertThat(g.rows()).containsExactly(2);assertThat(g.responseIds()).containsExactly(ana);});
        mvc.perform(get("/admin/importaciones/"+second+"/vista-previa").param("revisionId",revision)).andExpect(content().string(containsString("Fila 2 de primero.csv · 09/07/2026 10:00 · ya guardado")))
                .andExpect(content().string(containsString("Practicante")));
        confirm(second,revision,"grupo.1","RECIENTE").andExpect(status().is3xxRedirection());
        assertThat(excluded()).containsExactly(ana);assertThat(counted()).isEqualTo(2);
    }

    @Test void earlierImportsWithoutRecordAreFoundAndSimulatedSubmissionsAreNot() throws Exception {
        String batch=upload("titulados.csv",FILE),revision=map(batch);
        confirm(batch,revision,"decideLater","true").andExpect(status().is3xxRedirection());
        jdbc.update("DELETE FROM response_duplicate_review"); // como un archivo importado antes de este control
        assertThat(duplicates.pendingGroupCount(surveyId)).isZero();
        mvc.perform(post("/admin/duplicados/buscar")).andExpect(status().isForbidden());
        mvc.perform(post("/admin/duplicados/buscar").with(csrf())).andExpect(redirectedUrl("/admin/duplicados")).andExpect(flash().attribute("message",containsString("por revisar")));
        assertThat(duplicates.pendingGroupCount(surveyId)).isEqualTo(2);assertThat(excluded()).isEmpty();
        int pairs=jdbc.queryForObject("SELECT COUNT(*) FROM response_duplicate_review",Integer.class);
        duplicates.scan(true);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM response_duplicate_review",Integer.class)).isEqualTo(pairs); // repetir la búsqueda no duplica avisos
        // Un envío simulado con el correo de Ana no es una participación: no entra en ningún grupo.
        String luz=csv.imported(batch).get(1);
        jdbc.update("DELETE FROM response_duplicate_review");
        jdbc.update("INSERT INTO response_simulation (id,version_id,generator,seed,seed_assigned,probability_rule,requested_count,created_count,rejected_attempts,numbers_used,actor,created_at) VALUES ('sim',?,'RANDOM',1,TRUE,'IGUALES',1,1,0,1,'duplicates-admin',CURRENT_TIMESTAMP)",version);
        jdbc.update("INSERT INTO response_simulation_member (simulation_id,response_id,position) VALUES ('sim',?,1)",luz);
        duplicates.scan(true);
        assertThat(duplicates.pendingGroupCount(surveyId)).isEqualTo(1); // queda el grupo de Ana; el de Luz ya no tiene dos envíos reales
    }

    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void aRejectedDecisionImportsNothing() throws Exception {
        // 2 y 3 comparten correo; 3 y 4, nombre. Sin la fila 3, la 2 queda sola y no puede dejar de contar.
        String batch=upload("cadena.csv","Correo;Nombre;Consentimiento;Trabaja;Cargo\nana@example.test;Ana;Sí;Sí;A\nana@example.test;Luz;Sí;Sí;B\nluz@example.test;Luz;Sí;Sí;C\n"),revision=map(batch);
        assertThat(csv.preview(batch,revision).groups()).extracting(ImportCoincidences.Group::rows).containsExactly(List.of(2,3,4));
        confirm(batch,revision,"grupo.1","RECIENTE").andExpect(status().isBadRequest()).andExpect(content().string(containsString("falta la fecha")));
        confirm(batch,revision,"grupo.1","ELEGIR","fila.2","NO_CONTAR","fila.3","OMITIR","fila.4","CONTAR").andExpect(status().isBadRequest())
                .andExpect(content().string(containsString(DuplicateReviewService.ONE_COUNTS)));
        assertThat(csv.imported(batch)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_response WHERE dynamic_survey_id=?",Integer.class,surveyId)).isZero();
        confirm(batch,revision,"grupo.1","ELEGIR","fila.2","NO_CONTAR","fila.3","NO_CONTAR","fila.4","CONTAR").andExpect(status().is3xxRedirection());
        assertThat(excluded()).containsExactlyInAnyOrderElementsOf(csv.imported(batch).subList(0,2));
    }
}

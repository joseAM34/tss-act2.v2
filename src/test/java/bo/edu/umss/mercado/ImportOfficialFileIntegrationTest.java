package bo.edu.umss.mercado;

import bo.edu.umss.mercado.importing.*;
import bo.edu.umss.mercado.survey.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Un archivo con las preguntas oficiales se importa aunque se elija la versión para respuestas nuevas. Fixture sintético. */
@SpringBootTest(properties={"spring.datasource.url=${TEST_DATABASE_URL:jdbc:h2:mem:import-official-tests;MODE=PostgreSQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${TEST_DATABASE_USERNAME:sa}","spring.datasource.password=${TEST_DATABASE_PASSWORD:}"})
@AutoConfigureMockMvc @ActiveProfiles("test") @WithMockUser(username="official-admin",roles="ADMIN") @Transactional
class ImportOfficialFileIntegrationTest {
    static final String ACTOR="official-admin", GRADUATES="titulados-oficial", EMPLOYERS="empleadores-oficial";
    @Autowired PredefinedSurveyService predefined;
    @Autowired OfficialSurveyTemplates templates;
    @Autowired DraftSurveyService drafts;
    @Autowired SurveyPublicationService publications;
    @Autowired CsvImportService imports;
    @Autowired ImportAdaptationService adaptation;
    @Autowired ImportCatalogService catalog;
    @Autowired MockMvc mvc;

    String published(String key,boolean forCollection) {
        String id=predefined.install(List.of(key),forCollection,ACTOR).getFirst().versionId();
        return publications.publish(id,drafts.get(id).revision(),ACTOR);
    }
    List<Question> questions(String version) { return publications.get(version).content().definition().questions(); }
    String versionOf(String batch) { return imports.batch(batch).versionId(); }

    /** Encabezados de esas preguntas y dos filas con la primera opción o un texto; {@code values} fija algunas respuestas. */
    byte[] file(List<Question> questions,Map<String,List<String>> values) {
        var lines=new ArrayList<String>();
        lines.add(questions.stream().map(q->cell(q.label())).collect(Collectors.joining(";")));
        for(int row=0;row<2;row++) { int r=row;
            lines.add(questions.stream().map(q->cell(values.containsKey(q.id())?values.get(q.id()).get(r):answer(q,r))).collect(Collectors.joining(";"))); }
        return String.join("\n",lines).getBytes(StandardCharsets.UTF_8);
    }
    String cell(String value) { return "\""+value.replace("\"","\"\"")+"\""; }
    String answer(Question q,int row) {
        if(!q.options().isEmpty()) return q.options().getFirst().label();
        return switch(q.type()) { case "number" -> "2"+row; case "email" -> "ficticio"+row+"@example.org"; default -> "Dato ficticio "+row; };
    }
    static final Map<String,List<String>> AS_IN_EXCEL=Map.of("anios_vida_profesional",List.of("2 años","15"),"tiempo_desempleado",List.of("6 meses","1 año"));

    String upload(String version,byte[] file) throws Exception {
        String location=mvc.perform(multipart("/admin/importaciones").file(new MockMultipartFile("file","oficial-ficticio.csv","text/csv",file))
                .param("versionId",version).param("delimiter","PUNTO_COMA").with(csrf())).andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl();
        return location.substring(location.lastIndexOf('/')+1);
    }
    String page(String batch) throws Exception { return mvc.perform(get("/admin/importaciones/"+batch)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(); }

    @Test void theOfficialGraduateFileNeedsNoAdaptationInTheVersionForNewAnswers() throws Exception {
        String chosen=published(GRADUATES,true);
        var before=questions(chosen);
        assertThat(before).extracting(Question::id).contains("meses_desempleado","financiamiento_futuro");
        byte[] file=file(templates.get(GRADUATES).questions(),AS_IN_EXCEL);

        String batch=upload(chosen,file);
        String used=versionOf(batch);
        assertThat(used).isNotEqualTo(chosen);
        assertThat(publications.get(used).surveyId()).isEqualTo(publications.get(chosen).surveyId());
        assertThat(publications.get(used).active()).isFalse();
        assertThat(publications.get(used).content().definition().description()).contains("como vienen en el archivo");
        assertThat(questions(used)).extracting(Question::id).containsExactlyInAnyOrderElementsOf(templates.get(GRADUATES).questions().stream().map(Question::id).toList());
        assertThat(questions(used)).filteredOn(q->Set.of("anios_vida_profesional","tiempo_desempleado").contains(q.id())).extracting(Question::type).containsOnly("text");
        assertThat(questions(chosen)).isEqualTo(before);
        assertThat(page(batch)).doesNotContain("data-import-adapt","data-import-source").contains("Validar y continuar");

        // Todas las filas quedan listas y conservan el texto del archivo.
        var shown=ImportSuggestions.propose(publications.get(used).content().definition(),imports.batch(batch).table()).mapping();
        var mapping=new CsvImportService.Mapping(shown.columns(),-2,CsvImportService.HISTORICAL_VALUE,-1,-1,"AUTO","MIXTO_V1",true,"Revisión ficticia",CsvImportService.HISTORICAL_ACK);
        var preview=imports.preview(batch,imports.mapColumns(batch,0,mapping,ACTOR));
        assertThat(preview.valid()).isTrue();

        // Volver a subirlo usa la misma versión y el mismo lote.
        assertThat(upload(chosen,file)).isEqualTo(batch);
        assertThat(publications.publishedForSurvey(publications.get(chosen).surveyId())).hasSize(2);
    }

    /** La página a la que lleva la subida, con el aviso que solo se muestra esa vez. */
    String pageAfterUpload(String version,byte[] file) throws Exception {
        var result=mvc.perform(multipart("/admin/importaciones").file(new MockMultipartFile("file","oficial-ficticio.csv","text/csv",file))
                .param("versionId",version).param("delimiter","PUNTO_COMA").with(csrf())).andReturn();
        var request=get(result.getResponse().getRedirectedUrl());
        if(!result.getFlashMap().isEmpty()) request.flashAttrs(result.getFlashMap());
        return mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }
    List<String> noticeChanges(String page) {
        assertThat(page).contains("data-import-changes");
        String list=page.substring(page.indexOf("data-import-changes")); list=list.substring(0,list.indexOf("</ul>"));
        return java.util.regex.Pattern.compile("<li>(.*?)</li>").matcher(list).results().map(m->m.group(1)).toList();
    }

    @Test void theNoticeNamesBothVersionsAndEveryGraduateFieldThatChanges() throws Exception {
        String page=pageAfterUpload(published(GRADUATES,true),file(templates.get(GRADUATES).questions(),AS_IN_EXCEL));
        assertThat(page).contains("data-import-placed","usamos la versión v2","La versión v1 pide algunos datos de otra forma","La versión v1 conserva todos sus campos");
        assertThat(noticeChanges(page)).containsExactlyInAnyOrder("Años de vida profesional: se guarda como texto, como viene en el archivo.",
                "Tiempo total de desempleo: se guarda como viene en el archivo, no en meses.",
                "Financiamiento previsto para el posgrado: no se incluye, porque el archivo no lo trae.");
    }

    @Test void theNoticeNamesTheEmployerFieldsThatAreNotIncluded() throws Exception {
        String page=pageAfterUpload(published(EMPLOYERS,true),file(templates.get(EMPLOYERS).questions(),Map.of()));
        assertThat(noticeChanges(page)).containsExactly("Cargo de quien responde: no se incluye, porque el archivo no lo trae.",
                "Otro cargo de quien responde: no se incluye, porque el archivo no lo trae.");
    }

    @Test void theNoticeDoesNotPromiseAFieldThatTheFileLacks() throws Exception {
        var kept=templates.get(GRADUATES).questions().stream().filter(q->!q.id().equals("tiempo_desempleado")).toList();
        String page=pageAfterUpload(published(GRADUATES,true),file(kept,AS_IN_EXCEL));
        assertThat(noticeChanges(page)).noneMatch(change->change.startsWith("Tiempo total de desempleo"));
        assertThat(page).contains("data-import-adapt");
    }

    @Test void aVersionThatAlreadyFitsShowsNoNotice() throws Exception {
        assertThat(pageAfterUpload(published(EMPLOYERS,false),file(templates.get(EMPLOYERS).questions(),Map.of()))).doesNotContain("data-import-placed","data-import-changes");
    }

    @Test void anExistingVersionWithTheFileQuestionsIsReused() throws Exception {
        String base=published(GRADUATES,false);
        String collection=publications.successorForCollection(base,ACTOR);
        publications.publish(collection,drafts.get(collection).revision(),ACTOR);
        assertThat(versionOf(upload(collection,file(templates.get(GRADUATES).questions(),AS_IN_EXCEL)))).isEqualTo(base);
        assertThat(publications.publishedForSurvey(publications.get(base).surveyId())).hasSize(2);
    }

    @Test void aBatchAlreadyLeftHalfAdaptedOffersTheFileQuestionsInsteadOfThePanel() throws Exception {
        String chosen=published(GRADUATES,true);
        byte[] file=file(templates.get(GRADUATES).questions(),AS_IN_EXCEL);
        String batch=imports.upload(chosen,"oficial-ficticio.csv",file,"PUNTO_COMA","GENERICO",ACTOR);
        var shown=ImportSuggestions.propose(publications.get(chosen).content().definition(),imports.batch(batch).table()).mapping();
        // Es lo que ocurría antes: tras quitar lo que faltaba, seguían los avisos de años y de desempleo.
        var half=adaptation.apply(batch,new ImportAdaptationService.Plan(Set.of("meses_desempleado","financiamiento_futuro"),Map.of(),Map.of()),shown,catalog,ACTOR);
        assertThat(page(half.batchId())).contains("data-import-source","Años de vida profesional: se guarda como texto","Tiempo total de desempleo: se guarda como viene en el archivo")
                .doesNotContain("data-import-adapt");

        String location=mvc.perform(post("/admin/importaciones/"+half.batchId()+"/usar-preguntas-del-archivo").with(csrf())).andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();
        String moved=location.substring(location.lastIndexOf('/')+1);
        assertThat(questions(versionOf(moved))).extracting(Question::id).contains("tiempo_desempleado");
        assertThat(page(moved)).doesNotContain("data-import-adapt","data-import-source");
    }

    @Test void aFileCollectedWithTheNewQuestionsStaysInItsVersion() throws Exception {
        String chosen=published(GRADUATES,true);
        assertThat(versionOf(upload(chosen,file(questions(chosen),Map.of("meses_desempleado",List.of("3","0")))))).isEqualTo(chosen);
        String base=published(EMPLOYERS,false);
        assertThat(versionOf(upload(base,file(templates.get(EMPLOYERS).questions(),Map.of())))).isEqualTo(base);
        assertThat(versionOf(upload(chosen,"Otra pregunta;Más\nuno;dos\n".getBytes(StandardCharsets.UTF_8)))).isEqualTo(chosen);
    }

    @Test void theOfficialEmployerFileDoesNotAskForTheInformantRole() throws Exception {
        String chosen=published(EMPLOYERS,true);
        String used=versionOf(upload(chosen,file(templates.get(EMPLOYERS).questions(),Map.of())));
        assertThat(used).isNotEqualTo(chosen);
        assertThat(questions(used)).extracting(Question::id).doesNotContain("cargo_informante","otro_cargo_informante").hasSize(templates.get(EMPLOYERS).questions().size());
    }

    @Test void columnsThatAreReallyMissingOrExtraStillAppearInThePanelWithTheirAction() throws Exception {
        String chosen=published(GRADUATES,true);
        var kept=new ArrayList<>(templates.get(GRADUATES).questions()); var missing=kept.removeLast();
        kept.add(new Question("ajena","","Pregunta que la encuesta no tiene","text",false,List.of(),null,null,0,1,"",null,null));
        String page=page(upload(chosen,file(kept,AS_IN_EXCEL)));
        assertThat(page).contains("data-import-adapt","Se eliminarán campos","Se añadirán campos","import-chip-icon","value=\"FALTAN\"","value=\"SOBRAN\"")
                .doesNotContain("value=\"FORMATO\"");
        assertThat(page).contains("name=\"missing\" value=\""+missing.id()+"\"").doesNotContain("name=\"missing\" value=\"financiamiento_futuro\"");
    }

    @Test void anOpenDraftIsNeverPublishedByTheImport() throws Exception {
        String chosen=published(GRADUATES,true);
        String draft=publications.successor(chosen,ACTOR);
        String batch=upload(chosen,file(templates.get(GRADUATES).questions(),AS_IN_EXCEL));
        assertThat(versionOf(batch)).isEqualTo(chosen);
        assertThat(page(batch)).contains("data-import-source");
        mvc.perform(post("/admin/importaciones/"+batch+"/usar-preguntas-del-archivo").with(csrf())).andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("borrador en edición")));
        assertThat(drafts.editable(draft)).isTrue();
    }

    @Test void placingRequiresAnAdministrator() throws Exception {
        String chosen=published(GRADUATES,true);
        String batch=imports.upload(chosen,"oficial-ficticio.csv",file(templates.get(GRADUATES).questions(),AS_IN_EXCEL),"PUNTO_COMA","GENERICO",ACTOR);
        mvc.perform(post("/admin/importaciones/"+batch+"/usar-preguntas-del-archivo")).andExpect(status().isForbidden());
        mvc.perform(post("/admin/importaciones/"+batch+"/usar-preguntas-del-archivo").with(csrf())
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous())).andExpect(status().is3xxRedirection());
        assertThat(publications.publishedForSurvey(publications.get(chosen).surveyId())).hasSize(1);
    }
}

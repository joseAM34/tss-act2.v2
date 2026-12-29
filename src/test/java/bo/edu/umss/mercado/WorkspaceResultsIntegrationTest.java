package bo.edu.umss.mercado;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.survey.*;
import bo.edu.umss.mercado.statistics.*;
import bo.edu.umss.mercado.response.SurveyResponseRepository;
import bo.edu.umss.mercado.wrangling.*;
import bo.edu.umss.mercado.reporting.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.datasource.url=${TEST_DATABASE_URL:jdbc:h2:mem:workspace-results-tests;MODE=PostgreSQL;DB_CLOSE_DELAY=-1}","spring.datasource.username=${TEST_DATABASE_USERNAME:sa}","spring.datasource.password=${TEST_DATABASE_PASSWORD:}"})
@AutoConfigureMockMvc @ActiveProfiles("test") @WithMockUser(username="results-admin",roles="ADMIN") @Transactional
class WorkspaceResultsIntegrationTest {
    static final String ACTOR="results-admin";
    @Autowired WorkspaceResultsService results;
    @Autowired DraftSurveyService drafts;
    @Autowired SurveyPublicationService publications;
    @Autowired SurveyResponseRepository responses;
    @Autowired SurveyValidator validator;
    @Autowired GenericPreparationService preparation;
    @Autowired GenericAnalysisService analyses;
    @Autowired GenericCrossService crosses;
    @Autowired WranglingService wrangling;
    @Autowired ReportService reports;
    @Autowired SurveyManagementService management;
    @Autowired SurveyDeletionService deletion;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired bo.edu.umss.mercado.security.AdministratorService administrators;
    @Autowired TextDictionaryService dictionaries;
    @org.springframework.test.context.bean.override.mockito.MockitoBean WikidataTerms wikidataRemote;
    @Autowired ReportPresentationTemplates presentations;
    @Test void univariateConsultationReusesTheFrozenCutAndCarriesItsPresentationIntoTheReport() throws Exception {
        String version=publish();
        response(version,"SI",2);
        response(version,"NO_SABE",5);
        var session=new MockHttpSession();
        var data=load(version,session,false);
        String frame=data.get("frameId").toString();
        var cut=new ReportCrossCuts.Cut("original",List.of("SI"),List.of());
        var question=new ReportCustomization.Question("q1",true,"Título del corte","Comentario de prueba",List.of("table"),false,cut);
        String endpoint=path(version)+"/consulta/univariado";
        mvc.perform(post(endpoint).param("frameId",frame).session(session).contentType("application/json")
                .content(CanonicalJson.json(question))).andExpect(status().isForbidden());
        mvc.perform(post(endpoint).param("frameId",frame).session(session).with(csrf()).contentType("application/json")
                .content(CanonicalJson.json(question))).andExpect(status().isOk())
                .andExpect(jsonPath("$.variable.answered").value(1))
                .andExpect(jsonPath("$.html").value(containsString("Fuera del corte: 1")));
        var exported=json(mvc.perform(post(path(version)+"/reporte-total").session(session).with(csrf())
                .header("Accept","application/json").param("version",publications.get(version).code()).param("frameId",frame)
                .param("representations",CanonicalJson.json(Map.of("q1",question))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        mvc.perform(get(exported.get("url").toString()).session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Comentario de prueba")));
    }
    @Test void questionAnswersShowOnlyTheSubmissionsInsideTheUnivariateCut() throws Exception {
        String version=publish(),yes=response(version,"SI",2),unknown=response(version,"NO_SABE",5);
        var session=new MockHttpSession();
        String frame=load(version,session,false).get("frameId").toString(),view=path(version)+"?origen=TODOS";
        var category=new ReportCrossCuts.Cut("original",List.of("SI"),List.of());
        var range=new ReportCrossCuts.Cut("original",List.of(),List.of(new ReportCrossCuts.Range("3","5")));
        mvc.perform(get(path(version)+"/pregunta").session(session).param("frameId",frame).param("questionId","q1")
                .param("cut",CanonicalJson.json(category)).param("back",view)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Corte aplicado: <strong>Sí</strong>")))
                .andExpect(content().string(containsString("/admin/respuestas/"+yes)))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("/admin/respuestas/"+unknown))))
                .andExpect(content().string(containsString("href=\""+view+"#question=q1\"")));
        mvc.perform(get(path(version)+"/pregunta").session(session).param("frameId",frame).param("questionId","duracion")
                .param("cut",CanonicalJson.json(range)).param("back","https://ejemplo.test/")).andExpect(status().isOk())
                .andExpect(content().string(containsString("/admin/respuestas/"+unknown)))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("/admin/respuestas/"+yes))))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("ejemplo.test"))));
        mvc.perform(get(path(version)+"/pregunta").session(session).param("frameId",frame).param("questionId","q1"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("/admin/respuestas/"+yes)))
                .andExpect(content().string(containsString("/admin/respuestas/"+unknown)))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("Corte aplicado"))));
        for(String invalid:List.of("{","null","{\"source\":\"otra\",\"values\":[\"SI\"]}","{\"source\":\"original\",\"values\":[\"INEXISTENTE\"]}"))
            mvc.perform(get(path(version)+"/pregunta").session(session).param("frameId",frame).param("questionId","q1").param("cut",invalid))
                    .andExpect(status().isBadRequest());
        mvc.perform(get(path(version)+"/pregunta").session(session).param("frameId",frame).param("questionId","contacto")
                .param("cut",CanonicalJson.json(category))).andExpect(status().isBadRequest());
    }
    @Test void temporaryConsultationCanSaveItsRecipeAndApplyToAnotherCompatibleSurvey() throws Exception {
        String first=publish(),second=publish();
        response(first,"SI",2);response(first,"SI",5);response(second,"NO_SABE",90);
        var session=new MockHttpSession();
        String frame=load(first,session,false).get("frameId").toString(),endpoint=path(first)+"/consulta";
        mvc.perform(get(endpoint).param("frameId",frame).param("type","tabulation").session(session))
                .andExpect(status().isOk()).andExpect(view().name("results-consultation"))
                .andExpect(content().string(containsString("Elegir encuesta y corte")));
        var query=new ResultConsultations.Query("tabulation","Duración por grupo",List.of("q1","duracion"),
                Map.of("duracion",new ReportCrossCuts.Cut("original",List.of(),List.of(new ReportCrossCuts.Range("2","5")))),"duracion",
                new ResultConsultations.Presentation("Comentario tabular",null,null,null,false,true));
        String body=CanonicalJson.json(Map.of("frameId",frame,"query",query));
        mvc.perform(post(endpoint+"/preview").session(session).contentType("application/json").content(body)).andExpect(status().isForbidden());
        var before=jdbc.queryForObject("SELECT COUNT(*) FROM survey_preparation_run",Long.class);
        var preview=json(mvc.perform(post(endpoint+"/preview").session(session).with(csrf()).contentType("application/json").content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.result.mean").value(3.5))
                .andExpect(jsonPath("$.points.points[*].value").value(org.hamcrest.Matchers.contains(2.0,5.0)))
                .andExpect(jsonPath("$.points.means[0][?(@.n == 2)].mean").value(3.5)).andExpect(jsonPath("$.result.points").doesNotExist())
                .andExpect(jsonPath("$.relation").doesNotExist())
                .andExpect(jsonPath("$.letters[*].letter").value(org.hamcrest.Matchers.contains("X","Y")))
                .andExpect(jsonPath("$.letters[1].role").value("columnas y promedio")).andReturn().getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        // Relacionamiento pide las pruebas aparte: con una cantidad compara los grupos y no arma el cubo.
        var amounts=new ResultConsultations.Query("tabulation","Duración por grupo",List.of("q1","duracion"),null,null,null);
        mvc.perform(post(endpoint+"/preview").session(session).with(csrf()).contentType("application/json")
                .content(CanonicalJson.json(Map.of("frameId",frame,"query",amounts,"relation",true))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.relation.available").value(true)).andExpect(jsonPath("$.relation.cube").doesNotExist())
                .andExpect(jsonPath("$.relation.magnitude.status").exists()).andExpect(jsonPath("$.points").doesNotExist());
        var recipe=json(mvc.perform(post(endpoint+"/save").session(session).with(csrf()).contentType("application/json")
                .content(CanonicalJson.json(Map.of("frameId",frame,"query",query,"name","Mi configuración"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        String recipeId=((Map<?,?>)((List<?>)recipe.get("saved")).getFirst()).get("id").toString();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_preparation_run",Long.class)).isEqualTo(before);
        mvc.perform(get(endpoint+"/compatibles").session(session).param("frameId",frame).param("recipeId",recipeId))
                .andExpect(status().isOk()).andExpect(content().string(containsString(slug(second))));
        var applied=json(mvc.perform(post(endpoint+"/aplicar").session(session).with(csrf()).contentType("application/json")
                .content(CanonicalJson.json(Map.of("frameId",frame,"recipeId",recipeId,"survey",slug(second),"target","version:"+second))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        String secondFrame=((Map<?,?>)applied.get("frame")).get("id").toString();
        assertThat((Map<String,Object>)((Map<?,?>)applied.get("query")).get("presentation")).containsEntry("nonzero",false);
        mvc.perform(post(path(second)+"/consulta/preview").session(session).with(csrf()).contentType("application/json")
                .content(CanonicalJson.json(Map.of("frameId",secondFrame,"query",applied.get("query")))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.result.eligible_submissions").value(0));
        var destinations=json(mvc.perform(get(endpoint+"/analisis").param("frameId",frame).session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.analyses").isEmpty()).andReturn().getResponse().getContentAsString());
        String analysis=destinations.get("newAnalysisId").toString();
        String newBody=CanonicalJson.json(Map.of("frameId",frame,"query",query,"expectedHash",preview.get("hash"),"destination","new","newAnalysisId",analysis));
        for(int retry=0;retry<2;retry++)
            mvc.perform(post(endpoint+"/adjuntar").session(session).with(csrf()).contentType("application/json").content(newBody))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.url").value("/admin/reportes/nuevo?analysisId="+analysis+"#tabulaciones"));
        mvc.perform(get("/admin/reportes/nuevo").param("analysisId",analysis))
                .andExpect(status().isOk()).andExpect(content().string(containsString("analysisAttachments")));
        var comparison=new ResultConsultations.Query("cross","Mis dos categorías",List.of("q1","q2"),null,null,
                new ResultConsultations.Presentation("<strong>Comentario del cruce</strong>",List.of("table","grouped","stacked"),true,false,true,true));
        mvc.perform(get(endpoint+"/aplicabilidad").session(session).param("frameId",frame).param("row","q1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.choices[?(@.id == 'q2')]").isNotEmpty());
        var compared=json(mvc.perform(post(endpoint+"/preview").session(session).with(csrf()).contentType("application/json")
                .content(CanonicalJson.json(Map.of("frameId",frame,"query",comparison))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.result.table.n").value(2))
                .andExpect(jsonPath("$.result.table.independence_assumed").value(true))
                .andExpect(jsonPath("$.html").value(containsString("data-representation=\"grouped\"")))
                .andExpect(jsonPath("$.html").value(containsString("&lt;strong&gt;Comentario del cruce&lt;/strong&gt;")))
                .andReturn().getResponse().getContentAsString());
        String crossBody=CanonicalJson.json(Map.of("frameId",frame,"query",comparison,"expectedHash",compared.get("hash"),"destination",analysis));
        for(int retry=0;retry<2;retry++)
            mvc.perform(post(endpoint+"/adjuntar").session(session).with(csrf()).contentType("application/json").content(crossBody)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_general_cross WHERE preparation_id=?",Long.class,frame)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM analysis_consultation WHERE analysis_id=?",Long.class,analysis)).isEqualTo(2L);
        var defaults=ReportCustomization.defaults(analyses.get(analysis),List.of());
        String crossId=jdbc.queryForObject("SELECT cross_id FROM analysis_consultation WHERE analysis_id=? AND cross_id IS NOT NULL",String.class,analysis);
        var attachedCross=new ReportCustomization.Cross(crossId,comparison.title(),comparison.presentation().comment(),
                comparison.presentation().representations(),true,false);
        var attachedTabulation=new ReportCustomization.Advanced("tabulation",query.questions(),query.title(),
                query.presentation().comment(),true,query.cuts(),query.mean(),false,true);
        var combined=new ReportCustomization.Configuration(analysis,defaults.title(),"",true,true,true,"",defaults.questions(),
                List.of(crossId),List.of(attachedCross),List.of(attachedTabulation),false,false);
        mvc.perform(post("/admin/reportes/personalizar/vista-previa").with(csrf()).contentType("application/json")
                .content(CanonicalJson.json(combined)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.display_crosses[0].result.table.independence_assumed").value(true))
                .andExpect(jsonPath("$.content.advanced_charts[0].group_cells").value(true));
        var original=new ReportCustomization.Configuration(analysis,"Reporte de referencia","Introducción conservada",true,true,true,"",defaults.questions(),List.of());
        String existing=reports.generateCustomized(original,CanonicalJson.hash(reports.preview(original,ACTOR)),ACTOR);
        String preserved=CanonicalJson.hash(reports.get(existing));
        String refreshed=load(first,session,true).get("frameId").toString();
        mvc.perform(get(endpoint+"/analisis").param("frameId",refreshed).session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.analyses[0].id").value(analysis));
        mvc.perform(get("/admin/reportes/nuevo").param("analysisId",analysis).session(new MockHttpSession())).andExpect(status().isOk())
                .andExpect(content().string(containsString("Duración por grupo")))
                .andExpect(content().string(containsString("Mis dos categorías")))
                .andExpect(content().string(containsString("Comentario tabular")))
                .andExpect(content().string(containsString("stacked")));
        assertThat(CanonicalJson.hash(reports.get(existing))).isEqualTo(preserved);
        response(first,"SI",10);
        String changed=load(first,session,true).get("frameId").toString();
        mvc.perform(get(endpoint+"/analisis").param("frameId",changed).session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.analyses").isEmpty());
        var attached=json(mvc.perform(get(endpoint+"/adjuntas").param("frameId",frame).param("analysisId",analysis).session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.queries.length()").value(2)).andReturn().getResponse().getContentAsString());
        String attachment=((Map<?,?>)((List<?>)attached.get("queries")).getFirst()).get("id").toString();
        mvc.perform(post(endpoint+"/adjuntas").param("frameId",frame).param("analysisId",analysis).session(session).with(csrf())
                .contentType("application/json").content(CanonicalJson.json(List.of(attachment))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.queries.length()").value(1));
        assertThat(CanonicalJson.hash(reports.get(existing))).isEqualTo(preserved);
    }
    @Test @SuppressWarnings("unchecked") void associationMapUsesTheSameValueAsEachCrossAndOnlySingleAnswerQuestions() throws Exception{
        String version=drafts.create("Mapa ficticio","Datos sintéticos",ACTOR);
        drafts.section(version,0,null,"Datos",ACTOR);
        String section=drafts.get(version).sections().getFirst().id();
        var yesNo=List.of(new Question.Option("SI","Sí"),new Question.Option("NO","No"));
        var questions=List.of(new Question("a","Datos","Pregunta A","radio",false,yesNo,null,null,0,1,"",null,null),
                new Question("b","Datos","Pregunta B","select",false,yesNo,null,null,0,1,"",null,null),
                new Question("c","Datos","Pregunta\nC","radio",false,yesNo,null,null,0,1,"",null,null),
                new Question("fija","Datos","Pregunta fija","radio",false,yesNo,null,null,0,1,"",null,null),
                new Question("varias","Datos","Varias respuestas","checkbox",false,yesNo,null,null,0,2,"",null,null),
                new Question("edad","Datos","Edad","number",false,List.of(),null,null,0,1,"",0,100));
        for(int i=0;i<questions.size();i++)drafts.question(version,i+1,section,questions.get(i),true,ACTOR);
        publications.publish(version,questions.size()+1,ACTOR);
        String first="";
        for(int i=0;i<60;i++){
            var values=new LinkedMultiValueMap<String,String>();
            values.set("consent","SI");values.set("fija","SI");values.set("edad",String.valueOf(20+i));
            values.set("a",i%2==0?"SI":"NO");
            values.set("b",i%2==0^i>=54?"SI":"NO");
            if(i<8)values.set("c",i%2==0?"SI":"NO");
            first=responses.savePublished(version,UUID.randomUUID().toString(),validator.validate(publications.get(version).content().definition(),values));
        }
        var session=new MockHttpSession();
        String frame=load(version,session,false).get("frameId").toString(),endpoint=path(version)+"/consulta";
        mvc.perform(get(endpoint+"/asociaciones").session(session).param("frameId",frame).with(user("viewer").roles("USER"))).andExpect(status().isForbidden());
        var map=json(mvc.perform(get(endpoint+"/asociaciones").session(session).param("frameId",frame)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control",containsString("no-store")))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat((List<Map<String,Object>>)map.get("questions")).extracting(q->q.get("id")).containsExactly("a","b","c","fija");
        assertThat((List<Map<String,Object>>)map.get("questions")).extracting(q->q.get("label")).contains("Pregunta C");
        var pairs=(List<Map<String,Object>>)map.get("pairs");
        assertThat(pairs).hasSize(6);
        assertThat(pairs.getFirst()).containsEntry("row","a").containsEntry("column","b").containsEntry("n",60).containsEntry("reliable",true);
        assertThat((Double)pairs.getFirst().get("v")).isCloseTo(.8,org.assertj.core.data.Offset.offset(1e-9));
        // Con ocho envíos la relación parece perfecta, pero va después de la que es más difícil de atribuir a la casualidad.
        assertThat((Double)pairs.getFirst().get("p")).isLessThan(.001);
        assertThat((Double)pairs.get(1).get("p")).isBetween(.01,.05);
        assertThat(pairs.get(1)).containsEntry("v",1.).containsEntry("n",8).containsEntry("reliable",false).containsEntry("note","Poco fiable: pocos datos");
        assertThat(pairs.subList(3,6)).allSatisfy(pair->assertThat(pair).containsEntry("column","fija").containsEntry("v",null)
                .containsEntry("note","Sin calcular: todos eligieron lo mismo en una de ellas"));
        for(var pair:pairs){
            var query=new ResultConsultations.Query("cross","Par",List.of(pair.get("row").toString(),pair.get("column").toString()),null,null,
                    new ResultConsultations.Presentation("",List.of("table"),true,true,true,true));
            var cross=json(mvc.perform(post(endpoint+"/preview").session(session).with(csrf()).contentType("application/json")
                    .content(CanonicalJson.json(Map.of("frameId",frame,"query",query)))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
            var table=(Map<String,Object>)((Map<String,Object>)cross.get("result")).get("table");
            assertThat(table.get("cramers_v")).isEqualTo(pair.get("v"));
            if(pair.get("v")==null)assertThat((Map<String,Object>)cross.get("curve")).isEmpty();
            else assertThat((Map<String,Object>)cross.get("curve")).containsEntry("statistic",table.get("chi_square")).containsEntry("df",table.get("df"));
            // El barajado usa el mismo χ² del cruce y va aparte: no entra en el resultado ni en su huella.
            var shuffle=(Map<String,Object>)cross.get("shuffle");
            assertThat(table).doesNotContainKey("shuffle");
            if(pair.get("v")==null)assertThat(shuffle).containsEntry("status","SIN_VARIACION");
            else{
                assertThat(shuffle).containsEntry("shuffles",10_000).containsEntry("n",pair.get("n"));
                assertThat((Double)shuffle.get("statistic")).isCloseTo((Double)table.get("chi_square"),org.assertj.core.data.Offset.offset(1e-9));
                assertThat((Double)shuffle.get("p")).isCloseTo((Double)pair.get("p"),org.assertj.core.data.Offset.offset(.02));
            }
        }
        assertThat((List<Map<String,Object>>)map.get("strongest")).isEqualTo(pairs.subList(0,3));
        // El Word del reporte repite la lista desde su conjunto congelado.
        var snapshot=results.load(publications.get(version).slug(),List.of(version),"","",ACTOR);String analysis=results.materialize(snapshot,ACTOR);
        var config=ReportCustomization.defaults(analyses.get(analysis),List.of());
        String report=reports.generateCustomized(config,CanonicalJson.hash(reports.preview(config,ACTOR)),ACTOR);
        byte[] word=mvc.perform(get("/admin/reportes/"+report+"/reporte.docx")).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        String document="";
        try(var zip=new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(word))){
            for(java.util.zip.ZipEntry entry;(entry=zip.getNextEntry())!=null;)if(entry.getName().equals("word/document.xml"))document=new String(zip.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
        }
        assertThat(document).contains("Relaciones más fuertes entre preguntas","Se compararon 4 preguntas de una sola respuesta, 6 pares. Pares con datos suficientes (todas las frecuencias esperadas son 5 o más): 1.","Poco fiable: pocos datos");
        wrangling.classify(first,"REAL","Origen ficticio revisado",ACTOR);
        String mixed=load(version,session,true).get("frameId").toString();
        mvc.perform(get(endpoint+"/asociaciones").session(session).param("frameId",mixed)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("un solo origen")));
    }
    @Test void workspaceScatterUsesTwoFrozenNumericAxes() throws Exception{
        String version=drafts.create("Dispersión ficticia","Datos sintéticos",ACTOR);
        drafts.section(version,0,null,"Datos",ACTOR);
        String section=drafts.get(version).sections().getFirst().id();
        drafts.question(version,1,section,new Question("eje_x","Datos","Eje X","number",false,List.of(),null,null,0,1,"",0,100),true,ACTOR);
        drafts.question(version,2,section,new Question("eje_y","Datos","Eje Y","number",false,List.of(),null,null,0,1,"",0,100),true,ACTOR);
        publications.publish(version,3,ACTOR);
        preparation.configure(version,0,List.of(new GenericPreparationService.Field("eje_x","MAGNITUD_ENTERA","meses"),
                new GenericPreparationService.Field("eje_y","MAGNITUD_ENTERA","años")),ACTOR);
        var values=new LinkedMultiValueMap<String,String>();
        values.set("consent","SI");values.set("eje_x","12");values.set("eje_y","2");
        responses.savePublished(version,UUID.randomUUID().toString(),validator.validate(publications.get(version).content().definition(),values));
        var session=new MockHttpSession();
        String frame=load(version,session,false).get("frameId").toString();
        var query=new ResultConsultations.Query("scatter","Dispersión",List.of("eje_x","eje_y"),null,null);
        mvc.perform(post(path(version)+"/consulta/preview").session(session).with(csrf()).contentType("application/json")
                .content(CanonicalJson.json(Map.of("frameId",frame,"query",query))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.result.n").value(1))
                .andExpect(jsonPath("$.result.points[0][0]").value(12.0))
                .andExpect(jsonPath("$.result.points[0][1]").value(2.0));
    }
    @Test @SuppressWarnings("unchecked") void extractedProfessionalYearsAreAvailableAfterRefreshingTabulationAndRemainFrozen()throws Exception{
        String v=drafts.create("Trayectoria ficticia","Datos sintéticos",ACTOR);drafts.section(v,0,null,"Datos",ACTOR);String section=drafts.get(v).sections().getFirst().id();
        drafts.question(v,1,section,new Question("sector","Datos","Sector ficticio","radio",false,List.of(new Question.Option("A","A"),new Question.Option("B","B")),null,null,0,1,"",null,null),true,ACTOR);
        String label="¿CUÁNTOS SON LOS AÑOS DE VIDA PROFESIONAL QUE LLEVA HASTA LA FECHA?";
        drafts.question(v,2,section,new Question("vida_profesional","Datos",label,"text",false,List.of(),null,null,0,1,"",null,null),true,ACTOR);publications.publish(v,3,ACTOR);
        for(String text:List.of("1 año","18 meses","pendiente de revisión")){var values=new LinkedMultiValueMap<String,String>();values.set("consent","SI");values.set("sector","A");values.set("vida_profesional",text);responses.savePublished(v,UUID.randomUUID().toString(),validator.validate(publications.get(v).content().definition(),values));}
        var frame=results.load(slug(v),List.of(v),"","",ACTOR);String analysis=results.materialize(frame,ACTOR);var defaults=ReportCustomization.defaults(analyses.get(analysis),List.of());
        var initial=reports.advancedData(analysis,true);var initialSource=(Map<String,Object>)initial.get("tabulationSource");
        assertThat((List<Map<String,Object>>)initialSource.get("dictionary")).noneMatch(f->f.get("id").equals("vida_profesional"));
        dictionaries.saveNumeric(frame.logical(),"vida_profesional",0,true,"años","1=1 año\n1.5=18 meses",ACTOR);
        mvc.perform(get("/admin/diccionario/editor").param("analysisId",analysis).param("questionId","vida_profesional"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Frame-Options","SAMEORIGIN"))
                .andExpect(header().string("Content-Security-Policy",containsString("frame-ancestors 'self'")))
                .andExpect(content().string(containsString("data-embedded-dictionary=\"true\"")))
                .andExpect(content().string(containsString("data-save-dictionary")))
                .andExpect(content().string(containsString("data-conversion-save")));
        mvc.perform(get("/admin/diccionario/editor").param("analysisId",analysis).param("questionId","vida_profesional")
                .with(user("viewer").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/diccionario").param("analysisId",analysis).param("questionId","vida_profesional"))
                .andExpect(status().isOk()).andExpect(header().string("X-Frame-Options","DENY"))
                .andExpect(header().string("Content-Security-Policy",containsString("frame-ancestors 'none'")));
        mvc.perform(post("/admin/diccionario/numerico/guardar").param("analysisId",analysis).param("questionId","vida_profesional"))
                .andExpect(status().isForbidden());
        var prepared=json(mvc.perform(post("/admin/reportes/personalizar/preparar").with(csrf()).contentType("application/json").content(CanonicalJson.json(defaults))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        var source=(Map<String,Object>)prepared.get("tabulationSource");var numeric=((List<Map<String,Object>>)source.get("dictionary")).stream().filter(f->f.get("id").equals("vida_profesional")).findFirst().orElseThrow();
        assertThat(numeric).containsEntry("numeric",true).containsEntry("unit","años");assertThat(CanonicalJson.json(source)).doesNotContain("18 meses","pendiente de revisión");
        var local=MultivariableTabulation.calculate(source,List.of("sector","vida_profesional"));assertThat(local).containsEntry("mean",1.25).containsEntry("numeric_n",2).containsEntry("numeric_excluded",1).containsEntry("eligible_submissions",3);
        var config=new ReportCustomization.Configuration(analysis,defaults.title(),"",true,true,true,"",defaults.questions(),List.of(),List.of(),List.of(new ReportCustomization.Advanced("tabulation",List.of("sector","vida_profesional"),"Promedio de vida profesional","",true)),true,true);
        var content=reports.preview(config,ACTOR);var remote=((List<Map<String,Object>>)content.get("advanced_charts")).getFirst();var compared=new LinkedHashMap<>(remote);compared.keySet().retainAll(local.keySet());assertThat(CanonicalJson.hash(compared)).isEqualTo(CanonicalJson.hash(local));
        var dir=java.nio.file.Path.of(".codex-tmp/tabulation-extracted-browser");java.nio.file.Files.createDirectories(dir);java.nio.file.Files.writeString(dir.resolve("package.json"),CanonicalJson.json(prepared));
        java.nio.file.Files.writeString(dir.resolve("editor.html"),mvc.perform(get("/admin/reportes/nuevo").param("analysisId",analysis)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        String preview=mvc.perform(post("/admin/reportes/personalizar/vista-previa").with(csrf()).contentType("application/json").content(CanonicalJson.json(config))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        java.nio.file.Files.writeString(dir.resolve("preview.json"),preview);java.nio.file.Files.writeString(dir.resolve("tabulation-preview.json"),preview);
        String report=reports.generateCustomized(config,CanonicalJson.hash(content),ACTOR),frozen=CanonicalJson.json(reports.get(report));
        String cutEndpoint="/admin/reportes/personalizar/cruces";
        mvc.perform(get(cutEndpoint+"/cortes").param("analysisId",analysis).param("question","vida_profesional")
                .with(user("viewer").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get(cutEndpoint+"/cortes").param("analysisId",analysis).param("question","vida_profesional"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sources[?(@.id == 'numeric')].maximum").value("1.5"));
        var overlap = new ReportCrossCuts.Cut("numeric", List.of(), List.of(new ReportCrossCuts.Range("1","1.3"),new ReportCrossCuts.Range("1.25","1.5")));
        var invalid = new ReportCrossComposer.Pair(analysis,"sector","vida_profesional",List.of("table"),true,true,null,overlap);
        mvc.perform(post(cutEndpoint+"/vista-previa").with(csrf()).contentType("application/json").content(CanonicalJson.json(invalid)))
                .andExpect(status().isBadRequest());
        var ranges = new ReportCrossCuts.Cut("numeric", List.of(), List.of(new ReportCrossCuts.Range("1.5","1.5"),new ReportCrossCuts.Range("1","1.5")));
        var rangePair = new ReportCrossComposer.Pair(analysis,"sector","vida_profesional",List.of("table"),true,true,null,ranges);
        mvc.perform(post(cutEndpoint+"/vista-previa").with(csrf()).contentType("application/json").content(CanonicalJson.json(rangePair)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cross.result.unique_submissions").value(2))
                .andExpect(jsonPath("$.cross.result.table.observed[0][0]").value(1))
                .andExpect(jsonPath("$.cross.result.table.observed[0][1]").value(1))
                .andExpect(jsonPath("$.cross.result.column_options[1].label").value("≥ 1 y < 1.5 años"));
        var cut = new ReportCrossCuts.Cut("numeric", List.of("1.50","1.25"), List.of());
        var univariateQuestions = config.questions().stream().map(q -> q.id().equals("vida_profesional")
                ? new ReportCustomization.Question(q.id(), true, q.title(), q.comment(),
                        List.of("table","bars","histogram","polygon","ogive","box"), false, cut)
                : q).toList();
        var univariate = new ReportCustomization.Configuration(analysis,config.title(),"",true,true,true,"",univariateQuestions,List.of());
        mvc.perform(post("/admin/reportes/personalizar/vista-previa").with(csrf()).contentType("application/json")
                        .content(CanonicalJson.json(univariate)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.catalog.display_result.variables[?(@.question_id == 'vida_profesional')].answered").value(1))
                .andExpect(jsonPath("$.catalog.display_result.variables[?(@.question_id == 'vida_profesional')].distribution[0].respondent_percent").value(100.0))
                .andExpect(jsonPath("$.catalog.display_result.variables[?(@.question_id == 'vida_profesional')].univariate.n").value(1))
                .andExpect(jsonPath("$.catalog.display_result.variables[?(@.question_id == 'vida_profesional')].advanced.histogram.bins[0].lower").value(1.5))
                .andExpect(jsonPath("$.html").value(containsString("Corte aplicado")))
                .andExpect(jsonPath("$.html").value(containsString("data-representation=\"histogram\"")))
                .andExpect(jsonPath("$.html").value(containsString("data-representation=\"polygon\"")))
                .andExpect(jsonPath("$.html").value(containsString("data-representation=\"ogive\"")))
                .andExpect(jsonPath("$.html").value(containsString("La caja requiere al menos dos envíos")))
                .andExpect(jsonPath("$.html").value(containsString("data-representation=\"bars\"")));
        var univariateContent = reports.preview(univariate, ACTOR);
        var univariateId = reports.generateCustomized(univariate, CanonicalJson.hash(univariateContent), ACTOR);
        assertThat(CanonicalJson.hash(reports.get(univariateId).get("content"))).isEqualTo(CanonicalJson.hash(univariateContent));
        var customizedTab = new ReportCustomization.Advanced("tabulation",List.of("sector","vida_profesional"),
                "Experiencia agrupada","",true,Map.of("vida_profesional",cut),"vida_profesional");
        String tabEndpoint="/admin/reportes/personalizar/tabulaciones/vista-previa";
        mvc.perform(post(tabEndpoint).param("analysisId",analysis).contentType("application/json").content(CanonicalJson.json(customizedTab)))
                .andExpect(status().isForbidden());
        mvc.perform(post(tabEndpoint).param("analysisId",analysis).with(csrf()).contentType("application/json").content(CanonicalJson.json(customizedTab)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.dimensions.length()").value(2))
                .andExpect(jsonPath("$.eligible_submissions").value(1)).andExpect(jsonPath("$.numeric_n").value(1))
                .andExpect(jsonPath("$.mean").value(1.5)).andExpect(jsonPath("$.cells[1].frequency").value(0));
        var customizedConfig=new ReportCustomization.Configuration(analysis,defaults.title(),"",true,true,true,"",
                defaults.questions(),List.of(),List.of(),List.of(customizedTab),true,true);
        var customizedContent=reports.preview(customizedConfig,ACTOR);
        String customizedReport=reports.generateCustomized(customizedConfig,CanonicalJson.hash(customizedContent),ACTOR);
        String frozenCustomized=CanonicalJson.json(reports.get(customizedReport));
        var pair = new ReportCrossComposer.Pair(analysis,"sector","vida_profesional",List.of("table"),true,true,null,cut);
        var cutPreview = json(mvc.perform(post(cutEndpoint+"/vista-previa").with(csrf()).contentType("application/json").content(CanonicalJson.json(pair)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cross.result.unique_submissions").value(1))
                .andExpect(jsonPath("$.cross.result.outside_cut").value(1)).andExpect(jsonPath("$.cross.result.table.observed[0][1]").value(0))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        var saved = json(mvc.perform(post(cutEndpoint).with(csrf()).contentType("application/json")
                .content(CanonicalJson.json(new ReportCrossComposer.Save(pair,cutPreview.get("hash").toString()))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        String crossId = saved.get("id").toString(), frozenCross = CanonicalJson.json(crosses.get(crossId));
        dictionaries.saveNumeric(frame.logical(),"vida_profesional",1,true,"años","1=1 año\n1.5=18 meses\n2=2 años",ACTOR);assertThat(CanonicalJson.json(reports.get(report))).isEqualTo(frozen);
        assertThat(CanonicalJson.json(crosses.get(crossId))).isEqualTo(frozenCross);
        assertThat(CanonicalJson.json(reports.get(customizedReport))).isEqualTo(frozenCustomized);
        mvc.perform(get("/admin/cruces-generales/"+crossId)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Fuera de los cortes")));
    }

    @Test void extractedTermsCountUniqueSubmissionsAndNeverEnableChiSquare() throws Exception {
        String v = drafts.create("Herramientas ficticias", "Prueba", ACTOR);
        drafts.section(v,0,null,"Datos",ACTOR);
        String section = drafts.get(v).sections().getFirst().id();
        drafts.question(v,1,section,new Question("sector","Datos","Sector","radio",false,
                List.of(new Question.Option("A","A"),new Question.Option("B","B")),null,null,0,1,"",null,null),true,ACTOR);
        drafts.question(v,2,section,new Question("tools","Datos","Herramientas utilizadas","text",false,
                List.of(),null,null,0,1,"",null,null),true,ACTOR);
        publications.publish(v,3,ACTOR);
        for (var input : List.of(List.of("A","Java y Python"), List.of("B","Java"), List.of("B","Ruby"))) {
            var values = new LinkedMultiValueMap<String,String>();
            values.set("consent","SI"); values.set("sector",input.getFirst()); values.set("tools",input.getLast());
            responses.savePublished(v,UUID.randomUUID().toString(),validator.validate(publications.get(v).content().definition(),values));
        }
        var frame = results.load(slug(v),List.of(v),"","",ACTOR);
        dictionaries.saveScoped(frame.logical(),"tools","PRIVATE",0,0,"java=java\npython=python",ACTOR);
        String analysis = results.materialize(frame,ACTOR);
        var cut = new ReportCrossCuts.Cut("terms",List.of("java","python"),List.of());
        var defaultTerms = new ReportCustomization.Advanced("tabulation",List.of("sector","tools"),"Herramientas","",true,
                Map.of("tools",new ReportCrossCuts.Cut("terms",null,null)),null);
        mvc.perform(post("/admin/reportes/personalizar/tabulaciones/vista-previa").param("analysisId",analysis).with(csrf())
                .contentType("application/json").content(CanonicalJson.json(defaultTerms)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.dimensions[1].options.length()").value(2))
                .andExpect(jsonPath("$.eligible_submissions").value(2)).andExpect(jsonPath("$.assignments").value(3));
        var pair = new ReportCrossComposer.Pair(analysis,"sector","tools",List.of("table"),true,true,null,cut);
        String endpoint = "/admin/reportes/personalizar/cruces";
        mvc.perform(post(endpoint+"/vista-previa").with(csrf()).contentType("application/json").content(CanonicalJson.json(pair)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cross.result.unique_submissions").value(2))
                .andExpect(jsonPath("$.cross.result.outside_cut").value(1)).andExpect(jsonPath("$.cross.result.table.n").value(3))
                .andExpect(jsonPath("$.cross.result.table.status").value("SELECCION_MULTIPLE"))
                .andExpect(jsonPath("$.cross.result.table.p").doesNotExist())
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("Java y Python"))));
        var raw = new ReportCrossCuts.Cut("original-text",List.of("1"),List.of());
        var rawPair = new ReportCrossComposer.Pair(analysis,"sector","tools",List.of("table"),false,false,null,raw);
        mvc.perform(post(endpoint+"/vista-previa").with(csrf()).contentType("application/json").content(CanonicalJson.json(rawPair)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cross.result.column_options[0].label").value("Respuesta original 1"))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("Java y Python"))));
    }
    @Test @SuppressWarnings("unchecked") void multivariableTabulationIsPreparedVerifiedFrozenAndExported()throws Exception{
        String v=publish();response(v,"SI",2);response(v,"NO_SABE",8);
        String analysis=results.materialize(results.load(slug(v),List.of(v),"","",ACTOR),ACTOR);
        var defaults=ReportCustomization.defaults(analyses.get(analysis),List.of());
        var settings=List.of(new ReportCustomization.Advanced("tabulation",List.of("q1","q2","duracion"),"Tabulación sintética <segura>","Comentario <sin HTML>",true));
        var config=new ReportCustomization.Configuration(analysis,defaults.title(),"",true,true,true,"",defaults.questions(),List.of(),List.of(),settings,true,true);
        String body=CanonicalJson.json(config),endpoint="/admin/reportes/personalizar/preparar";
        var prepared=json(mvc.perform(post(endpoint).with(csrf()).contentType("application/json").content(body)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        var source=(Map<String,Object>)prepared.get("tabulationSource");var sourceBody=new LinkedHashMap<>(source);sourceBody.remove("hash");assertThat(source.get("hash")).isEqualTo(CanonicalJson.hash(sourceBody));
        assertThat(source.get("sourceHash")).isEqualTo(analyses.get(analysis).get("source_hash"));assertThat(CanonicalJson.json(source)).doesNotContain("contacto-privado@example.test","submission_id","results-admin");
        var local=MultivariableTabulation.calculate(source,List.of("q1","q2","duracion"));assertThat(local).containsEntry("mean",5.0).containsEntry("numeric_n",2);
        var preview=json(mvc.perform(post("/admin/reportes/personalizar/vista-previa").with(csrf()).contentType("application/json").content(body)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(preview.get("html").toString()).contains("Tabulación sintética &lt;segura&gt;","Comentario &lt;sin HTML&gt;","Frecuencia de envíos","Base numérica","Frecuencia observada","data-tabulation-metric=\"mean\"");
        var content=(Map<String,Object>)preview.get("content");var remote=((List<Map<String,Object>>)content.get("advanced_charts")).getFirst();var compared=new LinkedHashMap<>(remote);compared.keySet().retainAll(local.keySet());assertThat(CanonicalJson.hash(compared)).isEqualTo(CanonicalJson.hash(local));
        assertThatThrownBy(()->reports.generateCustomized(config,"alterada",ACTOR)).isInstanceOf(ResponseStatusException.class);
        String reportId=reports.generateCustomized(config,preview.get("hash").toString(),ACTOR);var report=reports.get(reportId);
        response(v,"SI",50);assertThat(reports.get(reportId)).isEqualTo(report);
        assertThat(ReportExport.rows(report).stream().anyMatch(row->row.stream().anyMatch(value->value.toString().contains("eligible_submissions")))).isTrue();
        try(var zip=new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(ReportWordExport.docx(report)))){String document="";for(java.util.zip.ZipEntry e;(e=zip.getNextEntry())!=null;)if(e.getName().equals("word/document.xml"))document=new String(zip.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);assertThat(document).contains("Tabulación sintética","% envíos válidos","Base numérica","Media general");}
        var invalid=new ReportCustomization.Configuration(analysis,defaults.title(),"",true,true,true,"",defaults.questions(),List.of(),List.of(),List.of(new ReportCustomization.Advanced("tabulation",List.of("q1","contacto"),"Inválido","",true)),true,true);
        mvc.perform(post(endpoint).with(csrf()).contentType("application/json").content(CanonicalJson.json(invalid))).andExpect(status().isBadRequest());
        var dir=java.nio.file.Path.of(".codex-tmp/tabulation-browser");java.nio.file.Files.createDirectories(dir);java.nio.file.Files.writeString(dir.resolve("preview.json"),CanonicalJson.json(preview));
    }
    @Test void aLocallyCalculatedPairCanBeVerifiedAndRegisteredWithoutDuplicates() throws Exception {
        String v=publish();response(v,"SI",2);response(v,"NO_SABE",8);
        String analysis=results.materialize(results.load(slug(v),List.of(v),"","",ACTOR),ACTOR);
        var pair=new ReportCrossComposer.Pair(analysis,"q1","q2",List.of("table","heat"),true,true);
        var verified=json(mvc.perform(post("/admin/reportes/personalizar/cruces/vista-previa").with(csrf()).contentType("application/json").content(CanonicalJson.json(pair))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        var request=new ReportCrossComposer.Save(pair,verified.get("hash").toString());
        String endpoint="/admin/reportes/personalizar/cruces";
        mvc.perform(post(endpoint).with(csrf()).contentType("application/json").content(CanonicalJson.json(new ReportCrossComposer.Save(pair,"altered")))).andExpect(status().isConflict());
        var first=json(mvc.perform(post(endpoint).with(csrf()).contentType("application/json").content(CanonicalJson.json(request))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        var second=json(mvc.perform(post(endpoint).with(csrf()).contentType("application/json").content(CanonicalJson.json(request))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(second.get("id")).isEqualTo(first.get("id"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_general_cross WHERE preparation_id=?",Long.class,first.get("preparation_id"))).isEqualTo(1);
        var config=ReportCustomization.defaults(analyses.get(analysis),List.of(first.get("id").toString()));
        var preview=reports.preview(config,ACTOR);String report=reports.generateCustomized(config,CanonicalJson.hash(preview),ACTOR);assertThat(reports.get(report)).isNotEmpty();
    }
    @Test void preparationRejectsOversizeComparisonTitleAndAcceptsBoundedTitle() throws Exception {
        String v=publish();response(v,"SI",2);response(v,"NO_SABE",8);
        String analysis=results.materialize(results.load(slug(v),List.of(v),"","",ACTOR),ACTOR);
        String preparationId=analyses.get(analysis).get("preparation_id").toString();
        String cross=crosses.create(preparationId,new GenericCrossService.Spec("q1","q2",.05,false,"","",false),ACTOR);
        var defaults=ReportCustomization.defaults(analyses.get(analysis),List.of(cross));
        String longTitle="Pregunta extensa de comparación ".repeat(12);
        var invalid=new ReportCustomization.Configuration(analysis,defaults.title(),"",true,true,true,"",defaults.questions(),List.of(cross),List.of(new ReportCustomization.Cross(cross,longTitle,"",List.of("table","heat"))),List.of(),true,true);
        mvc.perform(post("/admin/reportes/personalizar/preparar").with(csrf()).contentType("application/json").content(CanonicalJson.json(invalid)))
                .andExpect(status().isBadRequest()).andExpect(content().string(containsString("Texto de presentación no válido")));
        var corrected=new ReportCustomization.Configuration(analysis,defaults.title(),"",true,true,true,"",defaults.questions(),List.of(cross),List.of(new ReportCustomization.Cross(cross,longTitle.substring(0,200),"",List.of("table","heat"))),List.of(),true,true);
        mvc.perform(post("/admin/reportes/personalizar/preparar").with(csrf()).contentType("application/json").content(CanonicalJson.json(corrected)))
                .andExpect(status().isOk());
    }
    @Test void localPreparationIsReadOnlyProtectedAndDoesNotDownloadContactOriginals() throws Exception {
        String v=publish();response(v,"SI",2);response(v,"NO_SABE",8);
        String analysis=results.materialize(results.load(slug(v),List.of(v),"","",ACTOR),ACTOR);
        var defaults=ReportCustomization.defaults(analyses.get(analysis),List.of());
        var config=new ReportCustomization.Configuration(defaults.analysisId(),defaults.title(),defaults.introduction(),defaults.context(),defaults.tables(),defaults.charts(),defaults.comment(),defaults.questions(),defaults.crossIds(),List.of(),List.of(),true,true);String body=CanonicalJson.json(config);
        String endpoint="/admin/reportes/personalizar/preparar";
        mvc.perform(post(endpoint).contentType("application/json").content(body)).andExpect(status().isForbidden());
        mvc.perform(post(endpoint).with(user("viewer").roles("USER")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isForbidden());
        long reportCount=jdbc.queryForObject("SELECT COUNT(*) FROM generated_report",Long.class);
        String revision=jdbc.queryForObject("SELECT revision FROM app_change_revision WHERE id=1",String.class);
        var prepared=mvc.perform(post(endpoint).with(csrf()).contentType("application/json").content(body))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        var data=json(prepared);
        assertThat(prepared).doesNotContain("contacto-privado@example.test");
        @SuppressWarnings("unchecked") var source=(Map<String,Object>)data.get("crossSource");
        assertThat(source.get("protocol")).isEqualTo("CRUCES_LOCALES_V1");
        @SuppressWarnings("unchecked") var fields=(List<Map<String,Object>>)source.get("dictionary");
        assertThat(fields.stream().map(q->q.get("id"))).containsExactly("q1","q2");
        assertThat((List<?>)source.get("rows")).hasSize(2);
        String sourceHash=source.remove("hash").toString();assertThat(sourceHash).isEqualTo(CanonicalJson.hash(source));source.put("hash",sourceHash);
        assertThat(CanonicalJson.json(source)).doesNotContain("contacto","response_id","text_content","actor");
        assertThat(data.get("sourceHash")).isEqualTo(CanonicalJson.hash(data.get("content")));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM generated_report",Long.class)).isEqualTo(reportCount);
        assertThat(jdbc.queryForObject("SELECT revision FROM app_change_revision WHERE id=1",String.class)).isEqualTo(revision);
        @SuppressWarnings("unchecked") var settings=(Map<String,Object>)data.get("configuration");
        assertThat(CanonicalJson.json(settings)).contains("pie","bars","histogram").doesNotContain("text-content");
        var dir=java.nio.file.Path.of(".codex-tmp/report-local-browser");java.nio.file.Files.createDirectories(dir);
        java.nio.file.Files.writeString(dir.resolve("package.json"),prepared);
        java.nio.file.Files.writeString(dir.resolve("editor.html"),mvc.perform(get("/admin/reportes/nuevo").param("analysisId",analysis)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.writeString(dir.resolve("preview.json"),mvc.perform(post("/admin/reportes/personalizar/vista-previa").with(csrf()).contentType("application/json").content(body)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        var tabConfig=new ReportCustomization.Configuration(analysis,config.title(),config.introduction(),true,true,true,"",config.questions(),List.of(),List.of(),List.of(new ReportCustomization.Advanced("tabulation",List.of("q2","q1","duracion"),"Tabulación ficticia","",true)),true,true);
        java.nio.file.Files.writeString(dir.resolve("tabulation-preview.json"),mvc.perform(post("/admin/reportes/personalizar/vista-previa").with(csrf()).contentType("application/json").content(CanonicalJson.json(tabConfig))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        var pair=new ReportCrossComposer.Pair(analysis,"q1","q2",List.of("table","heat"),true,true);
        String crossPreview=mvc.perform(post("/admin/reportes/personalizar/cruces/vista-previa").with(csrf()).contentType("application/json").content(CanonicalJson.json(pair))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        java.nio.file.Files.writeString(dir.resolve("cross-preview.json"),crossPreview);
        java.nio.file.Files.writeString(dir.resolve("cross-saved.json"),mvc.perform(post("/admin/reportes/personalizar/cruces").with(csrf()).contentType("application/json").content(CanonicalJson.json(new ReportCrossComposer.Save(pair,json(crossPreview).get("hash").toString())))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }
    @Test void freeNumericContextAndProportionsAreVersionedAndReachBothManagers() throws Exception {
        String v=drafts.create("Pesos ficticios","Prueba",ACTOR);drafts.section(v,0,null,"Datos",ACTOR);String section=drafts.get(v).sections().getFirst().id();drafts.question(v,1,section,new Question("peso","Datos","¿Cuánto pesa el producto?","text",false,List.of(),null,null,0,1,"",null,null),true,ACTOR);publications.publish(v,2,ACTOR);
        var values=new LinkedMultiValueMap<String,String>();values.set("consent","SI");values.set("peso","1500 gramos");responses.savePublished(v,UUID.randomUUID().toString(),validator.validate(publications.get(v).content().definition(),values));
        var session=new MockHttpSession();String token=load(v,session,false).get("frameId").toString(),endpoint=path(v)+"/sugerencias/numerico/";
        var group=json(mvc.perform(post(endpoint+"crear-grupo").with(csrf()).session(session).param("frameId",token).param("questionId","peso").param("groupName","Peso en kilogramos").param("unit","Peso en kilogramos").param("generic","true").param("numericContext","Peso en kilogramos").param("proportions","1 kg = 1000 g")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));String id=group.get("id").toString();
        mvc.perform(post(endpoint+"guardar").with(csrf()).session(session).param("frameId",token).param("questionId","peso").param("sharedId",id).param("sharedRevision","1").param("enabled","true").param("unit","Peso en kilogramos").param("rules","1.5=1500 gramos").param("generic","true").param("numericContext","Peso en kilogramos").param("proportions","1 kg = 1000 g").param("reviewed","true")).andExpect(status().isOk());
        var frame=results.load(slug(v),List.of(v),"","",ACTOR);assertThat(((Map<?,?>)((Map<?,?>)results.questionAnswers(frame,"peso",ACTOR).get("numericVariable")).get("numeric")).get("mean")).isEqualTo(1.5);
        String analysis=results.materialize(frame,ACTOR);var config=ReportCustomization.defaults(analyses.get(analysis),List.of());var preview=reports.preview(config,ACTOR);String report=reports.generateCustomized(config,CanonicalJson.hash(preview),ACTOR),frozen=CanonicalJson.json(reports.get(report));
        mvc.perform(post("/admin/diccionario/numerico/guardar").with(csrf()).param("analysisId",analysis).param("questionId","peso").param("revision","1").param("sharedId",id).param("sharedRevision","2").param("enabled","true").param("unit","Peso en kilogramos").param("rules","1.5=1500 gramos\n2=2000 gramos").param("generic","true").param("numericContext","Peso en kilogramos").param("proportions","1 kg = 1000 g; expresar decimales en kg").param("reviewed","true")).andExpect(status().isOk());
        assertThat(CanonicalJson.json(reports.get(report))).isEqualTo(frozen);assertThat(((Map<?,?>)dictionaries.numericGroup(id).get("definition")).get("proportions")).isEqualTo("1 kg = 1000 g; expresar decimales en kg");
        dictionaries.clearPrivate(frame.logical(),"peso",1,1,2,ACTOR);assertThat(dictionaries.numericEditor(frame.logical(),"peso").get("activeMode")).isEqualTo("NONE");
    }
    @Test void sharedNumericGroupsPropagateByRevisionAndPreserveFrozenReports() throws Exception {
        String v=drafts.create("Tiempos compartidos ficticios","Prueba",ACTOR);drafts.section(v,0,null,"Datos",ACTOR);String section=drafts.get(v).sections().getFirst().id();
        drafts.question(v,1,section,new Question("primera","Datos","Tiempo del primer trabajo","text",false,List.of(),null,null,0,1,"",null,null),true,ACTOR);
        drafts.question(v,2,section,new Question("segunda","Datos","Tiempo del segundo trabajo","text",false,List.of(),null,null,0,1,"",null,null),true,ACTOR);publications.publish(v,3,ACTOR);
        for(var pair:List.of(List.of("18 meses","1"),List.of("24 meses","dos"))){var values=new LinkedMultiValueMap<String,String>();values.set("consent","SI");values.set("primera",pair.get(0));values.set("segunda",pair.get(1));responses.savePublished(v,UUID.randomUUID().toString(),validator.validate(publications.get(v).content().definition(),values));}
        var session=new MockHttpSession();var payload=load(v,session,false);String token=(String)payload.get("frameId"),endpoint=path(v)+"/sugerencias/numerico/";
        mvc.perform(post(endpoint+"crear-grupo").session(session).param("frameId",token).param("questionId","primera").param("groupName","Tiempo en años").param("unit","años")).andExpect(status().isForbidden());
        var group=json(mvc.perform(post(endpoint+"crear-grupo").with(csrf()).session(session).param("frameId",token).param("questionId","primera").param("groupName","Tiempo en años").param("unit","años")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));String id=(String)group.get("id");
        mvc.perform(post(endpoint+"muestras").with(csrf()).session(session).param("frameId",token).param("questionId","primera")).andExpect(status().isOk()).andExpect(content().string(containsString("18 meses")));
        var frame=results.load(slug(v),List.of(v),"","",ACTOR);var logical=frame.logical();String initial="1=1|1 año\n1.5=18 meses";
        dictionaries.saveNumericSelection(logical,"primera",0,true,"años",initial,ACTOR,id,1);
        dictionaries.saveNumericSelection(logical,"segunda",0,true,"años",initial,ACTOR,id,2);
        assertThat(((Map<?,?>)results.questionAnswers(frame,"segunda",ACTOR).get("numericVariable")).get("converted")).isEqualTo(1);
        String analysis=results.materialize(frame,ACTOR);var config=ReportCustomization.defaults(analyses.get(analysis),List.of());var preview=reports.preview(config,ACTOR);String reportId=reports.generateCustomized(config,CanonicalJson.hash(preview),ACTOR);String frozen=CanonicalJson.json(reports.get(reportId));
        dictionaries.saveNumericSelection(logical,"primera",1,true,"años",initial+"\n2=dos|24 meses",ACTOR,id,3);
        assertThat(((Map<?,?>)dictionaries.numericEditor(logical,"segunda").get("definition")).get("shared_revision")).isEqualTo(4);
        assertThat(((Map<?,?>)results.questionAnswers(frame,"segunda",ACTOR).get("numericVariable")).get("converted")).isEqualTo(2);
        assertThat(CanonicalJson.json(reports.get(reportId))).isEqualTo(frozen);
        assertThatThrownBy(()->dictionaries.saveNumericSelection(logical,"segunda",1,true,"años",initial,ACTOR,id,3)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(()->dictionaries.saveNumericSelection(logical,"segunda",1,true,"minutos","1=1",ACTOR,id,4)).isInstanceOf(IllegalArgumentException.class);
        dictionaries.saveNumericSelection(logical,"segunda",1,false,"años",initial,ACTOR,id,4);
        assertThat((Map<?,?>)results.questionAnswers(frame,"segunda",ACTOR).get("numericVariable")).isEmpty();assertThat(((Map<?,?>)results.questionAnswers(frame,"primera",ACTOR).get("numericVariable")).get("converted")).isEqualTo(2);
        assertThat(dictionaries.numericGroup(id).get("revision")).isEqualTo(4);
        assertThat(dictionaries.numericGroups()).hasSize(1);assertThat(((Map<?,?>)dictionaries.selections(logical).get("primera").get("numeric")).get("definition").toString()).contains("Tiempo en años");
        dictionaries.saveNumericSelection(logical,"primera",2,true,"años","",ACTOR,id,4);
        dictionaries.saveNumericSelection(logical,"segunda",2,true,"años","",ACTOR,id,5);
        dictionaries.saveScoped(logical,"segunda","PRIVATE",1,1,"tema=tema",ACTOR);
        dictionaries.saveNumericSelection(logical,"primera",3,true,"años",initial,ACTOR,id,6);
        assertThat(dictionaries.numericEditor(logical,"segunda").get("activeMode")).isEqualTo("TERMS");
        assertThat((Map<?,?>)results.questionAnswers(frame,"segunda",ACTOR).get("numericVariable")).isEmpty();

    }
    @Test void dictionaryModesAreExclusiveInBothManagersAndCanBeChanged() throws Exception {
        String v=drafts.create("Modos ficticios","Prueba",ACTOR);drafts.section(v,0,null,"Datos",ACTOR);String section=drafts.get(v).sections().getFirst().id();drafts.question(v,1,section,new Question("duracion","Datos","Duración profesional","text",false,List.of(),null,null,0,1,"",null,null),true,ACTOR);publications.publish(v,2,ACTOR);
        var frame=results.load(slug(v),List.of(v),"","",ACTOR);var logical=frame.logical();
        dictionaries.saveGlobal(0,"dos años=dos años",ACTOR);
        assertThat(dictionaries.numericEditor(logical,"duracion").get("activeMode")).isEqualTo("NONE");
        dictionaries.saveScoped(logical,"duracion","PRIVATE",0,0,"dos años=dos años",ACTOR);
        assertThatThrownBy(()->dictionaries.saveNumeric(logical,"duracion",0,true,"años","2=dos años",ACTOR)).isInstanceOf(IllegalStateException.class).hasMessageContaining("agrupación");
        dictionaries.deactivateTerms(logical,"duracion",1,ACTOR);
        dictionaries.saveNumeric(logical,"duracion",0,true,"años","2=dos años",ACTOR);
        assertThat(dictionaries.numericEditor(logical,"duracion").get("activeMode")).isEqualTo("NUMERIC");
        assertThatThrownBy(()->dictionaries.saveScoped(logical,"duracion","PRIVATE",2,2,"dos años=dos años",ACTOR)).isInstanceOf(IllegalStateException.class).hasMessageContaining("cuantificables");
        assertThat(dictionaries.get(frame,"duracion").rules()).isEmpty();
        dictionaries.saveNumeric(logical,"duracion",1,false,"años","2=dos años",ACTOR);
        assertThat(dictionaries.numericEditor(logical,"duracion").get("activeMode")).isEqualTo("NONE");
        dictionaries.saveScoped(logical,"duracion","PRIVATE",2,2,"dos años=dos años",ACTOR);
        String analysis=results.materialize(frame,ACTOR);
        mvc.perform(post("/admin/diccionario/numerico/guardar").with(csrf()).param("analysisId",analysis).param("questionId","duracion").param("revision","2").param("enabled","true").param("rules","2=dos años").param("reviewed","true")).andExpect(status().isConflict());
        mvc.perform(post("/admin/diccionario/desactivar").with(csrf()).param("analysisId",analysis).param("questionId","duracion").param("expectedContextRevision","3").param("reviewed","true")).andExpect(status().isOk());
        mvc.perform(post("/admin/diccionario/numerico/guardar").with(csrf()).param("analysisId",analysis).param("questionId","duracion").param("revision","2").param("enabled","true").param("rules","2=dos años").param("reviewed","true")).andExpect(status().isOk());
        mvc.perform(get("/admin/diccionario").param("analysisId",analysis).param("questionId","duracion")).andExpect(status().isOk()).andExpect(content().string(containsString("data-initial-dictionary-mode=\"NUMERIC\""))).andExpect(content().string(containsString("data-numeric-editor")));
        mvc.perform(post("/admin/diccionario/numerico/guardar").param("analysisId",analysis).param("questionId","duracion")).andExpect(status().isForbidden());
        mvc.perform(post("/admin/diccionario/numerico/desactivar").with(csrf()).param("analysisId",analysis).param("questionId","duracion").param("revision","3")).andExpect(status().isOk());
        assertThat(dictionaries.numericEditor(logical,"duracion").get("activeMode")).isEqualTo("NONE");
        assertThat(dictionaries.global().rules()).isEqualTo("dos anos=dos anos");
    }
    @Test void numericEquivalencesAreReviewedRevisionedAndFrozenInReports() throws Exception {
        String v=drafts.create("Duraciones ficticias","Prueba",ACTOR);drafts.section(v,0,null,"Datos",ACTOR);String section=drafts.get(v).sections().getFirst().id();
        drafts.question(v,1,section,new Question("experiencia","Datos","Años de experiencia","text",false,List.of(),null,null,0,1,"",null,null),true,ACTOR);publications.publish(v,2,ACTOR);
        for(String text:List.of("1 año","18 meses","1,5 años","2 a 5 años")){var values=new LinkedMultiValueMap<String,String>();values.set("consent","SI");values.set("experiencia",text);responses.savePublished(v,UUID.randomUUID().toString(),validator.validate(publications.get(v).content().definition(),values));}
        var session=new MockHttpSession();var payload=load(v,session,false);String frameId=(String)payload.get("frameId");String endpoint=path(v)+"/sugerencias/numerico/";
        mvc.perform(post(endpoint+"guardar").session(session).param("frameId",frameId).param("questionId","experiencia")).andExpect(status().isForbidden());
        mvc.perform(post(endpoint+"guardar").with(csrf()).session(session).param("frameId",frameId).param("questionId","experiencia").param("enabled","true").param("rules","1=1 año")).andExpect(status().isBadRequest());
        mvc.perform(post(endpoint+"guardar").with(csrf()).session(session).param("frameId",frameId).param("questionId","experiencia").param("enabled","true").param("rules","1=1 año\n1.5=18 meses|1,5 años").param("reviewed","true")).andExpect(status().isOk());
        var answer=json(mvc.perform(get(path(v)+"/respuestas-pregunta").session(session).param("frameId",frameId).param("questionId","experiencia")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(((Map<?,?>)answer.get("numericVariable")).get("converted")).isEqualTo(3);assertThat(answer.get("numericHtml").toString()).contains("Varianza muestral","Frecuencia acumulada");
        var browser=java.nio.file.Path.of(".codex-tmp/numeric-dictionary-browser");java.nio.file.Files.createDirectories(browser);
        java.nio.file.Files.writeString(browser.resolve("answers.json"),CanonicalJson.json(answer));java.nio.file.Files.writeString(browser.resolve("data.json"),CanonicalJson.json(payload));
        java.nio.file.Files.writeString(browser.resolve("results.html"),mvc.perform(get(path(v)).session(session).param("version",publications.get(v).code())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.writeString(browser.resolve("manager.html"),mvc.perform(get(path(v)+"/sugerencias").session(session).param("frameId",frameId).param("questionId","experiencia")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        var frame=results.load(slug(v),List.of(v),"","",ACTOR);String analysis=results.materialize(frame,ACTOR);var defaults=ReportCustomization.defaults(analyses.get(analysis),List.of());
        var qs=defaults.questions().stream().map(q->new ReportCustomization.Question(q.id(),true,q.title(),"",List.of("table","histogram","polygon","ogive","box"))).toList();var config=new ReportCustomization.Configuration(analysis,"Duraciones","",true,true,true,"",qs,List.of());
        var preview=reports.preview(config,ACTOR);String report=reports.generateCustomized(config,CanonicalJson.hash(preview),ACTOR);
        dictionaries.saveNumeric(frame.logical(),"experiencia",1,true,"años","",ACTOR);
        assertThat((Map<?,?>)results.questionAnswers(frame,"experiencia",ACTOR).get("numericVariable")).isEmpty();
        assertThat(CanonicalJson.json(reports.get(report))).contains("1.5","numeric_normalization");
        assertThatThrownBy(()->dictionaries.saveNumeric(frame.logical(),"experiencia",1,true,"años","1=1 año",ACTOR)).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM numeric_dictionary_revision WHERE survey_id=?",Integer.class,frame.surveyId())).isEqualTo(2);
        dictionaries.saveNumeric(frame.logical(),"experiencia",2,true,"años","1=1 año",ACTOR);
        mvc.perform(post(path(v)+"/sugerencias/guardar").with(csrf()).session(session).param("frameId",frameId).param("questionId","experiencia").param("dictionaryScope","PRIVATE").param("clearNumeric","true").param("expectedRevision","1").param("expectedContextRevision","1").param("numericRevision","3").param("term","true")).andExpect(status().isOk());
        assertThat(((Map<?,?>)dictionaries.numericEditor(frame.logical(),"experiencia").get("definition")).get("enabled")).isEqualTo(false);
        assertThat(dictionaries.scope(frame.logical(),"experiencia")).isEqualTo("PRIVATE");
        assertThat(dictionaries.get(frame,"experiencia").rules()).isEmpty();

    }

    @Autowired ResponseTableExport responseExport;
    @Test void chiSquareHypothesesExpectedTablesAndCellDiagnosticsAppearInScreensAndExports()throws Exception {
        String v=publish();for(int r=0;r<2;r++)for(int c=0;c<2;c++)for(int i=0;i<(r==c?10:20);i++){
            var values=new LinkedMultiValueMap<String,String>();values.set("consent","SI");values.set("q1",r==0?"SI":"NO_SABE");values.set("q2",c==0?"SI":"NO_SABE");
            var validation=validator.validate(publications.get(v).content().definition(),values);assertThat(validation.valid()).isTrue();responses.savePublished(v,UUID.randomUUID().toString(),validation);
        }
        String prepared=preparation.prepare(v,preparation.configuration(v).id(),"NO_DECLARADO","BORRADOR",null,null,ACTOR);
        String cross=crosses.create(prepared,new GenericCrossService.Spec("q1","q2",.05,true,"Envíos ficticios de prueba","Independencia documentada solo en fixture sintética",false),ACTOR);
        String before=CanonicalJson.hash(crosses.get(cross));
        mvc.perform(get("/admin/cruces-generales/"+cross)).andExpect(status().isOk()).andExpect(content().string(containsString("H₀:"))).andExpect(content().string(containsString("H₁:"))).andExpect(content().string(containsString("Tabla de frecuencias esperadas"))).andExpect(content().string(containsString("Residuo de Pearson"))).andExpect(content().string(containsString("se rechaza H₀")));
        String analysis=analyses.create(prepared,ACTOR);var config=ReportCustomization.defaults(analyses.get(analysis),List.of(cross));
        var preview=reports.preview(config,ACTOR);String id=reports.generateCustomized(config,CanonicalJson.hash(preview),ACTOR);var report=reports.get(id);
        mvc.perform(get("/admin/reportes/"+id)).andExpect(status().isOk()).andExpect(content().string(containsString("H₀:"))).andExpect(content().string(containsString("Suma diagnóstica de aportes")));
        mvc.perform(post("/admin/reportes/personalizar/vista-previa").with(csrf()).contentType("application/json").content(CanonicalJson.json(config))).andExpect(status().isOk()).andExpect(content().string(containsString("Hipótesis y detalle")));
        var csv=new String(ReportExport.csv(ReportExport.rows(report)),java.nio.charset.StandardCharsets.UTF_8);assertThat(csv).contains("detalle_chi_cuadrado","pearson_residual","H₀:","H₁:");
        var word=ReportWordExport.docx(report);try(var zip=new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(word))){String document="";for(java.util.zip.ZipEntry entry;(entry=zip.getNextEntry())!=null;)if(entry.getName().equals("word/document.xml"))document=new String(zip.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);assertThat(document).contains("H₀:","H₁:","Residuo de Pearson","Suma diagnóstica");}
        String blocked=crosses.create(prepared,new GenericCrossService.Spec("q1","q2",.05,false,"","",false),ACTOR);
        mvc.perform(get("/admin/cruces-generales/"+blocked)).andExpect(status().isOk()).andExpect(content().string(containsString("Comparación no disponible")));
        assertThat(CanonicalJson.hash(crosses.get(cross))).isEqualTo(before);
    }
    @Test void descriptiveProfilesReachResultsNewReportsAndExportsWithoutRewritingHistoricalReports()throws Exception {
        String v=publish();for(int value:List.of(0,2,4,6,8))response(v,"SI",value);
        var frame=results.load(slug(v),List.of(v),"","",ACTOR);String analysisId=results.materialize(frame,ACTOR);
        String oldId=reports.generateDirect(analysisId,"Reporte anterior",List.of(),"",ACTOR);
        // A historical V2 report predates the optional, versioned descriptive projection.
        var oldContent=new LinkedHashMap<>((Map<String,Object>)reports.get(oldId).get("content"));oldContent.remove("descriptive_profile");oldContent.remove("display_result");
        jdbc.update("UPDATE generated_report SET content_json=?,content_hash=? WHERE id=?",CanonicalJson.json(oldContent),CanonicalJson.hash(oldContent),oldId);
        String oldHash=(String)reports.get(oldId).get("logical_hash");
        var session=new MockHttpSession();var loaded=load(v,session,false);var loadedResult=(Map<String,Object>)loaded.get("result");var variables=(List<Map<String,Object>>)loadedResult.get("variables");
        assertThat(variables.stream().filter(q->q.get("question_id").equals("duracion")).findFirst().orElseThrow()).containsKey("quality");
        var defaults=ReportCustomization.defaults(analyses.get(analysisId),List.of());
        var questions=defaults.questions().stream().map(q->new ReportCustomization.Question(q.id(),true,q.title(),"",q.id().equals("duracion")?List.of("table","polygon","ogive"):List.of("table"))).toList();
        var config=new ReportCustomization.Configuration(analysisId,"Perfil descriptivo","",true,true,true,"",questions,List.of());
        var preview=reports.preview(config,ACTOR);assertThat(preview).containsEntry("descriptive_profile",DescriptiveProfile.PROTOCOL);
        String reportId=reports.generateCustomized(config,CanonicalJson.hash(preview),ACTOR);var report=reports.get(reportId);
        mvc.perform(get("/admin/reportes/"+reportId)).andExpect(status().isOk()).andExpect(content().string(containsString("Percentil 90 (tipo 7)"))).andExpect(content().string(containsString("Ojiva")));
        assertThat(new String(ReportExport.csv(ReportExport.rows(report)),java.nio.charset.StandardCharsets.UTF_8)).contains("quality","Percentil 90");
        byte[] word=ReportWordExport.docx(report);var parts=new HashMap<String,String>();try(var zip=new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(word))){for(java.util.zip.ZipEntry entry;(entry=zip.getNextEntry())!=null;)if(entry.getName().endsWith(".xml"))parts.put(entry.getName(),new String(zip.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
        assertThat(parts.get("word/document.xml")).contains("Percentil 90","fi/n");assertThat(parts.values().stream().filter(xml->xml.contains("scatterStyle val=\"lineMarker\""))).hasSize(2);
        response(v,"NO_SABE",100);assertThat(reports.get(oldId).get("logical_hash")).isEqualTo(oldHash);assertThat(reports.get(oldId).get("content")).isEqualTo(oldContent);
        var tampered=new LinkedHashMap<>((Map<String,Object>)report.get("content"));tampered.put("descriptive_profile","VERSION_DESCONOCIDA");jdbc.update("UPDATE generated_report SET content_json=?,content_hash=? WHERE id=?",CanonicalJson.json(tampered),CanonicalJson.hash(tampered),reportId);assertThatThrownBy(()->reports.get(reportId)).isInstanceOf(IllegalStateException.class);
    }
    @Test void responseDownloadsUseTheLoadedCutWithAllQuestionsAndProtectAccess()throws Exception {
        String v=publish(),id=response(v,"SI",12);var session=new MockHttpSession();String frame=(String)load(v,session,false).get("frameId");
        mvc.perform(get("/admin/espacio/"+slug(v)+"/resultados").param("version",publications.get(v).code())).andExpect(status().isOk()).andExpect(content().string(containsString("Descargar respuestas Excel"))).andExpect(content().string(containsString("data-results-export")));
        response(v,"NO_SABE",6);
        String endpoint=path(v)+"/respuestas.";
        mvc.perform(post(endpoint+"csv").session(session).param("frameId",frame).param("sensitiveAcknowledged","true")).andExpect(status().isForbidden());
        mvc.perform(post(endpoint+"csv").with(csrf()).session(session).param("frameId",frame)).andExpect(status().isBadRequest());
        mvc.perform(post(endpoint+"csv").with(csrf()).with(user("reader").roles("USER")).session(session).param("frameId",frame).param("sensitiveAcknowledged","true")).andExpect(status().isForbidden());
        mvc.perform(post(endpoint+"csv").with(csrf()).with(anonymous()).session(session).param("frameId",frame).param("sensitiveAcknowledged","true")).andExpect(status().is3xxRedirection());
        mvc.perform(post(endpoint+"csv").with(csrf()).param("frameId",frame).param("sensitiveAcknowledged","true")).andExpect(status().isConflict());
        String other=publish();
        mvc.perform(post(path(other)+"/respuestas.csv").with(csrf()).session(session).param("frameId",frame).param("sensitiveAcknowledged","true")).andExpect(status().isConflict());
        byte[] csv=mvc.perform(post(endpoint+"csv").with(csrf()).session(session).param("frameId",frame).param("sensitiveAcknowledged","true")).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(header().string("Content-Disposition",containsString(".csv"))).andReturn().getResponse().getContentAsByteArray();
        var table=bo.edu.umss.mercado.importing.CsvFile.parse(csv,"COMA");assertThat(table).hasSize(2);
        assertThat(table.getFirst()).contains("Pregunta 1","Pregunta 2","Duración","Correo de contacto","Estado: Pregunta 1");
        assertThat(table.get(1)).contains("Sí","No sabe","12","contacto-privado@example.test",id,"CON_VALOR");
        byte[] xlsx=mvc.perform(post(endpoint+"xlsx").with(csrf()).session(session).param("frameId",frame).param("sensitiveAcknowledged","true")).andExpect(status().isOk()).andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).andReturn().getResponse().getContentAsByteArray();
        assertThat(bo.edu.umss.mercado.importing.XlsxFile.open(xlsx).table(1)).isEqualTo(table);
        String updated=(String)load(v,session,true).get("frameId");
        byte[] refreshed=mvc.perform(post(endpoint+"csv").with(csrf()).session(session).param("frameId",updated).param("sensitiveAcknowledged","true")).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(bo.edu.umss.mercado.importing.CsvFile.parse(refreshed,"COMA")).hasSize(3);
    }
    @Test void rawResponseExportPreservesOpenTextsMultipleAnswersAndDistinctMissingStates()throws Exception {
        String v=drafts.create("Exportación ficticia","Prueba",ACTOR);drafts.section(v,0,null,"Datos",ACTOR);String section=drafts.get(v).sections().getFirst().id();
        drafts.question(v,1,section,new Question("filtro","Datos","Filtro","radio",true,List.of(new Question.Option("SI","Sí"),new Question.Option("NO","No")),null,null,0,1,"",null,null),true,ACTOR);
        drafts.question(v,2,section,new Question("texto","Datos","Comentario","textarea",false,List.of(),"filtro","SI",0,1,"",null,null),true,ACTOR);
        drafts.question(v,3,section,new Question("multiple","Datos","Selecciones","checkbox",false,List.of(new Question.Option("A","Categoría, A"),new Question.Option("B","Categoría B")),null,null,0,2,"",null,null),true,ACTOR);publications.publish(v,4,ACTOR);
        String original="=1+1\nTexto, con \"comillas\"";
        for(String filter:List.of("SI","NO")){var values=new LinkedMultiValueMap<String,String>();values.set("consent","SI");values.set("filtro",filter);if(filter.equals("SI")){values.set("texto",original);values.add("multiple","A");values.add("multiple","B");}var validation=validator.validate(publications.get(v).content().definition(),values);assertThat(validation.valid()).isTrue();responses.savePublished(v,UUID.randomUUID().toString(),validation);}
        var snapshot=results.load(slug(v),List.of(v),"","",ACTOR);var rows=responseExport.rows(snapshot,true);
        int text=rows.getFirst().indexOf("Comentario"),multi=rows.getFirst().indexOf("Selecciones");
        assertThat(rows.stream().skip(1).map(r->r.get(text)).toList()).contains(original,"");
        assertThat(rows.stream().skip(1).map(r->r.get(multi)).toList()).contains("Categoría, A | Categoría B","");
        assertThat(rows.stream().skip(1).flatMap(Collection::stream).toList()).contains("NO_APLICA","SIN_RESPUESTA");
        var xlsx=bo.edu.umss.mercado.importing.XlsxFile.open(ReportExport.xlsx(rows)).table(1);assertThat(xlsx.stream().skip(1).map(r->r.get(text)).toList()).contains(original);
        var csv=bo.edu.umss.mercado.importing.CsvFile.parse(ReportExport.csv(rows),"COMA");assertThat(csv.stream().skip(1).map(r->r.get(text)).toList()).contains("'"+original);
        var empty=results.load(slug(v),List.of(v),"2100-01-01","2100-01-02",ACTOR);assertThat(responseExport.rows(empty,true)).hasSize(1);
    }
    @Test void responseExportKeepsVersionsAndDoesNotTreatAnAbsentQuestionAsAnUnansweredOne(){
        String first=publish();response(first,"SI",5);
        String second=publications.successor(first,ACTOR);drafts.removeQuestion(second,0,"contacto",ACTOR);publications.publish(second,1,ACTOR);
        var values=new LinkedMultiValueMap<String,String>();values.set("consent","SI");values.set("q1","NO_SABE");
        var validation=validator.validate(publications.get(second).content().definition(),values);assertThat(validation.valid()).isTrue();responses.savePublished(second,UUID.randomUUID().toString(),validation);
        var rows=responseExport.rows(results.load(slug(first),List.of(first,second),"","",ACTOR),true);assertThat(rows).hasSize(3);
        int state=rows.getFirst().indexOf("Estado: Correo de contacto"),version=rows.getFirst().indexOf("Versión del instrumento");
        assertThat(rows.stream().skip(1).filter(r->r.get(version).equals("v1")).findFirst().orElseThrow().get(state)).isEqualTo("CON_VALOR");
        assertThat(rows.stream().skip(1).filter(r->r.get(version).equals("v2")).findFirst().orElseThrow().get(state)).isEqualTo("NO_PERTENECE_VERSION");
    }
    @Test void privateDictionaryIsSharedByResultsAndReportsButIsolatedFromOtherQuestions() throws Exception {
        String v=drafts.create("Contextos ficticios","Prueba",ACTOR);drafts.section(v,0,null,"Datos",ACTOR);String section=drafts.get(v).sections().getFirst().id();
        drafts.question(v,1,section,new Question("programa","Datos","INDIQUE EL NOMBRE DEL PROGRAMA","text",false,List.of(),null,null,0,1,"",null,null),true,ACTOR);
        drafts.question(v,2,section,new Question("experiencia","Datos","Años de experiencia","text",false,List.of(),null,null,0,1,"",null,null),true,ACTOR);publications.publish(v,3,ACTOR);
        for(var pair:List.of(List.of("2","2"),List.of("Maestría en IA","2 años"))){var values=new LinkedMultiValueMap<String,String>();values.set("consent","SI");values.set("programa",pair.get(0));values.set("experiencia",pair.get(1));responses.savePublished(v,UUID.randomUUID().toString(),validator.validate(publications.get(v).content().definition(),values));}
        dictionaries.saveGlobal(0,"2 años=2 años|2\ninteligencia artificial=ia|inteligencia artificial",ACTOR);
        var session=new MockHttpSession();var payload=load(v,session,false);String frameId=(String)payload.get("frameId");var frame=results.load(slug(v),List.of(v),"","",ACTOR);
        var program=results.questionAnswers(frame,"programa",ACTOR);assertThat(program.get("groupable")).isEqualTo(true);assertThat(((Map<?,?>)program.get("keywords")).get("matched")).isEqualTo(1);
        mvc.perform(get(path(v)+"/sugerencias").session(session).param("frameId",frameId).param("questionId","programa")).andExpect(status().isOk());
        String endpoint=path(v)+"/sugerencias/";
        var scope=json(mvc.perform(post(endpoint+"scope").with(csrf()).session(session).param("frameId",frameId).param("questionId","experiencia").param("dictionaryScope","PRIVATE")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());assertThat(scope.get("rules")).isEqualTo("");
        var imported=dictionaries.scopedImport(frame.logical(),"experiencia","PRIVATE","","dos años=2|2 años");assertThat(imported.get("rules").toString()).doesNotContain("inteligencia artificial");
        mvc.perform(post(endpoint+"guardar").with(csrf()).session(session).param("frameId",frameId).param("questionId","experiencia").param("dictionaryScope","PRIVATE").param("rules",imported.get("rules").toString()).param("term","true")).andExpect(status().isOk());
        assertThat(dictionaries.global().revision()).isEqualTo(1);assertThat(dictionaries.scope(frame.logical(),"programa")).isEqualTo("GLOBAL");
        var experience=results.questionAnswers(frame,"experiencia",ACTOR);assertThat(experience.get("dictionaryScope")).isEqualTo("PRIVATE");assertThat(((Map<?,?>)experience.get("keywords")).get("matched")).isEqualTo(2);
        String analysis=results.materialize(frame,ACTOR);var defaults=ReportCustomization.defaults(analyses.get(analysis),List.of());
        var questions=defaults.questions().stream().map(q->new ReportCustomization.Question(q.id(),true,q.title(),"",List.of("text-table","text-bars"))).toList();var config=new ReportCustomization.Configuration(analysis,"Contextos","",true,true,true,"",questions,List.of());
        var preview=reports.preview(config,ACTOR);var reportVariables=variables((Map<String,Object>)preview.get("display_result"));assertThat(((Map<?,?>)reportVariables.get(1).get("text_counts")).get("dictionary_scope")).isEqualTo("PRIVATE");assertThat(((Map<?,?>)reportVariables.get(1).get("text_counts")).get("matched")).isEqualTo(2);
        String report=reports.generateCustomized(config,CanonicalJson.hash(preview),ACTOR);
        mvc.perform(post("/admin/diccionario/guardar").with(csrf()).param("analysisId",analysis).param("questionId","experiencia").param("dictionaryScope","PRIVATE").param("expectedRevision","1").param("expectedContextRevision","1").param("rules","dos años=2|2 años|dos").param("reviewed","true")).andExpect(status().isOk());
        assertThat(dictionaries.get(frame,"experiencia").revision()).isEqualTo(2);assertThat(dictionaries.global().revision()).isEqualTo(1);assertThat(CanonicalJson.hash(reports.get(report).get("content"))).isEqualTo(CanonicalJson.hash(preview));
        mvc.perform(post(endpoint+"guardar").with(csrf()).session(session).param("frameId",frameId).param("questionId","experiencia").param("dictionaryScope","PRIVATE").param("expectedRevision","1").param("expectedContextRevision","1").param("rules","dos años=2").param("term","true")).andExpect(status().isConflict());
        var dir=java.nio.file.Path.of(".codex-tmp/scoped-dictionary-browser");java.nio.file.Files.createDirectories(dir);java.nio.file.Files.writeString(dir.resolve("private.json"),CanonicalJson.json(scope));java.nio.file.Files.writeString(dir.resolve("import.json"),CanonicalJson.json(imported));
        java.nio.file.Files.writeString(dir.resolve("results.html"),mvc.perform(get(path(v)+"/sugerencias").session(session).param("frameId",frameId).param("questionId","programa")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.writeString(dir.resolve("report.html"),mvc.perform(get("/admin/diccionario").param("analysisId",analysis).param("questionId","programa")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        var state=management.get(slug(v));var backup=deletion.prepare(slug(v),state.hash(),ACTOR);String surveySlug=slug(v);deletion.delete(surveySlug,backup.receipt().id(),backup.receipt().stateHash(),ACTOR);assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM scoped_text_dictionary_revision",Integer.class)).isZero();assertThat(dictionaries.global().revision()).isEqualTo(1);
    }
    // CP-C3-28
    @Test void preparedToolGroupingIsOfferedOnlyForTechnologyQuestionsAndAppliesAfterSaving() throws Exception {
        String v=drafts.create("Herramientas ficticias","Prueba",ACTOR);drafts.section(v,0,null,"Datos",ACTOR);String section=drafts.get(v).sections().getFirst().id();
        drafts.question(v,1,section,new Question("herramientas_tecnologicas","Datos","Herramientas","text",false,List.of(),null,null,0,1,"",null,null),true,ACTOR);
        drafts.question(v,2,section,new Question("comentario","Datos","Comentario","text",false,List.of(),null,null,0,1,"",null,null),true,ACTOR);publications.publish(v,3,ACTOR);
        for(String tools:List.of("Docker y AWS","Azure, GitHub Actions","Manejo de IA y Claude Code","No sé")){var values=new LinkedMultiValueMap<String,String>();values.set("consent","SI");values.set("herramientas_tecnologicas",tools);values.set("comentario","Docker");responses.savePublished(v,UUID.randomUUID().toString(),validator.validate(publications.get(v).content().definition(),values));}
        var session=new MockHttpSession();String frameId=(String)load(v,session,false).get("frameId");var frame=results.load(slug(v),List.of(v),"","",ACTOR);
        mvc.perform(get(path(v)+"/sugerencias").session(session).param("frameId",frameId).param("questionId","herramientas_tecnologicas")).andExpect(status().isOk()).andExpect(content().string(containsString("data-use-suggestion")));
        mvc.perform(get(path(v)+"/sugerencias").session(session).param("frameId",frameId).param("questionId","comentario")).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(containsString("data-use-suggestion"))));
        // Se propone, pero no cambia nada hasta que alguien la guarda.
        assertThat(((Map<?,?>)results.questionAnswers(frame,"herramientas_tecnologicas",ACTOR).get("keywords")).get("matched")).isEqualTo(0);
        String analysis=results.materialize(frame,ACTOR);
        mvc.perform(get("/admin/diccionario/editor").param("analysisId",analysis).param("questionId","herramientas_tecnologicas")).andExpect(status().isOk()).andExpect(content().string(containsString("data-use-suggestion")));
        mvc.perform(get("/admin/diccionario")).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(containsString("data-use-suggestion"))));
        String rules=bo.edu.umss.mercado.statistics.SuggestedDictionary.rules(frame.logical(),"herramientas_tecnologicas");
        assertThat(bo.edu.umss.mercado.statistics.TextMentions.canonicalize(rules)).isEqualTo(rules);
        dictionaries.saveScoped(frame.logical(),"herramientas_tecnologicas","PRIVATE",0,0,rules,ACTOR);
        var keywords=(Map<?,?>)results.questionAnswers(frame,"herramientas_tecnologicas",ACTOR).get("keywords");
        assertThat(keywords.get("base")).isEqualTo(4);assertThat(keywords.get("matched")).isEqualTo(3);
        var counts=new HashMap<String,Object>();for(var row:(List<Map<String,Object>>)keywords.get("distribution"))counts.put((String)row.get("label"),row.get("count"));
        assertThat(counts).containsEntry("computacion en la nube",2).containsEntry("contenedores y devops",2).containsEntry("control de versiones",0)
                .containsEntry("inteligencia artificial",1).containsEntry("asistentes de programacion con ia",1);
        assertThat(((Map<?,?>)results.questionAnswers(frame,"comentario",ACTOR).get("keywords")).get("matched")).isEqualTo(0);
    }
    @Test void sensitiveTextNeedsExplicitAcknowledgementAndTemplatesDoNotReuseIt() throws Exception {
        String v=drafts.create("Empresas ficticias","Prueba",ACTOR);drafts.section(v,0,null,"Datos",ACTOR);String section=drafts.get(v).sections().getFirst().id();
        drafts.question(v,1,section,new Question("empresa","Datos","Nombre de la Empresa o Institución","text",false,List.of(),null,null,0,1,"",null,null),true,ACTOR);publications.publish(v,2,ACTOR);
        for(String text:List.of("DATEC","Datec Ltda.")){var values=new LinkedMultiValueMap<String,String>();values.set("consent","SI");values.set("empresa",text);responses.savePublished(v,UUID.randomUUID().toString(),validator.validate(publications.get(v).content().definition(),values));}
        dictionaries.saveGlobal(0,"datec=datec|datec ltda",ACTOR);
        var resultSession=new MockHttpSession();var resultPayload=load(v,resultSession,false);String resultFrame=(String)resultPayload.get("frameId");
        var locked=json(mvc.perform(get(path(v)+"/respuestas-pregunta").session(resultSession).param("frameId",resultFrame).param("questionId","empresa")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat((List<?>)locked.get("rows")).isEmpty();assertThat(locked.get("groupable")).isEqualTo(false);assertThat(locked.get("sensitive")).isEqualTo(true);assertThat(CanonicalJson.json(locked)).doesNotContain("DATEC");
        mvc.perform(get(path(v)+"/sugerencias").session(resultSession).param("frameId",resultFrame).param("questionId","empresa")).andExpect(status().isBadRequest());
        var allowed=json(mvc.perform(get(path(v)+"/respuestas-pregunta").session(resultSession).param("frameId",resultFrame).param("questionId","empresa").param("sensitiveAcknowledged","true")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat((List<?>)allowed.get("rows")).hasSize(2);assertThat(allowed.get("groupable")).isEqualTo(true);assertThat(((Map<?,?>)allowed.get("keywords")).get("matched")).isEqualTo(2);
        mvc.perform(post(path(v)+"/sugerencias/extraer").with(csrf()).session(resultSession).param("frameId",resultFrame).param("questionId","empresa")).andExpect(status().isBadRequest());
        mvc.perform(post(path(v)+"/sugerencias/extraer").with(csrf()).session(resultSession).param("frameId",resultFrame).param("questionId","empresa").param("sensitiveAcknowledged","true")).andExpect(status().isOk());
        var resultBrowser=java.nio.file.Path.of(".codex-tmp/results-sensitive-browser");java.nio.file.Files.createDirectories(resultBrowser);
        java.nio.file.Files.writeString(resultBrowser.resolve("manager.html"),mvc.perform(get(path(v)+"/sugerencias").session(resultSession).param("frameId",resultFrame).param("questionId","empresa").param("sensitiveAcknowledged","true")).andExpect(status().isOk()).andExpect(content().string(containsString("Datos sensibles o identificativos"))).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.writeString(resultBrowser.resolve("total.html"),mvc.perform(get(path(v)).session(resultSession).param("version",publications.get(v).code())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.writeString(resultBrowser.resolve("data.json"),CanonicalJson.json(resultPayload));java.nio.file.Files.writeString(resultBrowser.resolve("locked.json"),CanonicalJson.json(locked));java.nio.file.Files.writeString(resultBrowser.resolve("allowed.json"),CanonicalJson.json(allowed));
        var relocked=json(mvc.perform(get(path(v)+"/respuestas-pregunta").session(resultSession).param("frameId",resultFrame).param("questionId","empresa")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));assertThat((List<?>)relocked.get("rows")).isEmpty();
        String analysis=results.materialize(results.load(slug(v),List.of(v),"","",ACTOR),ACTOR);
        var blocked=variables((Map<String,Object>)reports.advancedData(analysis).get("result")).getFirst();
        assertThat(blocked.get("sensitive_text")).isEqualTo(true);assertThat(blocked).doesNotContainKeys("text_counts","text_content");
        var modes=List.of("text-content","text-table","text-bars","text-pie","text-donut");
        var unconfirmed=new ReportCustomization.Configuration(analysis,"Prueba sensible","",true,true,true,"",List.of(new ReportCustomization.Question("empresa",true,"Empresa","",modes)),List.of());
        assertThatThrownBy(()->reports.preview(unconfirmed,ACTOR)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("datos sensibles");
        mvc.perform(post("/admin/reportes/personalizar/vista-previa").with(csrf()).contentType("application/json").content(CanonicalJson.json(unconfirmed))).andExpect(status().isBadRequest());
        mvc.perform(get("/admin/diccionario").param("analysisId",analysis).param("questionId","empresa")).andExpect(status().isBadRequest());
        mvc.perform(get("/admin/diccionario").param("analysisId",analysis).param("questionId","empresa").param("sensitiveAcknowledged","true")).andExpect(status().isOk()).andExpect(content().string(containsString("Datos sensibles o identificativos")));
        var confirmed=new ReportCustomization.Configuration(analysis,"Prueba sensible","",true,true,true,"",List.of(new ReportCustomization.Question("empresa",true,"Empresa","",modes,true)),List.of());
        var preview=reports.preview(confirmed,ACTOR);var variable=variables((Map<String,Object>)preview.get("display_result")).getFirst();
        assertThat(((Map<?,?>)variable.get("text_counts")).get("matched")).isEqualTo(2);assertThat((List<?>)variable.get("text_content")).hasSize(2);
        String report=presentations.generate(confirmed,CanonicalJson.hash(preview),true,"Presentación sensible ficticia",ACTOR);assertThat(reports.get(report)).isNotEmpty();
        var applied=presentations.apply(presentations.recent().getFirst().id(),analysis,ACTOR);assertThat(applied.questions().getFirst().sensitiveAcknowledged()).isFalse();assertThat(applied.questions().getFirst().representations()).doesNotContain("text-content","text-table");
        var dir=java.nio.file.Path.of(".codex-tmp/report-sensitive-browser");java.nio.file.Files.createDirectories(dir);
        java.nio.file.Files.writeString(dir.resolve("generator.html"),mvc.perform(get("/admin/reportes/nuevo").param("analysisId",analysis)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.writeString(dir.resolve("report.html"),mvc.perform(get("/admin/reportes/"+report)).andExpect(status().isOk()).andExpect(content().string(containsString("Datos sensibles o identificativos"))).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.writeString(dir.resolve("report.json"),CanonicalJson.json(preview));
        var defaults=ReportCustomization.defaults(analyses.get(analysis),List.of());
        java.nio.file.Files.writeString(dir.resolve("preview.json"),mvc.perform(post("/admin/reportes/personalizar/vista-previa").with(csrf()).contentType("application/json").content(CanonicalJson.json(defaults))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.writeString(dir.resolve("confirmed.json"),mvc.perform(post("/admin/reportes/personalizar/vista-previa").with(csrf()).contentType("application/json").content(CanonicalJson.json(confirmed))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }
    String publish(){String v=drafts.create("Resultados de prueba","Datos ficticios",ACTOR);drafts.section(v,0,null,"Datos",ACTOR);String section=drafts.get(v).sections().getFirst().id();
        for(int i=1;i<=2;i++)drafts.question(v,i,section,new Question("q"+i,"Datos","Pregunta "+i,"radio",false,List.of(new Question.Option("SI","Sí"),new Question.Option("NO_SABE","No sabe")),null,null,0,1,"",null,null),true,ACTOR);
        drafts.question(v,3,section,new Question("duracion","Datos","Duración","number",false,List.of(),null,null,0,1,"",0,100),true,ACTOR);
        drafts.question(v,4,section,new Question("contacto","Datos","Correo de contacto","email",false,List.of(),null,null,0,1,"",null,null),true,ACTOR);publications.publish(v,5,ACTOR);configure(v,"meses");return v;}
    void configure(String v,String unit){preparation.configure(v,0,List.of(new GenericPreparationService.Field("q1","NOMINAL",""),new GenericPreparationService.Field("q2","NOMINAL",""),new GenericPreparationService.Field("duracion","MAGNITUD_ENTERA",unit),new GenericPreparationService.Field("contacto","EXCLUIR","")),ACTOR);}
    @Test @SuppressWarnings("unchecked") void detailedUnivariateResultsReportsAndExportsKeepFrozenValuesAndLegacyReports()throws Exception{
        String v=publish();for(int n:List.of(1,2,2,5))response(v,"SI",n);
        var frame=results.load(slug(v),List.of(v),"","",ACTOR);String cut=results.save(frame,"Corte univariado ficticio",ACTOR);
        var variable=((List<Map<String,Object>>)frame.result().get("variables")).stream().filter(q->q.get("question_id").equals("duracion")).findFirst().orElseThrow();
        assertThat(((Map<?,?>)variable.get("univariate")).get("modes")).isEqualTo(List.of(2.));
        String analysis=results.materialize(frame,ACTOR);var defaults=ReportCustomization.defaults(analyses.get(analysis),List.of());
        var questions=defaults.questions().stream().map(q->new ReportCustomization.Question(q.id(),q.id().equals("duracion"),q.title(),"",q.id().equals("duracion")?List.of("table","histogram","polygon","ogive"):List.of())).toList();
        var config=new ReportCustomization.Configuration(analysis,defaults.title(),"",true,true,true,"",questions,List.of());
        var preview=reports.preview(config,ACTOR);String id=reports.generateCustomized(config,CanonicalJson.hash(preview),ACTOR);
        mvc.perform(get("/admin/reportes/"+id)).andExpect(status().isOk()).andExpect(content().string(containsString("Percentil 90"))).andExpect(content().string(containsString("data-representation=\"ogive\"")));
        var report=reports.get(id);assertThat(ReportExport.rows(report).stream().anyMatch(row->row.get(4).equals("univariate.measures[10].key")&&row.get(5).equals("p90"))).isTrue();
        var word=ReportWordExport.docx(report);try(var zip=new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(word))){String document="";for(java.util.zip.ZipEntry e;(e=zip.getNextEntry())!=null;)if(e.getName().equals("word/document.xml"))document=new String(zip.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);assertThat(document).contains("Percentil 90","Ojiva","Marca de clase");}
        response(v,"SI",99);assertThat(CanonicalJson.hash(reports.get(id).get("content"))).isEqualTo(CanonicalJson.hash(report.get("content")));assertThat(results.cut(slug(v),cut).snapshot().result().get("submission_count")).isEqualTo(4);
        // Reconstruct the prior projection contract to exercise verification of an existing V6 report.
        var legacyQuestions=questions.stream().map(q->new ReportCustomization.Question(q.id(),q.included(),q.title(),q.comment(),q.included()?List.of("table","histogram"):List.of())).toList();
        var legacyConfig=new ReportCustomization.Configuration(analysis,defaults.title(),"",true,true,true,"",legacyQuestions,List.of());var legacy=reports.preview(legacyConfig,ACTOR);String legacyId=reports.generateCustomized(legacyConfig,CanonicalJson.hash(legacy),ACTOR);
        legacy.remove("univariate_projection_version");var display=(Map<String,Object>)legacy.get("display_result");display.remove("univariate_projection_version");for(var q:(List<Map<String,Object>>)display.get("variables"))q.remove("univariate");
        jdbc.update("UPDATE generated_report SET content_json=?,content_hash=? WHERE id=?",CanonicalJson.json(legacy),CanonicalJson.hash(legacy),legacyId);
        assertThat(CanonicalJson.hash(reports.get(legacyId).get("content"))).isEqualTo(CanonicalJson.hash(legacy));
        var dir=java.nio.file.Path.of(".codex-tmp/univariate-browser");java.nio.file.Files.createDirectories(dir);
        var payload=load(v,new MockHttpSession(),false);java.nio.file.Files.writeString(dir.resolve("results.json"),CanonicalJson.json(payload));
        java.nio.file.Files.writeString(dir.resolve("report.html"),mvc.perform(get("/admin/reportes/"+id)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.writeString(dir.resolve("report.json"),CanonicalJson.json(report));java.nio.file.Files.write(dir.resolve("report.docx"),word);
    }
    String response(String v,String answer,int number){var values=new LinkedMultiValueMap<String,String>();values.set("consent","SI");values.set("q1",answer);values.set("q2","NO_SABE");values.set("duracion",String.valueOf(number));values.set("contacto","contacto-privado@example.test");var validation=validator.validate(publications.get(v).content().definition(),values);assertThat(validation.valid()).isTrue();return responses.savePublished(v,UUID.randomUUID().toString(),validation);}
    String slug(String v){return publications.get(v).slug();}
    String path(String v){return "/admin/espacio/"+slug(v)+"/resultados";}
    @Test void manualDictionaryFeedValidatesBeforeSavingAndIsAvailableFromAdminFooter()throws Exception{
        mvc.perform(get("/admin/diccionario")).andExpect(status().isOk()).andExpect(content().string(containsString("Generar prompt"))).andExpect(content().string(containsString("name=\"_csrf\""))).andExpect(content().string(containsString("Alimentar diccionario")))
            .andExpect(content().string(containsString("Generar prompt numérico"))).andExpect(content().string(containsString("data-numeric-source-unit")))
            .andExpect(content().string(containsString("/js/numeric-prompt.js"))).andExpect(content().string(org.hamcrest.Matchers.not(containsString("data-numeric-current"))));
        mvc.perform(get("/admin/diccionario").with(anonymous())).andExpect(status().is3xxRedirection());
        mvc.perform(post("/admin/diccionario/alimentar").with(csrf()).param("incoming","Formato inválido")).andExpect(status().isBadRequest());assertThat(dictionaries.global().revision()).isZero();
        var preview=json(mvc.perform(post("/admin/diccionario/alimentar").with(csrf()).param("incoming","Inteligencia Artificial=IA|inteligencia artificial")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));String rules=preview.get("rules").toString();assertThat(preview.get("groupsAfter")).isEqualTo(1);assertThat(dictionaries.global().revision()).isZero();
        var fixture=java.nio.file.Path.of(".codex-tmp/text-mentions-browser");java.nio.file.Files.createDirectories(fixture);java.nio.file.Files.writeString(fixture.resolve("feed-ai.json"),CanonicalJson.json(preview));java.nio.file.Files.writeString(fixture.resolve("global.html"),mvc.perform(get("/admin/diccionario")).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        mvc.perform(post("/admin/diccionario/guardar").with(csrf()).param("rules",rules)).andExpect(status().isBadRequest());
        mvc.perform(post("/admin/diccionario/guardar").param("rules",rules).param("reviewed","true")).andExpect(status().isForbidden());
        mvc.perform(post("/admin/diccionario/guardar").with(csrf()).param("rules",rules).param("reviewed","true")).andExpect(status().isOk());assertThat(dictionaries.global().revision()).isEqualTo(1);org.mockito.Mockito.verifyNoInteractions(wikidataRemote);
        mvc.perform(post("/admin/diccionario/guardar").with(csrf()).param("rules",rules).param("reviewed","true")).andExpect(status().isConflict());
    }
    @Test void ambiguousLookupDoesNotSelectIowaAndOldUnsafeSuggestionsAreDiscarded(){
        var remote=org.mockito.Mockito.mock(WikidataTerms.class);org.mockito.Mockito.when(remote.search("ia")).thenReturn(List.of(Map.of("id","Q1546","label","Iowa","matched","IA","url","https://www.wikidata.org/wiki/Q1546"),Map.of("id","Q11660","label","inteligencia artificial","matched","IA","url","https://www.wikidata.org/wiki/Q11660")));var lookup=new UniversalTermLookup(jdbc,remote,dictionaries);var found=lookup.lookup("IA");assertThat(found.get("status")).isEqualTo("AMBIGUO");assertThat(found).doesNotContainKeys("aliases","group");org.mockito.Mockito.verify(remote,org.mockito.Mockito.never()).aliases(org.mockito.ArgumentMatchers.anyString());
        var legacy=Map.of("term","artificial","status","REVISAR","group","pelicula","aliases",List.of("pelicula"),"candidates",List.of());jdbc.update("INSERT INTO universal_term_lookup(term_key,term,payload_json,payload_hash,created_at) VALUES(?,?,?,?,?)",CanonicalJson.hash("artificial"),"artificial",CanonicalJson.json(legacy),CanonicalJson.hash(legacy),OffsetDateTime.now());assertThat(lookup.lookup("artificial")).doesNotContainKeys("aliases","group");
    }
    @Test void externalLookupIsDisabledAndDoesNotMarkTheTermAsProcessed()throws Exception{String v=publish();var session=new MockHttpSession();var payload=load(v,session,false);org.mockito.Mockito.when(wikidataRemote.search("bloqueado")).thenThrow(new WikidataTerms.RateLimited(60));mvc.perform(post(path(v)+"/sugerencias/consultar").session(session).with(csrf()).param("frameId",payload.get("frameId").toString()).param("questionId","q1").param("term","bloqueado")).andExpect(status().isBadRequest());assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM universal_term_lookup WHERE term_key=?",Integer.class,CanonicalJson.hash("bloqueado"))).isZero();}
    @Test void universalDictionaryAndLookupAreReusedAcrossSurveysAndSurviveSurveyDeletion(){
        String v=publish();var frame=results.load(slug(v),List.of(v),"","",ACTOR);dictionaries.save(frame,"q1",0,"IA=IA|Inteligencia Artificial",ACTOR);
        String second=publish();var other=results.load(slug(second),List.of(second),"","",ACTOR);assertThat(dictionaries.get(other,"q2").rules()).contains("inteligencia artificial");
        var remote=org.mockito.Mockito.mock(WikidataTerms.class);org.mockito.Mockito.when(remote.search("analisis de datos")).thenReturn(List.of());var lookup=new UniversalTermLookup(jdbc,remote,dictionaries);
        assertThat(lookup.lookup("IA").get("status")).isEqualTo("ESTABLECIDO");assertThat(lookup.lookup("Análisis de datos").get("cached")).isEqualTo(false);assertThat(lookup.lookup("ANALISIS DE DATOS").get("cached")).isEqualTo(true);org.mockito.Mockito.verify(remote,org.mockito.Mockito.times(1)).search("analisis de datos");org.mockito.Mockito.verifyNoMoreInteractions(remote);
        org.mockito.Mockito.when(remote.search("nuevo termino")).thenThrow(new IllegalStateException("Sin conexión")).thenReturn(List.of());assertThatThrownBy(()->lookup.lookup("nuevo termino")).isInstanceOf(IllegalStateException.class);assertThat(lookup.lookup("nuevo termino").get("cached")).isEqualTo(false);assertThat(lookup.lookup("nuevo termino").get("cached")).isEqualTo(true);org.mockito.Mockito.verify(remote,org.mockito.Mockito.times(2)).search("nuevo termino");
        String deletedSlug=slug(v);var backup=deletion.prepare(deletedSlug,management.get(deletedSlug).hash(),ACTOR);deletion.delete(deletedSlug,backup.receipt().id(),backup.receipt().stateHash(),ACTOR);assertThat(dictionaries.get(other,"q2").revision()).isEqualTo(1);assertThat(lookup.lookup("analisis de datos").get("cached")).isEqualTo(true);
    }
    @Test void previousQuestionDictionariesRemainAvailableInTheUniversalDictionary(){String v=publish();var frame=results.load(slug(v),List.of(v),"","",ACTOR);String rules="IA=IA|Inteligencia Artificial";var question=((List<Map<String,Object>>)frame.logical().get("dictionary")).getFirst();jdbc.update("INSERT INTO question_text_dictionary(id,version_id,question_key,definition_hash,revision,rules_text,rules_hash,actor,created_at) VALUES(?,?,?,?,?,?,?,?,?)",UUID.randomUUID().toString(),v,"q1",CanonicalJson.hash(question),1,rules,CanonicalJson.hash(rules),ACTOR,OffsetDateTime.now());var global=dictionaries.get(frame,"q2");assertThat(global.rules()).contains("inteligencia artificial");assertThat(TextMentions.parse(global.rules())).hasSize(1);dictionaries.save(frame,"q2",0,global.rules(),ACTOR);assertThat(dictionaries.global().revision()).isEqualTo(1);}
    @Test void individualAnswersAreScopedProtectedEscapedAndTextFrequenciesUseExactMatches() throws Exception {
        String v=drafts.create("Texto de prueba","Ficticio",ACTOR);drafts.section(v,0,null,"Datos",ACTOR);String section=drafts.get(v).sections().getFirst().id();
        drafts.question(v,1,section,new Question("comentario","Datos","Opinión libre","textarea",false,List.of(),null,null,0,1,"",null,null),true,ACTOR);
        publications.publish(v,2,ACTOR);
        for(String text:List.of("<script>texto</script>","<script>texto</script>","Texto diferente")){var values=new LinkedMultiValueMap<String,String>();values.set("consent","SI");values.set("comentario",text);responses.savePublished(v,UUID.randomUUID().toString(),validator.validate(publications.get(v).content().definition(),values));}
        var session=new MockHttpSession();var payload=load(v,session,false);String token=payload.get("frameId").toString();
        assertThat(payload.get("html").toString()).contains("data-question-answers").doesNotContain("<script>texto</script>");
        var answer=json(mvc.perform(get(path(v)+"/respuestas-pregunta").session(session).param("frameId",token).param("questionId","comentario")).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat((List<?>)answer.get("rows")).hasSize(3);assertThat((List<?>)answer.get("distribution")).hasSize(2);assertThat(answer.get("base")).isEqualTo(3);
        mvc.perform(get(path(v)+"/pregunta").session(session).param("frameId",token).param("questionId","comentario")).andExpect(status().isOk()).andExpect(content().string(containsString("&lt;script&gt;texto&lt;/script&gt;"))).andExpect(content().string(containsString("Ver envío")));
        var custom=json(mvc.perform(get(path(v)+"/respuestas-pregunta").session(session).param("frameId",token).param("questionId","comentario").param("keywordRules","Texto=texto|diferente")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(((Map<?,?>)custom.get("keywords")).get("matched")).isEqualTo(3);
        var browser=java.nio.file.Path.of(".codex-tmp/text-mentions-browser");java.nio.file.Files.createDirectories(browser);
        java.nio.file.Files.writeString(browser.resolve("before.json"),CanonicalJson.json(payload));java.nio.file.Files.writeString(browser.resolve("answers.json"),CanonicalJson.json(answer));java.nio.file.Files.writeString(browser.resolve("custom.json"),CanonicalJson.json(custom));
        java.nio.file.Files.writeString(browser.resolve("total.html"),mvc.perform(get(path(v)).session(session).param("version",publications.get(v).code())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.writeString(browser.resolve("question.html"),mvc.perform(get(path(v)+"/pregunta").session(session).param("frameId",token).param("questionId","comentario")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.writeString(browser.resolve("manager.html"),mvc.perform(get(path(v)+"/sugerencias").session(session).param("frameId",token).param("questionId","comentario")).andExpect(status().isOk()).andExpect(content().string(containsString("Extraer sugerencias"))).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.writeString(browser.resolve("feed-text.json"),CanonicalJson.json(dictionaries.importPreview("","Texto=texto|diferente")));
        String endpoint=path(v)+"/sugerencias/";
        var extract=json(mvc.perform(post(endpoint+"extraer").session(session).with(csrf()).param("frameId",token).param("questionId","comentario")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat((List<?>)extract.get("terms")).isNotEmpty();java.nio.file.Files.writeString(browser.resolve("extract.json"),CanonicalJson.json(extract));
        var preview=json(mvc.perform(post(endpoint+"previsualizar").session(session).with(csrf()).param("frameId",token).param("questionId","comentario").param("rules","Texto=texto|diferente")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(preview.toString()).contains("matches","start","end");java.nio.file.Files.writeString(browser.resolve("preview.json"),CanonicalJson.json(preview));
        mvc.perform(post(endpoint+"guardar").session(session).param("frameId",token).param("questionId","comentario").param("rules","Texto=texto").param("term","true")).andExpect(status().isForbidden());
        mvc.perform(post(endpoint+"guardar").session(session).with(csrf()).param("frameId",token).param("questionId","comentario").param("rules","Texto=texto")).andExpect(status().isBadRequest());
        mvc.perform(post(endpoint+"guardar").session(session).with(csrf()).param("frameId",token).param("questionId","comentario").param("rules","Texto=texto|diferente").param("term","true")).andExpect(status().isOk());
        mvc.perform(post(endpoint+"guardar").session(session).with(csrf()).param("frameId",token).param("questionId","comentario").param("rules","Texto=texto").param("term","true")).andExpect(status().isConflict());
        var reloaded=results.questionAnswers(results.load(slug(v),List.of(v),"","",ACTOR),"comentario",ACTOR);assertThat(reloaded.get("dictionaryRevision")).isEqualTo(1);assertThat(((Map<?,?>)reloaded.get("keywords")).get("matched")).isEqualTo(3);
        var reportFrame=results.load(slug(v),List.of(v),"","",ACTOR);String textAnalysis=results.materialize(reportFrame,ACTOR);
        var textConfig=new ReportCustomization.Configuration(textAnalysis,"Coincidencias ficticias","",true,true,true,"",List.of(new ReportCustomization.Question("comentario",true,"Opinión libre","",List.of("text-table","text-bars","text-pie","text-donut"))),List.of());
        var textPreview=reports.preview(textConfig,ACTOR);
        var textVariable=((List<Map<String,Object>>)((Map<?,?>)textPreview.get("display_result")).get("variables")).getFirst();
        assertThat(((Map<?,?>)textVariable.get("text_counts")).get("matched")).isEqualTo(3);
        assertThat(CanonicalJson.json(textPreview)).doesNotContain("<script>","Texto diferente");
        String textReport=reports.generateCustomized(textConfig,CanonicalJson.hash(textPreview),ACTOR);
        String legacyTextReport=reports.generateCustomized(textConfig,CanonicalJson.hash(textPreview),ACTOR);
        var legacyText=json(CanonicalJson.json(textPreview));legacyText.remove("text_projection_version");for(var variable: variables((Map<String,Object>)legacyText.get("display_result"))){variable.remove("text_available");variable.remove("sensitive_text");}
        jdbc.update("UPDATE generated_report SET content_json=?,content_hash=? WHERE id=?",CanonicalJson.json(legacyText),CanonicalJson.hash(legacyText),legacyTextReport);assertThat(reports.get(legacyTextReport)).isNotEmpty();
        var originalConfig=new ReportCustomization.Configuration(textAnalysis,"Textos ficticios","",true,true,true,"",List.of(new ReportCustomization.Question("comentario",true,"Opinión libre","",List.of("text-content"))),List.of());
        var originalPreview=reports.preview(originalConfig,ACTOR);
        assertThat(CanonicalJson.json(originalPreview)).contains("Texto diferente");
        String originalReport=reports.generateCustomized(originalConfig,CanonicalJson.hash(originalPreview),ACTOR);
        mvc.perform(get("/admin/reportes/"+originalReport)).andExpect(status().isOk()).andExpect(content().string(containsString("&lt;script&gt;texto&lt;/script&gt;"))).andExpect(content().string(org.hamcrest.Matchers.not(containsString("<script>texto</script>"))));
        mvc.perform(get("/admin/diccionario").param("analysisId",textAnalysis).param("questionId","comentario")).andExpect(status().isOk()).andExpect(content().string(containsString("data-initial-terms"))).andExpect(content().string(containsString("Opinión libre")));
        mvc.perform(get("/admin/diccionario").param("analysisId",textAnalysis).param("questionId","otra")).andExpect(status().isBadRequest());
        mvc.perform(get("/admin/diccionario").param("analysisId",textAnalysis).param("questionId","comentario").with(anonymous())).andExpect(status().is3xxRedirection());
        var reportBrowser=java.nio.file.Path.of(".codex-tmp/report-text-browser");java.nio.file.Files.createDirectories(reportBrowser);
        java.nio.file.Files.writeString(reportBrowser.resolve("generator.html"),mvc.perform(get("/admin/reportes/nuevo").param("analysisId",textAnalysis)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.writeString(reportBrowser.resolve("preview.json"),mvc.perform(post("/admin/reportes/personalizar/vista-previa").with(csrf()).contentType("application/json").content(CanonicalJson.json(textConfig))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.writeString(reportBrowser.resolve("report.json"),CanonicalJson.json(textPreview));
        dictionaries.saveGlobal(1,"otro=otro",ACTOR);
        assertThat(CanonicalJson.hash(reports.get(textReport).get("content"))).isEqualTo(CanonicalJson.hash(textPreview));
        assertThat(CanonicalJson.hash(reports.get(originalReport).get("content"))).isEqualTo(CanonicalJson.hash(originalPreview));
        java.nio.file.Files.writeString(reportBrowser.resolve("report.html"),mvc.perform(get("/admin/reportes/"+textReport)).andExpect(status().isOk()).andExpect(content().string(containsString("Coincidencias en respuestas abiertas"))).andExpect(content().string(containsString("text-donut"))).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        mvc.perform(get(path(v)+"/respuestas-pregunta").session(session).param("frameId",token).param("questionId","otra")).andExpect(status().isBadRequest());
        mvc.perform(get(path(v)+"/respuestas-pregunta").param("frameId",token).param("questionId","comentario")).andExpect(status().isConflict());
        mvc.perform(get(path(v)+"/respuestas-pregunta").with(anonymous()).param("frameId",token).param("questionId","comentario")).andExpect(status().is3xxRedirection());
        String other=publish();response(other,"SI",2);var snapshot=results.load(slug(other),List.of(other),"","",ACTOR);assertThat(results.questionAnswers(snapshot,"contacto",ACTOR).get("groupable")).isEqualTo(false);
        var backup=deletion.prepare(slug(v),management.get(slug(v)).hash(),ACTOR);String deletedSlug=slug(v);deletion.delete(deletedSlug,backup.receipt().id(),backup.receipt().stateHash(),ACTOR);assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM question_text_dictionary WHERE version_id=?",Integer.class,v)).isZero();
    }
    @Test void renderSyntheticBrowserFixtures() throws Exception {
        String v=publish();response(v,"SI",2);var session=new MockHttpSession();
        var dir=java.nio.file.Path.of(".codex-tmp/workspace-results-browser");java.nio.file.Files.createDirectories(dir);
        var before=load(v,session,false);
        assertThat(before.get("html").toString()).contains("<th scope=\"row\">Mínimo</th>","<th scope=\"row\">Media</th>","<td>2.00</td>","Varianza muestral","Frecuencia absoluta (fi)","Marca de clase","Medidas de tendencia central","Medidas de dispersión","Medidas de posición","<th>Fórmula</th>","<th>Resultado</th>","Frecuencia relativa (hi)","Frecuencia acumulada (Fi)","Base de cálculo (n)").doesNotContain("<th>Interpretación</th>","Base menciones","Total de selecciones (m)");
        // CP-C3-24/27: cada pregunta muestra su sección (p. ej. «Emprendimiento propio») sobre el enunciado.
        assertThat(before.get("html").toString()).contains("class=\"result-question-section\"");
        String page=mvc.perform(get("/admin/espacio/"+slug(v)+"/resultados").session(session).param("version",publications.get(v).code())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        java.nio.file.Files.writeString(dir.resolve("total.html"),page);
        java.nio.file.Files.writeString(dir.resolve("before.json"),CanonicalJson.json(before));response(v,"NO_SABE",6);
        java.nio.file.Files.writeString(dir.resolve("after.json"),CanonicalJson.json(load(v,session,true)));
        java.nio.file.Files.writeString(dir.resolve("answers.json"),CanonicalJson.json(results.questionAnswers(results.load(slug(v),List.of(v),"","",ACTOR),"q1",ACTOR)));
    }
    @SuppressWarnings("unchecked") Map<String,Object> json(String body){return CanonicalJson.read(body,Map.class);}
    @SuppressWarnings("unchecked") List<Map<String,Object>> variables(Map<String,Object> result){return (List<Map<String,Object>>)result.get("variables");}
    Map<String,Object> result(Map<String,Object> payload){return (Map<String,Object>)payload.get("result");}
    Map<String,Object> load(String v,MockHttpSession session,boolean refresh)throws Exception{return json(mvc.perform(get(path(v)+"/datos").session(session).param("version",publications.get(v).code()).param("refresh",String.valueOf(refresh))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));}
    @Test void totalIncludesEveryOriginKeepsStrataNoSabeCoverageAndDeclaredNumbers(){String v=publish();String first=response(v,"SI",2);wrangling.classify(first,"REAL","Origen ficticio revisado",ACTOR);String second=response(v,"NO_SABE",4);wrangling.classify(second,"SINTETICO","Prueba",ACTOR);response(v,"SI",6);
        var frame=results.load(slug(v),List.of(v),"","",ACTOR);assertThat(frame.result().get("submission_count")).isEqualTo(3);assertThat((List<?>)frame.result().get("strata")).hasSize(3);
        var contact=variables(frame.result()).stream().filter(q->q.get("question_id").equals("contacto")).findFirst().orElseThrow();assertThat(contact.get("coverage_only")).isEqualTo(true);assertThat(((List<?>)contact.get("distribution"))).hasSize(3);
        assertThat(CanonicalJson.json(frame)).doesNotContain("contacto-privado@example.test");var numeric=variables(frame.result()).stream().filter(q->q.get("question_id").equals("duracion")).findFirst().orElseThrow();assertThat(((Map<?,?>)numeric.get("numeric")).get("mean")).isEqualTo(4.0);
        assertThat(variables(frame.result()).getFirst().toString()).contains("NO_SABE");assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_result_cut",Integer.class)).isZero();
    }
    @Test void sameSessionRetainsTheLoadUntilExplicitRefreshAndNewSessionSeesNewData()throws Exception{String v=publish();response(v,"SI",2);var session=new MockHttpSession();var first=load(v,session,false);response(v,"SI",3);
        var cached=load(v,session,false);assertThat(cached.get("frameId")).isEqualTo(first.get("frameId"));assertThat(result(cached).get("submission_count")).isEqualTo(1);
        var refreshed=load(v,session,true);assertThat(result(refreshed).get("submission_count")).isEqualTo(2);assertThat(refreshed.get("frameId")).isNotEqualTo(first.get("frameId"));
        response(v,"SI",4);assertThat(result(load(v,session,false)).get("submission_count")).isEqualTo(2);assertThat(result(load(v,new MockHttpSession(),false)).get("submission_count")).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_preparation_run",Integer.class)).isZero();
    }
    @Test void inclusiveDatesUseReceptionInBoliviaAndNotTheExternalSourceDate(){String v=publish();String id=response(v,"SI",1);LocalDate day=jdbc.queryForObject("SELECT submitted_at FROM survey_response WHERE id=?",OffsetDateTime.class,id).atZoneSameInstant(ZoneId.of("America/La_Paz")).toLocalDate();
        assertThat(results.load(slug(v),List.of(v),day.toString(),day.toString(),ACTOR).result().get("submission_count")).isEqualTo(1);assertThat(results.load(slug(v),List.of(v),day.plusDays(1).toString(),"",ACTOR).result().get("submission_count")).isEqualTo(0);
        assertThatThrownBy(()->results.load(slug(v),List.of(v),day.plusDays(1).toString(),day.toString(),ACTOR)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void multiVersionCutsMergeExactQuestionsAndSeparateChangedScalesAndUnits(){String first=publish();response(first,"SI",2);String next=publications.successor(first,ACTOR);var draft=drafts.get(next);var item=draft.items().getFirst();var q=item.question();var options=new ArrayList<>(q.options());options.add(new Question.Option("OTRA","Otra"));drafts.question(next,0,item.sectionId(),new Question(q.id(),q.section(),q.label(),q.type(),q.required(),options,q.dependsOn(),q.dependsValue(),0,1,q.hint(),null,null),false,ACTOR);publications.publish(next,1,ACTOR);configure(next,"horas");response(next,"OTRA",8);
        var frame=results.load(slug(first),List.of(first,next),"","",ACTOR);var vars=variables(frame.result());assertThat(frame.result().get("submission_count")).isEqualTo(2);assertThat(vars).hasSize(6);
        assertThat(vars.stream().filter(v->v.get("label").equals("Pregunta 1"))).hasSize(2).allSatisfy(v->assertThat(v.get("total")).isEqualTo(1));assertThat(vars.stream().filter(v->v.get("label").equals("Duración"))).hasSize(2);
        assertThat(vars.stream().filter(v->v.get("label").equals("Pregunta 2"))).singleElement().satisfies(v->assertThat(v.get("total")).isEqualTo(2));
        var firstOnly=results.load(slug(first),List.of(first),"","",ACTOR);assertThat(firstOnly.result().get("submission_count")).isEqualTo(1);assertThatThrownBy(()->results.load(slug(first),List.of(first,publish()),"","",ACTOR)).isInstanceOf(IllegalArgumentException.class);
    }
    /** Las preguntas oficiales llegan con un nombre corto por título; la pregunta completa sigue a la vista y los datos no cambian. */
    @Test @SuppressWarnings("unchecked") void officialQuestionsOfferAShortTitleInResultsRelationsAndReports()throws Exception{
        String size="Tamaño de la organización",hired="¿La organización ha contratado Ingenieros de la carrera de Sistemas en los últimos 5 años?",name="Contratación de ingenieros de Sistemas (últimos 5 años)";
        String level="¿Qué nivel de formación académica o actualización profesional, demanda su organización para contratar nuevos profesionales del área?";
        String v=drafts.create("Empleadores ficticios","Datos ficticios",ACTOR);drafts.section(v,0,null,"Datos",ACTOR);String section=drafts.get(v).sections().getFirst().id();int revision=1;
        var options=List.of(new Question.Option("SI","Sí"),new Question.Option("NO","No"));
        for(var q:List.of(Map.entry("a",size),Map.entry("b",hired),Map.entry("c",level),Map.entry("d","Pregunta propia")))
            drafts.question(v,revision++,section,new Question(q.getKey(),"Datos",q.getValue(),"radio",false,options,null,null,0,1,"",null,null),true,ACTOR);
        publications.publish(v,revision,ACTOR);
        for(int i=0;i<24;i++){var values=new LinkedMultiValueMap<String,String>();values.set("consent","SI");for(String id:List.of("a","b","c","d"))values.set(id,(i/(id.charAt(0)-'a'+1))%2==0?"SI":"NO");
            responses.savePublished(v,UUID.randomUUID().toString(),validator.validate(publications.get(v).content().definition(),values));}
        var session=new MockHttpSession();var data=load(v,session,false);String frame=data.get("frameId").toString(),html=data.get("html").toString();
        assertThat(html).contains("<h3>"+name+"</h3>",hired,"<h3>Pregunta propia</h3>","Tabla de frecuencias: "+name,"PERFIL_DESCRIPTIVO_V1 · "+name);
        // La pregunta se repite debajo solo cuando el nombre es distinto.
        assertThat(html.split("data-original-question",-1)).hasSize(5);assertThat(html.split("hidden=\"hidden\">",-1).length-1).isEqualTo(2);
        assertThat((List<Map<String,Object>>)result(data).get("variables")).extracting(q->q.get("label")).containsExactly(size,hired,level,"Pregunta propia");
        mvc.perform(get(path(v)).session(session).param("version",publications.get(v).code())).andExpect(status().isOk()).andExpect(content().string(containsString("id=\"variable-names\"")));

        var map=json(mvc.perform(get(path(v)+"/consulta/asociaciones").session(session).param("frameId",frame)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat((List<Map<String,Object>>)map.get("questions")).extracting(q->q.get("label"),q->q.get("question")).contains(tuple(name,hired),tuple("Pregunta propia","Pregunta propia"));

        // Sin título enviado va el nombre corto; un título propio se respeta y uno borrado vuelve a la pregunta.
        var url=json(mvc.perform(post(path(v)+"/reporte-total").session(session).with(csrf()).header("Accept","application/json").param("version",publications.get(v).code()).param("frameId",frame)
                .param("representations","{\"b\":[\"table\"],\"c\":{\"title\":\"  \",\"representations\":[\"table\"]},\"d\":{\"title\":\"Título propio\",\"representations\":[\"table\"]}}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("url").toString();
        String analysis=url.substring(url.indexOf("analysisId=")+11);
        var config=((Map<String,ReportCustomization.Configuration>)session.getAttribute("workspaceReportPreferences")).get(analysis);
        assertThat(config.questions()).extracting(ReportCustomization.Question::title).containsExactly(size,name,level,"Título propio");
        assertThat(ReportCustomization.defaults(analyses.get(analysis),List.of()).questions()).extracting(ReportCustomization.Question::title).containsExactly(size,name,"Nivel de formación demandado","Pregunta propia");

        String cross=crosses.create(analyses.get(analysis).get("preparation_id").toString(),new GenericCrossService.Spec("b","c",.05,false,"","",false),ACTOR);
        var tabulation=new ReportCustomization.Advanced("tabulation",List.of("a","b","c"),"Tabulación ficticia","",true);
        var full=new ReportCustomization.Configuration(analysis,"Reporte ficticio","",true,true,true,"",config.questions(),List.of(cross),List.of(),List.of(tabulation));
        var preview=reports.preview(full,ACTOR);String saved=reports.generateCustomized(full,CanonicalJson.hash(preview),ACTOR);
        // Lo congelado conserva la pregunta: los nombres se ponen al mostrar.
        assertThat(CanonicalJson.json(reports.get(saved).get("content"))).contains("\"row_label\":\""+hired+"\"").doesNotContain("question_lines");
        String page=mvc.perform(get("/admin/reportes/"+saved)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(page).contains("<h3>"+name+"</h3>","<h3>"+name+" × Nivel de formación demandado</h3>",name+": "+hired,"<caption>"+name+" por Nivel de formación demandado</caption>","Variables: "+name+" × Nivel de formación demandado","<th scope=\"col\">"+name+"</th>","Frecuencia observada · Nivel de formación demandado: Sí","<h3>Título propio</h3>");
        var word=new StringBuilder();try(var zip=new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(mvc.perform(get("/admin/reportes/"+saved+"/reporte.docx")).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()))){
            for(java.util.zip.ZipEntry entry;(entry=zip.getNextEntry())!=null;)if(entry.getName().equals("word/document.xml"))word.append(new String(zip.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
        assertThat(word.toString()).contains("Pregunta: "+hired,name+" × Nivel de formación demandado",name+": "+hired);
        String csv=new String(mvc.perform(get("/admin/reportes/"+saved+"/resultados.csv")).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray(),java.nio.charset.StandardCharsets.UTF_8);
        assertThat(csv).contains(name,hired,"pregunta_filas");
        mvc.perform(get("/admin/reportes/"+saved+"/resultados.xlsx")).andExpect(status().isOk());
    }
    @Test void totalReportUsesDisplayedSnapshotAndMultipleRepresentationsWithoutCreatingACut()throws Exception{String v=publish();response(v,"SI",2);var session=new MockHttpSession();var displayed=load(v,session,false);response(v,"SI",3);
        assertThat(result(load(v,session,true)).get("submission_count")).isEqualTo(2);
        var result=mvc.perform(post(path(v)+"/reporte-total").session(session).with(csrf()).param("version",publications.get(v).code()).param("frameId",displayed.get("frameId").toString()).param("representations","{\"q1\":[\"table\",\"columns\",\"pie\"]}"))
                .andExpect(status().is3xxRedirection()).andReturn();String url=result.getResponse().getRedirectedUrl(),analysisId=url.substring(url.indexOf("analysisId=")+11);assertThat(((Map<?,?>)analyses.get(analysisId).get("result")).get("submission_count")).isEqualTo(1);assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_result_cut",Integer.class)).isZero();
        var generated=mvc.perform(get(url).session(session)).andExpect(status().isOk()).andExpect(content().string(containsString("report-customizer"))).andReturn();assertThat(generated.getResponse().getContentAsString()).contains("pie");
        @SuppressWarnings("unchecked") var prefs=(Map<String,ReportCustomization.Configuration>)session.getAttribute("workspaceReportPreferences");var config=prefs.get(analysisId);var preview=reports.preview(config,ACTOR);String saved=reports.generateCustomized(config,CanonicalJson.hash(preview),ACTOR);assertThat(reports.get(saved)).isNotEmpty();
    }
    @Test void cutCanBeRefreshedAsANewCutAndDeletedWithItsProductsWithoutDeletingAnswers()throws Exception{String v=publish();String original=response(v,"SI",2);var session=new MockHttpSession();var displayed=load(v,session,false);var posted=mvc.perform(post(path(v)+"/cortes").session(session).with(csrf()).param("frameId",displayed.get("frameId").toString()).param("name","Periodo ficticio")).andExpect(status().isOk()).andReturn();String cutUrl=json(posted.getResponse().getContentAsString()).get("url").toString(),cutId=cutUrl.substring(cutUrl.lastIndexOf('/')+1);
        mvc.perform(get(cutUrl)).andExpect(status().isOk()).andExpect(content().string(containsString("Eliminar corte")));var saved=results.cut(slug(v),cutId);response(v,"SI",3);
        var frozen=json(mvc.perform(get(path(v)+"/datos").session(session).param("version",publications.get(v).code()).param("cutId",cutId)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());assertThat(result(frozen).get("submission_count")).isEqualTo(1);
        var refreshed=json(mvc.perform(get(path(v)+"/datos").session(session).param("version",publications.get(v).code()).param("cutId",cutId).param("refresh","true")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());assertThat(result(refreshed).get("submission_count")).isEqualTo(2);assertThat(results.cut(slug(v),cutId).snapshot().result().get("submission_count")).isEqualTo(1);
        String newId=results.save(results.load(slug(v),List.of(v),"","",ACTOR),"Actualizado",ACTOR);assertThat(newId).isNotEqualTo(cutId);
        String analysis=results.materialize(saved.snapshot(),ACTOR),cross=crosses.create(saved.snapshot().id(),new GenericCrossService.Spec("q1","q2",.05,false,"","",false),ACTOR);String report=reports.generateDirect(analysis,"Informe ficticio",List.of(cross),"",ACTOR);
        var state=results.cutState(slug(v),cutId);assertThat(state.reports()).isEqualTo(1);mvc.perform(post(path(v)+"/cortes/"+cutId+"/eliminar").with(csrf()).param("expectedHash",state.hash())).andExpect(status().isBadRequest());
        mvc.perform(post(path(v)+"/cortes/"+cutId+"/eliminar").with(csrf()).param("expectedHash",state.hash()).param("confirm","true")).andExpect(status().is3xxRedirection());assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM generated_report WHERE id=?",Integer.class,report)).isZero();assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_response WHERE id=?",Integer.class,original)).isEqualTo(1);assertThat(results.cut(slug(v),newId)).isNotNull();
    }
    @Test void cutDeletionRejectsChangedProductsAndTotalsCannotDeclareIndependence(){String v=publish();response(v,"SI",2);var f=results.load(slug(v),List.of(v),"","",ACTOR);String cut=results.save(f,"Corte",ACTOR);var state=results.cutState(slug(v),cut);String analysis=results.materialize(f,ACTOR);reports.generateDirect(analysis,"Nuevo producto",List.of(),"",ACTOR);
        assertThatThrownBy(()->results.deleteCut(slug(v),cut,state.hash(),ACTOR)).isInstanceOf(ResponseStatusException.class);assertThat(results.cut(slug(v),cut)).isNotNull();assertThatThrownBy(()->crosses.create(f.id(),new GenericCrossService.Spec("q1","q2",.05,true,"Un envío","No acredita independencia",false),ACTOR)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void allVersionsCutIncludesNewPublicationsOnlyWhenExplicitlyRefreshed()throws Exception{String first=publish();response(first,"SI",1);String second=publications.successor(first,ACTOR);publications.publish(second,0,ACTOR);configure(second,"meses");response(second,"SI",2);String cut=results.save(results.load(slug(first),List.of(first,second),"","",ACTOR,true),"Todas",ACTOR);String third=publications.successor(second,ACTOR);publications.publish(third,0,ACTOR);configure(third,"meses");response(third,"SI",3);var session=new MockHttpSession();var frozen=json(mvc.perform(get(path(first)+"/datos").session(session).param("version","v1").param("cutId",cut)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());assertThat(result(frozen).get("submission_count")).isEqualTo(2);var updated=json(mvc.perform(get(path(first)+"/datos").session(session).param("version","v1").param("cutId",cut).param("refresh","true")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());assertThat(result(updated).get("submission_count")).isEqualTo(3);assertThat(results.cut(slug(first),cut).snapshot().result().get("submission_count")).isEqualTo(2);}
    @Test void surveyBackupIncludesNewCutsAndCompleteDeletionHandlesTheirForeignKeys(){String v=publish(),slug=slug(v);response(v,"SI",2);String cut=results.save(results.load(slug,List.of(v),"","",ACTOR),"Corte para respaldo",ACTOR);var backup=deletion.prepare(slug,management.get(slug).hash(),ACTOR);deletion.delete(slug,backup.receipt().id(),backup.receipt().stateHash(),ACTOR);assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_result_cut WHERE id=?",Integer.class,cut)).isZero();assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey WHERE slug=?",Integer.class,slug)).isZero();}
    @Test void eachSuccessfulLoginClearsThePreviousLoadsEvenIfTheSessionAttributesWereMigrated()throws Exception{String v=publish();response(v,"SI",2);var session=new MockHttpSession();load(v,session,false);assertThat(session.getAttribute("workspaceResultsCache")).isNotNull();response(v,"SI",3);jdbc.update("DELETE FROM administrator");administrators.register("session.admin","Clave-ficticia-2026");var logged=mvc.perform(post("/login").session(session).with(anonymous()).with(csrf()).param("username","session.admin").param("password","Clave-ficticia-2026")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/admin")).andReturn();var fresh=(MockHttpSession)logged.getRequest().getSession(false);assertThat(fresh.getAttribute("workspaceResultsCache")).isNull();assertThat(result(load(v,fresh,false)).get("submission_count")).isEqualTo(2);}
    @Test void invalidReportRepresentationsAreRejectedBeforePersistingAnyProducts()throws Exception{String v=publish();response(v,"SI",2);var session=new MockHttpSession();var data=load(v,session,false);mvc.perform(post(path(v)+"/reporte-total").session(session).with(csrf()).param("version",publications.get(v).code()).param("frameId",data.get("frameId").toString()).param("representations","{\"q1\":[\"scatter\"]}")).andExpect(status().isBadRequest());assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_preparation_run",Integer.class)).isZero();}
    @Test void navigationUnifiesResultsAndProtectedActionsRequireAdminAndCsrf()throws Exception{String v=publish();response(v,"SI",2);var page=mvc.perform(get(path(v)).param("version",publications.get(v).code())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);assertThat(page).contains("Actualizar todos","Ver envíos","Reporte del total actual").doesNotContain("Reportes y plantillas","Actualización automática");mvc.perform(get(path(v)+"/cortes/nuevo").param("version",publications.get(v).code()).param("allVersions","true")).andExpect(status().isOk());
        mvc.perform(get(path(v)+"/datos").param("version",publications.get(v).code()).with(anonymous())).andExpect(status().is3xxRedirection());mvc.perform(get(path(v)+"/datos").param("version",publications.get(v).code()).with(user("viewer").roles("USER"))).andExpect(status().isForbidden());
        for(String endpoint:List.of("/cortes","/reporte-total","/cortes/fake/eliminar"))mvc.perform(post(path(v)+endpoint).param("frameId","fake").param("version",publications.get(v).code())).andExpect(status().isForbidden());
    }
}

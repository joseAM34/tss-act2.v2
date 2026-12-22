package bo.edu.umss.mercado;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.response.SurveyResponseRepository;
import bo.edu.umss.mercado.simulation.GeneratorSettings;
import bo.edu.umss.mercado.simulation.ResponseSimulationService;
import bo.edu.umss.mercado.statistics.WorkspaceResultsService;
import bo.edu.umss.mercado.survey.*;
import bo.edu.umss.mercado.wrangling.WranglingService;
import java.nio.charset.StandardCharsets;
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
import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.datasource.url=${TEST_DATABASE_URL:jdbc:h2:mem:response-simulation-tests;MODE=PostgreSQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${TEST_DATABASE_USERNAME:sa}","spring.datasource.password=${TEST_DATABASE_PASSWORD:}"})
@AutoConfigureMockMvc @ActiveProfiles("test") @WithMockUser(username="simulation-admin",roles="ADMIN") @Transactional
class ResponseSimulationIntegrationTest {
    static final String ACTOR="simulation-admin";
    @Autowired ResponseSimulationService simulations;
    @Autowired WorkspaceResultsService results;
    @Autowired DraftSurveyService drafts;
    @Autowired SurveyPublicationService publications;
    @Autowired SurveyResponseRepository responses;
    @Autowired SurveyWorkspaceService workspaces;
    @Autowired WranglingService wrangling;
    @Autowired SurveyManagementService management;
    @Autowired SurveyDeletionService deletion;
    @Autowired bo.edu.umss.mercado.response.DuplicateReviewService duplicates;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;

    /** Encuesta ficticia con un salto: «sector» solo si trabaja y «motivo» (texto obligatorio) solo si no trabaja. */
    String publish(){
        String v=drafts.create("Simulación de prueba","Datos ficticios",ACTOR);drafts.section(v,0,null,"Datos",ACTOR);
        String section=drafts.get(v).sections().getFirst().id();
        var yesNo=List.of(new Question.Option("SI","Sí"),new Question.Option("NO","No"));
        var questions=List.of(
                new Question("trabaja","Datos","¿Trabaja?","radio",true,yesNo,null,null,0,1,"",null,null),
                new Question("sector","Datos","Sector","radio",true,List.of(new Question.Option("PUB","Público"),new Question.Option("PRI","Privado"),new Question.Option("ONG","ONG")),"trabaja","SI",0,1,"",null,null),
                new Question("motivo","Datos","Motivo","text",true,List.of(),"trabaja","NO",0,1,"",null,null),
                new Question("herramientas","Datos","Herramientas","checkbox",false,List.of(new Question.Option("X","X"),new Question.Option("Y","Y"),new Question.Option("Z","Z")),null,null,1,2,"",null,null),
                new Question("edad","Datos","Edad","number",true,List.of(),null,null,0,1,"",18,60),
                new Question("comentario","Datos","Comentario","textarea",false,List.of(),null,null,0,1,"",null,null));
        for(int i=0;i<questions.size();i++)drafts.question(v,i+1,section,questions.get(i),true,ACTOR);
        publications.publish(v,questions.size()+1,ACTOR);return v;
    }
    String slug(String v){return publications.get(v).slug();}
    String code(String v){return publications.get(v).code();}
    String base(String v){return "/admin/espacio/"+slug(v)+"/simular";}
    String simulate(String v,int count,GeneratorSettings settings){return simulations.simulate(slug(v),v,UUID.randomUUID().toString(),count,settings,ACTOR);}
    List<String> members(String batch){return jdbc.queryForList("SELECT response_id FROM response_simulation_member WHERE simulation_id=? ORDER BY position",String.class,batch);}
    Map<String,List<String>> answers(String response){
        var answers=new TreeMap<String,List<String>>();
        jdbc.query("SELECT question_id,answer_value FROM survey_answer WHERE response_id=? ORDER BY question_index,item_index",
                rs->{answers.computeIfAbsent(rs.getString(1),k->new ArrayList<>()).add(rs.getString(2));},response);
        return answers;
    }
    String realResponse(String v,String work){
        var submitted=new LinkedMultiValueMap<String,String>();submitted.add("trabaja",work);submitted.add(work.equals("SI")?"sector":"motivo",work.equals("SI")?"PUB":"Sin oferta");
        submitted.add("herramientas","X");submitted.add("edad","30");submitted.add("consent","SI");
        var validation=new SurveyValidator().validate(publications.get(v).content().definition(),submitted);assertThat(validation.errors()).isEmpty();
        return responses.savePublic(v,UUID.randomUUID().toString(),validation);
    }

    @Test void tabGeneratesSubmissionsThatFollowSkipsAndAreClassifiedSynthetic() throws Exception {
        String v=publish();
        mvc.perform(get(base(v)).param("version",code(v))).andExpect(status().isOk())
                .andExpect(content().string(containsString("Generar envíos simulados")))
                .andExpect(content().string(containsString("/js/workspace-simulation.js")))
                .andExpect(content().string(containsString("value=\"16384\"")))
                .andExpect(content().string(containsString("Aún no hay lotes simulados.")))
                .andExpect(content().string(containsString(">Simular</a>")));
        String request=UUID.randomUUID().toString();
        mvc.perform(post(base(v)).with(csrf()).param("version",code(v)).param("requestId",request).param("count","40")
                .param("generator","MIXTO").param("seed","23").param("multiplier","21").param("increment","13").param("modulus","16384"))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl(base(v)+"?version="+code(v)))
                .andExpect(flash().attribute("simulationMessage",containsString("Se generaron 40 envíos simulados con Mixto: X₀ = 23")));
        var batch=jdbc.queryForMap("SELECT * FROM response_simulation WHERE id=?",request);
        assertThat(batch).containsEntry("GENERATOR","MIXTO").containsEntry("REQUESTED_COUNT",40).containsEntry("CREATED_COUNT",40).containsEntry("ACTOR",ACTOR);
        assertThat(((Number)batch.get("NUMBERS_USED")).longValue()).isGreaterThanOrEqualTo(40*4);
        var ids=members(request);
        assertThat(ids).hasSize(40).doesNotHaveDuplicates();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_response WHERE publication_version_id=?",Integer.class,v)).isEqualTo(40);
        var seen=new HashSet<String>();
        for(String id:ids){
            assertThat(wrangling.origin(id)).isEqualTo("SINTETICO");
            var a=answers(id);String work=a.get("trabaja").getFirst();seen.add(work);
            assertThat(a.containsKey("sector")).isEqualTo(work.equals("SI"));
            assertThat(a.get("motivo")).isEqualTo(work.equals("NO")?List.of("Respuesta simulada"):null);
            assertThat(a.get("herramientas")).hasSizeBetween(1,2).doesNotHaveDuplicates();
            assertThat(Integer.parseInt(a.get("edad").getFirst())).isBetween(18,60);
            assertThat(a).doesNotContainKey("comentario");
            assertThat(jdbc.queryForObject("SELECT answer_state FROM survey_question_state WHERE response_id=? AND question_id=?",String.class,id,work.equals("SI")?"motivo":"sector")).isEqualTo("NO_APLICA");
        }
        assertThat(seen).containsExactlyInAnyOrder("SI","NO");
        assertThat(jdbc.queryForObject("SELECT reason FROM wrangling_origin_classification WHERE response_id=?",String.class,ids.getFirst()))
                .contains("lote "+request).contains("Mixto: X₀ = 23, a = 21, c = 13, m = 16384").contains("probabilidades iguales");
        var w=workspaces.open(slug(v),code(v));assertThat(workspaces.counts(w).synthetic()).isEqualTo(40);
        mvc.perform(get(base(v)).param("version",code(v))).andExpect(status().isOk())
                .andExpect(content().string(containsString("Mixto: X₀ = 23, a = 21, c = 13, m = 16384")))
                .andExpect(content().string(containsString("Confirmo eliminar los 40 envíos de este lote.")));
        // El mismo formulario enviado otra vez no crea otro lote.
        mvc.perform(post(base(v)).with(csrf()).param("version",code(v)).param("requestId",request).param("count","40")
                .param("generator","MIXTO").param("seed","23").param("multiplier","21").param("increment","13").param("modulus","16384"))
                .andExpect(status().is3xxRedirection());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_response WHERE publication_version_id=?",Integer.class,v)).isEqualTo(40);
    }

    @Test void sameGeneratorAndParametersReproduceTheSameSubmissions(){
        String v=publish();
        var first=members(simulate(v,15,GeneratorSettings.multiplicative(1,11,1009)));
        var second=members(simulate(v,15,GeneratorSettings.multiplicative(1,11,1009)));
        for(int i=0;i<15;i++)assertThat(answers(second.get(i))).isEqualTo(answers(first.get(i)));
        var other=members(simulate(v,15,GeneratorSettings.random(7,false)));
        assertThat(other.stream().map(this::answers).toList()).isNotEqualTo(first.stream().map(this::answers).toList());
    }

    @Test void randomWithoutSeedRecordsTheAssignedSeed() throws Exception {
        String v=publish();String request=UUID.randomUUID().toString();
        mvc.perform(post(base(v)).with(csrf()).param("version",code(v)).param("requestId",request).param("count","3").param("generator","RANDOM").param("seed",""))
                .andExpect(status().is3xxRedirection()).andExpect(flash().attribute("simulationMessage",containsString("asignada por el servidor")));
        var batch=jdbc.queryForMap("SELECT seed,seed_assigned,multiplier_a,modulus_m FROM response_simulation WHERE id=?",request);
        assertThat(batch.get("SEED_ASSIGNED")).isEqualTo(true);assertThat(batch.get("MULTIPLIER_A")).isNull();assertThat(batch.get("MODULUS_M")).isNull();
        long seed=((Number)batch.get("SEED")).longValue();
        var again=members(simulate(v,3,GeneratorSettings.random(seed,false)));
        var first=members(request);
        for(int i=0;i<3;i++)assertThat(answers(again.get(i))).isEqualTo(answers(first.get(i)));
    }

    @Test void requiresAdminAndCsrfAndValidatesOnTheServer() throws Exception {
        String v=publish();
        var valid=post(base(v)).param("version",code(v)).param("requestId",UUID.randomUUID().toString()).param("count","5").param("generator","RANDOM").param("seed","1");
        mvc.perform(valid).andExpect(status().isForbidden());
        mvc.perform(post(base(v)).with(csrf()).with(user("viewer").roles("USER")).param("version",code(v)).param("requestId",UUID.randomUUID().toString())
                .param("count","5").param("generator","RANDOM").param("seed","1")).andExpect(status().isForbidden());
        mvc.perform(get(base(v)).param("version",code(v)).with(anonymous())).andExpect(status().is3xxRedirection());
        for(var invalid:List.of(
                Map.of("count","0","generator","RANDOM","seed","1","expected","entre 1 y 500"),
                Map.of("count","501","generator","RANDOM","seed","1","expected","entre 1 y 500"),
                Map.of("count","cinco","generator","RANDOM","seed","1","expected","cantidad de envíos"),
                Map.of("count","5","generator","OTRO","seed","1","expected","generador"),
                Map.of("count","5","generator","MULTIPLICATIVO","seed","0","expected","no puede ser 0"))){
            var request=post(base(v)).with(csrf()).param("version",code(v)).param("requestId",UUID.randomUUID().toString())
                    .param("count",invalid.get("count")).param("generator",invalid.get("generator")).param("seed",invalid.get("seed"))
                    .param("multiplier","11").param("modulus","1009");
            mvc.perform(request).andExpect(status().is3xxRedirection())
                    .andExpect(flash().attribute("simulationError",containsString(invalid.get("expected"))))
                    .andExpect(flash().attribute("simulationForm",org.hamcrest.Matchers.hasEntry("count",invalid.get("count"))));
        }
        mvc.perform(post(base(v)).with(csrf()).param("version",code(v)).param("requestId","no-es-un-uuid").param("count","5").param("generator","RANDOM").param("seed","1"))
                .andExpect(flash().attribute("simulationError",containsString("Vuelve a abrir")));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_response WHERE publication_version_id=?",Integer.class,v)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM response_simulation WHERE version_id=?",Integer.class,v)).isZero();
    }

    @Test void closedVersionsAndTheOriginalQuestionnaireDoNotAcceptSimulation() throws Exception {
        String v=publish();String batch=simulate(v,2,GeneratorSettings.random(3,false));
        publications.close(v,publications.get(v).revision(),ACTOR);
        mvc.perform(post(base(v)).with(csrf()).param("version",code(v)).param("requestId",UUID.randomUUID().toString()).param("count","5").param("generator","RANDOM").param("seed","1"))
                .andExpect(status().isGone());
        mvc.perform(get(base(v)).param("version",code(v))).andExpect(status().isOk())
                .andExpect(content().string(containsString("Esta versión está cerrada")))
                .andExpect(content().string(not(containsString("Generar envíos simulados</button>"))));
        // Los lotes de una versión cerrada todavía pueden eliminarse.
        mvc.perform(post(base(v)+"/"+batch+"/eliminar").with(csrf()).param("version",code(v)).param("confirm","true"))
                .andExpect(flash().attribute("simulationMessage","Se eliminaron 2 envíos simulados del lote."));
        mvc.perform(post("/admin/espacio/titulados/simular").with(csrf()).param("version","").param("count","5").param("generator","RANDOM"))
                .andExpect(status().isConflict());
        mvc.perform(get("/admin/espacio/titulados/simular")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Simulación en una encuesta editable")));
    }

    @Test void deletingABatchRemovesOnlyItsSubmissionsAndKeepsTheRecord() throws Exception {
        String v=publish();String real=realResponse(v,"SI");
        String keep=simulate(v,4,GeneratorSettings.random(11,false)),remove=simulate(v,6,GeneratorSettings.mixed(23,21,13,16384));
        var removed=members(remove);
        mvc.perform(post(base(v)+"/"+remove+"/eliminar").with(csrf()).param("version",code(v)))
                .andExpect(flash().attribute("simulationError",containsString("Marca la confirmación")));
        mvc.perform(post(base(v)+"/"+remove+"/eliminar").param("version",code(v)).param("confirm","true")).andExpect(status().isForbidden());
        assertThat(members(remove)).hasSize(6);
        mvc.perform(post(base(v)+"/"+remove+"/eliminar").with(csrf()).param("version",code(v)).param("confirm","true"))
                .andExpect(status().is3xxRedirection()).andExpect(flash().attribute("simulationMessage","Se eliminaron 6 envíos simulados del lote."));
        for(String id:removed){
            for(String table:List.of("survey_response","response_capture","survey_answer","survey_question_state","wrangling_origin_classification"))
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM "+table+" WHERE "+(table.equals("survey_response")?"id":"response_id")+"=?",Integer.class,id)).as(table).isZero();
        }
        assertThat(members(remove)).isEmpty();assertThat(members(keep)).hasSize(4);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_response WHERE id=?",Integer.class,real)).isEqualTo(1);
        var record=jdbc.queryForMap("SELECT deleted_by,deleted_count,created_count FROM response_simulation WHERE id=?",remove);
        assertThat(record).containsEntry("DELETED_BY",ACTOR).containsEntry("DELETED_COUNT",6).containsEntry("CREATED_COUNT",6);
        assertThat(simulations.delete(slug(v),remove,ACTOR)).isZero();
        mvc.perform(get(base(v)).param("version",code(v))).andExpect(content().string(containsString("Eliminado: 6 envíos, por "+ACTOR)));
        // Las respuestas que quedan siguen verificándose al cargar resultados.
        assertThat(results.load(slug(v),List.of(v),"","",ACTOR).result().get("submission_count")).isEqualTo(5);
        assertThatThrownBy(()->simulations.delete("otra-encuesta",keep,ACTOR)).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
    }

    @Test void aSavedCutThatIncludesTheBatchBlocksItsDeletionUntilTheCutIsDeleted(){
        String v=publish();String batch=simulate(v,3,GeneratorSettings.random(5,false));
        String cut=results.save(results.load(slug(v),List.of(v),"","",ACTOR),"Corte con simulados",ACTOR);
        assertThatThrownBy(()->simulations.delete(slug(v),batch,ACTOR)).hasMessageContaining("«Corte con simulados»");
        assertThat(members(batch)).hasSize(3);
        results.deleteCut(slug(v),cut,results.cutState(slug(v),cut).hash(),ACTOR);
        assertThat(simulations.delete(slug(v),batch,ACTOR)).isEqualTo(3);
    }

    @Test @SuppressWarnings("unchecked") void resultsCanIncludeExcludeOrIsolateSyntheticSubmissions() throws Exception {
        String v=publish();realResponse(v,"SI");realResponse(v,"NO");simulate(v,5,GeneratorSettings.random(21,false));
        var all=results.load(slug(v),List.of(v),"","",ACTOR);
        assertThat(all.result().get("submission_count")).isEqualTo(7);assertThat(all.logical().get("origin")).isEqualTo("TODOS");
        var withoutSynthetic=results.load(slug(v),List.of(v),"","",ACTOR,false,"SIN_SINTETICOS");
        assertThat(withoutSynthetic.result().get("submission_count")).isEqualTo(2);
        assertThat((List<Map<String,Object>>)withoutSynthetic.logical().get("members")).hasSize(2).allSatisfy(m->assertThat(m.get("origin")).isEqualTo("NO_DECLARADO"));
        var onlySynthetic=results.load(slug(v),List.of(v),"","",ACTOR,false,"SINTETICO");
        assertThat(onlySynthetic.result().get("submission_count")).isEqualTo(5);assertThat(onlySynthetic.result().get("origin")).isEqualTo("SINTETICO");
        assertThatThrownBy(()->results.load(slug(v),List.of(v),"","",ACTOR,false,"REAL")).isInstanceOf(IllegalArgumentException.class);

        String path="/admin/espacio/"+slug(v)+"/resultados";var session=new MockHttpSession();
        var data=CanonicalJson.read(mvc.perform(get(path+"/datos").session(session).param("version",code(v)).param("origin","SIN_SINTETICOS"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8),Map.class);
        assertThat(((Map<String,Object>)data.get("result")).get("submission_count")).isEqualTo(2);
        var total=CanonicalJson.read(mvc.perform(get(path+"/datos").session(session).param("version",code(v)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8),Map.class);
        assertThat(((Map<String,Object>)total.get("result")).get("submission_count")).isEqualTo(7);
        mvc.perform(get(path+"/datos").session(session).param("version",code(v)).param("origin","OTRO")).andExpect(status().isBadRequest());
        mvc.perform(get(path).param("version",code(v)).param("origen","SINTETICO")).andExpect(status().isOk())
                .andExpect(content().string(containsString("data-results-origin=\"SINTETICO\"")))
                .andExpect(content().string(containsString("<option value=\"SINTETICO\" selected=\"selected\">")));
        mvc.perform(get(path).param("version",code(v)).param("origen","OTRO")).andExpect(status().isBadRequest());
        // Un corte guardado conserva el filtro y lo muestra.
        String cut=results.save(withoutSynthetic,"Sin simulados",ACTOR);
        mvc.perform(get(path+"/cortes/"+cut)).andExpect(status().isOk())
                .andExpect(content().string(containsString("data-results-origin=\"SIN_SINTETICOS\"")))
                .andExpect(content().string(containsString("Envíos incluidos: sin sintéticos (excluye los simulados).")));
        var fromCut=CanonicalJson.read(mvc.perform(get(path+"/datos").session(new MockHttpSession()).param("version",code(v)).param("cutId",cut).param("refresh","true"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8),Map.class);
        assertThat(((Map<String,Object>)fromCut.get("result")).get("submission_count")).isEqualTo(2);
        mvc.perform(get(path+"/cortes/nuevo").param("version",code(v)).param("origin","SINTETICO")).andExpect(status().isOk())
                .andExpect(content().string(containsString("<option value=\"SINTETICO\" selected=\"selected\">")));
    }

    @Test void aPublicSubmissionIdenticalToASimulatedOneIsNotRejected(){
        String v=publish();String simulated=members(simulate(v,1,GeneratorSettings.random(8,false))).getFirst();
        var submitted=new LinkedMultiValueMap<String,String>();answers(simulated).forEach(submitted::put);submitted.set("consent","SI");
        var validation=new SurveyValidator().validate(publications.get(v).content().definition(),submitted);
        assertThat(validation.errors()).isEmpty();
        String id=responses.savePublic(v,UUID.randomUUID().toString(),validation);
        assertThat(id).isNotEqualTo(simulated);
        assertThat(duplicates.detect(id)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM response_duplicate_review",Integer.class)).isZero();
    }

    @Test void deletingTheSurveyAlsoDeletesItsSimulationBatches(){
        String v=publish();simulate(v,3,GeneratorSettings.random(4,false));String slug=slug(v);
        var backup=deletion.prepare(slug,management.get(slug).hash(),ACTOR);
        deletion.delete(slug,backup.receipt().id(),backup.receipt().stateHash(),ACTOR);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM response_simulation WHERE version_id=?",Integer.class,v)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM response_simulation_member",Integer.class)).isZero();
    }
}

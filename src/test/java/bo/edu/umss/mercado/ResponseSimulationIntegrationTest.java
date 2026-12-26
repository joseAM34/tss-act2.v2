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
    String realResponse(String v,String work){return realResponse(v,work,30);}
    String realResponse(String v,String work,int age){
        var submitted=new LinkedMultiValueMap<String,String>();submitted.add("trabaja",work);submitted.add(work.equals("SI")?"sector":"motivo",work.equals("SI")?"PUB":"Sin oferta");
        submitted.add("herramientas","X");submitted.add("edad",""+age);submitted.add("consent","SI");
        var validation=new SurveyValidator().validate(publications.get(v).content().definition(),submitted);assertThat(validation.errors()).isEmpty();
        return responses.savePublic(v,UUID.randomUUID().toString(),validation);
    }

    /** La vista previa muestra los mismos números que usa el lote, dice dónde se repiten y no guarda nada. */
    @Test void previewMatchesTheBatchAndSavesNothing() throws Exception {
        String v=publish();var settings=GeneratorSettings.multiplicative(1,11,1009);
        var preview=simulations.preview(slug(v),v,300,settings);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM response_simulation WHERE version_id=?",Integer.class,v)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_response WHERE publication_version_id=?",Integer.class,v)).isZero();
        assertThat(preview.starts()).hasSize(300).isSorted().startsWith(1L);
        assertThat(preview.numbers()).hasSize((int)preview.used());
        assertThat(preview.numbers()[0]).isEqualTo(0.0109);                       // 11 / 1009
        assertThat(preview.period()).isEqualTo(1008);assertThat(preview.repeatsFrom()).isEqualTo(1009);
        assertThat(preview.numbers()[1008]).isEqualTo(preview.numbers()[0]);
        long submission=preview.starts().stream().filter(start->start<=1009).count();
        assertThat(preview.summary()).contains("Los 300 envíos usarán "+preview.used()+" números r")
                .contains("se repite cada 1008 números: desde el número 1009 (envío "+submission+")");
        String batch=simulate(v,300,settings);
        var saved=jdbc.queryForMap("SELECT numbers_used,period_detected FROM response_simulation WHERE id=?",batch);
        assertThat(((Number)saved.get("NUMBERS_USED")).longValue()).isEqualTo(preview.used());
        assertThat(((Number)saved.get("PERIOD_DETECTED")).longValue()).isEqualTo(preview.period());

        // La bondad de ajuste cuenta exactamente las respuestas que guarda el lote.
        assertThat(preview.fit().getFirst().n()).isEqualTo(preview.used());
        var questions=publications.get(v).content().definition().questions().stream().filter(q->Set.of("radio","select").contains(q.type())&&q.options().size()>1).toList();
        assertThat(preview.fit()).hasSize(questions.size()+1);
        for(int i=0;i<questions.size();i++){
            var q=questions.get(i);var fit=preview.fit().get(i+1);
            assertThat(fit.observed()).containsExactlyElementsOf(q.options().stream().map(option->jdbc.queryForObject("SELECT COUNT(*) FROM survey_answer a JOIN response_simulation_member m ON m.response_id=a.response_id WHERE m.simulation_id=? AND a.question_id=? AND a.answer_value=?",Long.class,batch,q.id(),option.value())).toList());
        }
        assertThat(preview.fitSummary()).startsWith("De ").contains("No se comprueban las preguntas de selección múltiple");

        String url=base(v)+"/vista-previa";
        mvc.perform(get(url).param("version",code(v)).param("count","50").param("generator","MIXTO").param("seed","12345").param("multiplier","9301").param("increment","49297").param("modulus","233280"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                .andExpect(jsonPath("$.count").value(50)).andExpect(jsonPath("$.starts.length()").value(50))
                .andExpect(jsonPath("$.repeatsFrom").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.summary").value(containsString("La secuencia no se repite en este lote.")));
        mvc.perform(get(url).param("version",code(v)).param("count","2").param("generator","RANDOM").param("seed",""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.seed").isNumber());
        for(var invalid:List.of(Map.of("count","501","expected","entre 1 y 500"),Map.of("count","x","expected","cantidad de envíos")))
            mvc.perform(get(url).param("version",code(v)).param("count",invalid.get("count")).param("generator","RANDOM").param("seed","1"))
                    .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.error").value(containsString(invalid.get("expected"))));
        mvc.perform(get(url).param("version",code(v)).param("count","2").param("generator","RANDOM").with(anonymous())).andExpect(status().is3xxRedirection());
        mvc.perform(get(url).param("version",code(v)).param("count","2").param("generator","RANDOM").with(user("otro").roles("USER"))).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM response_simulation WHERE version_id=?",Integer.class,v)).isEqualTo(1);
    }

    /** Los escenarios parten de las respuestas recibidas, sin las simuladas, y no guardan nada. */
    @Test void scenariosStartFromReceivedAnswersAndSaveNothing() throws Exception {
        String v=publish(),url=base(v)+"/escenarios";
        mvc.perform(get(url).param("version",code(v))).andExpect(status().isOk()).andExpect(jsonPath("$.questions.length()").value(0));
        int age=20;for(String work:List.of("SI","SI","SI","NO"))realResponse(v,work,age++);
        simulate(v,20,GeneratorSettings.random(7,false));
        int saved=jdbc.queryForObject("SELECT COUNT(*) FROM survey_response WHERE publication_version_id=?",Integer.class,v);
        mvc.perform(get(url).param("version",code(v))).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                .andExpect(jsonPath("$.questions.length()").value(2))
                .andExpect(jsonPath("$.questions[0].id").value("trabaja")).andExpect(jsonPath("$.questions[0].n").value(4))
                .andExpect(jsonPath("$.questions[0].options[0].count").value(3)).andExpect(jsonPath("$.questions[0].options[0].percentage").value(75.0))
                .andExpect(jsonPath("$.questions[1].id").value("sector")).andExpect(jsonPath("$.questions[1].n").value(3));
        // Una coma en el nombre no separa el valor; el porcentaje admite coma decimal.
        mvc.perform(get(url+"/calcular").param("version",code(v)).param("question","trabaja").param("count","100").param("generator","MIXTO")
                .param("seed","12345").param("multiplier","9301").param("increment","49297").param("modulus","233280")
                .param("name1","Crisis, versión 1").param("p1","20,5","79.5").param("name2","").param("p2","75","25"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                .andExpect(jsonPath("$.repetitions").value(1000)).andExpect(jsonPath("$.series.length()").value(3))
                .andExpect(jsonPath("$.series[0].name").value("Hoy")).andExpect(jsonPath("$.series[1].name").value("Crisis, versión 1"))
                .andExpect(jsonPath("$.series[1].outcomes[0].change").value("BAJA")).andExpect(jsonPath("$.series[1].outcomes[1].change").value("SUBE"))
                .andExpect(jsonPath("$.series[2].name").value("Escenario 2")).andExpect(jsonPath("$.series[2].outcomes[0].change").value("IGUAL"))
                .andExpect(jsonPath("$.examples.length()").value(10));
        for(var invalid:List.of(Map.of("p","10","question","trabaja","expected","deben sumar 100"),Map.of("p","x","question","trabaja","expected","Revisa los porcentajes"),Map.of("p","50","question","herramientas","expected","Elige una pregunta")))
            mvc.perform(get(url+"/calcular").param("version",code(v)).param("question",invalid.get("question")).param("count","10").param("generator","RANDOM").param("seed","1")
                    .param("p1",invalid.get("p"),"50")).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.error").value(containsString(invalid.get("expected"))));
        for(String path:List.of(url,url+"/calcular")){
            mvc.perform(get(path).param("version",code(v)).with(anonymous())).andExpect(status().is3xxRedirection());
            mvc.perform(get(path).param("version",code(v)).with(user("otro").roles("USER"))).andExpect(status().isForbidden());
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM survey_response WHERE publication_version_id=?",Integer.class,v)).isEqualTo(saved);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM response_simulation WHERE version_id=?",Integer.class,v)).isEqualTo(1);
    }

    /** Los ficticios importados sirven de «Hoy» cuando no hay recibidas; nunca se mezclan con ellas ni con lo simulado. */
    @Test void scenariosUseImportedFictitiousAnswersWithoutMixingThem() throws Exception {
        String v=publish(),url=base(v)+"/escenarios";
        simulate(v,20,GeneratorSettings.random(7,false));
        mvc.perform(get(url).param("version",code(v))).andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value(org.hamcrest.Matchers.nullValue())).andExpect(jsonPath("$.available.length()").value(0)).andExpect(jsonPath("$.questions.length()").value(0));
        int age=20;for(String work:List.of("SI","SI","NO","NO","NO"))wrangling.classify(realResponse(v,work,age++),"SINTETICO","Datos de prueba",ACTOR);
        mvc.perform(get(url).param("version",code(v))).andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("FICTICIAS")).andExpect(jsonPath("$.available.length()").value(1)).andExpect(jsonPath("$.available[0].submissions").value(5))
                .andExpect(jsonPath("$.questions[0].n").value(5)).andExpect(jsonPath("$.questions[0].options[0].count").value(2));
        // Con una respuesta recibida manda esa; las ficticias quedan como opción aparte.
        realResponse(v,"SI",40);
        mvc.perform(get(url).param("version",code(v))).andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("RECIBIDAS")).andExpect(jsonPath("$.available.length()").value(2)).andExpect(jsonPath("$.questions[0].n").value(1));
        mvc.perform(get(url).param("version",code(v)).param("source","FICTICIAS")).andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("FICTICIAS")).andExpect(jsonPath("$.questions[0].n").value(5));
        for(var expected:Map.of("",1,"RECIBIDAS",1,"FICTICIAS",5).entrySet())
            mvc.perform(get(url+"/calcular").param("version",code(v)).param("source",expected.getKey()).param("question","trabaja").param("count","10").param("generator","RANDOM").param("seed","1").param("p1","10","90"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.question.n").value(expected.getValue()));
        for(String path:List.of(url,url+"/calcular"))
            mvc.perform(get(path).param("version",code(v)).param("source","OTRA").param("count","10").param("generator","RANDOM").param("seed","1"))
                    .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.error").value(containsString("de qué respuestas parte")));
        String other=publish();realResponse(other,"SI");
        mvc.perform(get(base(other)+"/escenarios").param("version",code(other)).param("source","FICTICIAS")).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.error").value(containsString("Ya no hay respuestas")));
    }

    @Test void tabGeneratesSubmissionsThatFollowSkipsAndAreClassifiedSynthetic() throws Exception {
        String v=publish();
        mvc.perform(get(base(v)).param("version",code(v))).andExpect(status().isOk())
                .andExpect(content().string(containsString("Generar envíos simulados")))
                .andExpect(content().string(containsString("/js/workspace-simulation.js")))
                .andExpect(content().string(containsString("Escenarios: ¿qué pasaría si…?")))
                .andExpect(content().string(containsString("id=\"simulation-seed\""))).andExpect(content().string(containsString("id=\"scenario-seed\"")))
                .andExpect(content().string(containsString("value=\"233280\"")))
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

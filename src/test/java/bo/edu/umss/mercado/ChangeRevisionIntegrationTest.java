package bo.edu.umss.mercado;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:change-revision;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password=", "app.setup.local-enabled=false"
})
@AutoConfigureMockMvc
class ChangeRevisionIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    String revision() { return jdbc.queryForObject("SELECT revision FROM app_change_revision WHERE id=1", String.class); }

    @Test void anonymousCannotReadRevision() throws Exception {
        mvc.perform(get("/admin/sincronizacion/revision")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/admin/sesion-editor")).andExpect(status().is3xxRedirection());
    }
    @Test @WithMockUser(roles = "USER") void otherRolesCannotReadRevision() throws Exception {
        mvc.perform(get("/admin/sincronizacion/revision")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/sesion-editor")).andExpect(status().isForbidden());
    }
    @Test @WithMockUser(username="editor",roles="ADMIN") void recoveryReturnsFreshUsableCsrfOnlyForCurrentAdministrator() throws Exception {
        var result=mvc.perform(get("/admin/sesion-editor")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control","no-store")).andReturn();
        var data=bo.edu.umss.mercado.data.CanonicalJson.read(result.getResponse().getContentAsString(),java.util.Map.class);
        assertThat(data.get("owner")).isEqualTo(bo.edu.umss.mercado.data.CanonicalJson.hash("editor"));
        assertThat(data.get("csrfHeader")).isEqualTo("X-CSRF-TOKEN");
        assertThat(data.get("csrfToken").toString()).isNotBlank();
        // Sin el postprocesador csrf(): se comprueba el token devuelto realmente.
        mvc.perform(post("/admin/reportes/personalizar/preparar")
                .session((org.springframework.mock.web.MockHttpSession)result.getRequest().getSession(false))
                .header("X-CSRF-TOKEN",data.get("csrfToken")).contentType("application/json").content("null"))
                .andExpect(status().isBadRequest());
    }
    @Test @WithMockUser(roles = "ADMIN") void conditionalRequestAndDatabaseRollback() throws Exception {
        String initial = revision();
        String etag = mvc.perform(get("/admin/sincronizacion/revision"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(content().string("" )).andReturn().getResponse().getHeader("ETag");
        assertThat(etag).isEqualTo("\"" + initial + "\"");
        mvc.perform(get("/admin/sincronizacion/revision").header("If-None-Match", etag))
                .andExpect(status().isNotModified()).andExpect(content().string(""));
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            jdbc.update("UPDATE survey_study SET name = name");
            assertThat(revision()).isNotEqualTo(initial);
            tx.setRollbackOnly();
        });
        assertThat(revision()).isEqualTo(initial);
        jdbc.update("UPDATE survey_study SET name = name");
        assertThat(revision()).isNotEqualTo(initial);
        mvc.perform(get("/admin/sincronizacion/revision").header("If-None-Match", etag)).andExpect(status().isOk());
    }
}

package in.maithilart.batch.security;

import in.maithilart.batch.config.SecurityConfig;
import in.maithilart.batch.controller.JobDefinitionController;
import in.maithilart.batch.dto.response.JobSummaryResponse;
import in.maithilart.batch.exception.GlobalExceptionHandler;
import in.maithilart.batch.service.JobDefinitionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = JobDefinitionController.class)
@Import({SecurityConfig.class, InternalSecurityFilter.class, GatewayVerificationFilter.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "gateway.secret=test-gw-secret",
        "internal.secret=test-internal-secret"
})
class BatchSecurityTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JobDefinitionService jobDefinitionService;

    @Test
    void rejectsRequestsWithoutGatewaySecret() throws Exception {
        mockMvc.perform(get("/batch/api/admin/v1/jobs/summary"))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsNonAdminUsersWithForbidden() throws Exception {
        mockMvc.perform(get("/batch/api/admin/v1/jobs/summary")
                        .header("X-Gateway-Secret", "test-gw-secret")
                        .header("X-Gateway-Auth", "verified")
                        .header("X-User-Id", "user-123")
                        .header("X-User-Email", "user@maithilhaat.in")
                        .header("X-Roles", "USER"))
                .andExpect(status().isForbidden());
    }

    @Test
    void allowsAdminUsersViaVerifiedGateway() throws Exception {
        when(jobDefinitionService.getSummary())
                .thenReturn(new JobSummaryResponse(4, 2, 2, 1, 4));

        mockMvc.perform(get("/batch/api/admin/v1/jobs/summary")
                        .header("X-Gateway-Secret", "test-gw-secret")
                        .header("X-Gateway-Auth", "verified")
                        .header("X-User-Id", "admin-1")
                        .header("X-User-Email", "admin@maithilhaat.in")
                        .header("X-Roles", "ADMIN,USER"))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsLegacyUnprefixedPathEvenWithGatewayHeaders() throws Exception {
        mockMvc.perform(get("/api/v1/jobs/summary")
                        .header("X-Gateway-Secret", "test-gw-secret")
                        .header("X-Gateway-Auth", "verified")
                        .header("X-User-Id", "admin-1")
                        .header("X-User-Email", "admin@maithilhaat.in")
                        .header("X-Roles", "ADMIN"))
                .andExpect(status().isForbidden());
    }
}

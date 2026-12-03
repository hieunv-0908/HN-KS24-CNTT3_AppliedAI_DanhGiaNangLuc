package vn.rikkei.jobmatch;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
class BugFixTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void b1_filterSkill_caseInsensitiveSubstring() throws Exception {
        mvc.perform(get("/api/jobs").param("skill", "java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].id", hasItem(1)))
                .andExpect(jsonPath("$.content[*].id", hasItem(2)));

        mvc.perform(get("/api/jobs").param("skill", "sql"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].id", hasItem(1)))
                .andExpect(jsonPath("$.content[*].id", hasItem(5)));
    }

    @Test
    void b2_listJobs_onlyOpen_whileDetailStillReturnsClosed() throws Exception {
        mvc.perform(get("/api/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.content[*].status", everyItem(is("OPEN"))));

        mvc.perform(get("/api/jobs/4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    @Transactional
    void b3_applyClosedJob_returns409JobClosed_whileOpenJobWorks() throws Exception {
        mvc.perform(post("/api/jobs/4/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"b3test@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("JOB_CLOSED"));

        mvc.perform(post("/api/jobs/3/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"open.apply@example.com\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        mvc.perform(post("/api/jobs/3/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"open.apply@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("ALREADY_APPLIED"));
    }
}

package vn.rikkei.helpdesk;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
@Transactional
class TicketApiTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void b1DanhSachDuaYeuCauMoiNhatLenDau() throws Exception {
        mvc.perform(post("/api/tickets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerEmail":"new@example.com","subject":"Yeu cau moi nhat",
                                 "body":"Noi dung","priority":"MEDIUM"}
                                """))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/tickets").param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].subject").value("Yeu cau moi nhat"));
    }

    @Test
    void b2KhongTheDongTrucTiepYeuCauOpen() throws Exception {
        mvc.perform(patch("/api/tickets/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CLOSED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));
    }

    @Test
    void b3ResolvedPhaiGanResolvedAt() throws Exception {
        mvc.perform(patch("/api/tickets/2/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty());

        mvc.perform(patch("/api/tickets/2/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.resolvedAt").doesNotExist());
    }

    @Test
    void phanCongOpenChuyenInProgressVaLuuEmailChuThuong() throws Exception {
        mvc.perform(post("/api/tickets/1/assign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignee\":\"CS5@HelpDesk.VN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignee").value("cs5@helpdesk.vn"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
    }

    @Test
    void phanCongLaiInProgressKhongDoiTrangThai() throws Exception {
        mvc.perform(post("/api/tickets/2/assign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignee\":\"cs5@helpdesk.vn\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignee").value("cs5@helpdesk.vn"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
    }

    @Test
    void phanCongKiemTraValidationNotFoundVaInvalidState() throws Exception {
        mvc.perform(post("/api/tickets/1/assign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignee\":\"khong-phai-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        mvc.perform(post("/api/tickets/9999/assign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignee\":\"cs5@helpdesk.vn\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        mvc.perform(post("/api/tickets/3/assign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignee\":\"cs5@helpdesk.vn\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_STATE"));
    }

    @Test
    void slaBreachesChiTraOpenVaInProgressQuaNguong() throws Exception {
        mvc.perform(get("/api/tickets/sla-breaches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].subject").value("Không đăng nhập được"))
                .andExpect(jsonPath("$[0].priority").value("HIGH"))
                .andExpect(jsonPath("$[0].hoursOpen").value(30))
                .andExpect(jsonPath("$[0].slaHours").value(24))
                .andExpect(jsonPath("$[1].id").value(2))
                .andExpect(jsonPath("$[1].subject").value("Bị trừ tiền 2 lần"))
                .andExpect(jsonPath("$[1].priority").value("URGENT"))
                .andExpect(jsonPath("$[1].hoursOpen").value(6))
                .andExpect(jsonPath("$[1].slaHours").value(4));
    }

    @Test
    void statsTraDuBonKhoaKeCaKhiBangKhong() throws Exception {
        mvc.perform(get("/api/tickets/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.byStatus.OPEN").value(2))
                .andExpect(jsonPath("$.byStatus.IN_PROGRESS").value(1))
                .andExpect(jsonPath("$.byStatus.RESOLVED").value(1))
                .andExpect(jsonPath("$.byStatus.CLOSED").value(0))
                .andExpect(jsonPath("$.byPriority.LOW").value(1))
                .andExpect(jsonPath("$.byPriority.MEDIUM").value(1))
                .andExpect(jsonPath("$.byPriority.HIGH").value(1))
                .andExpect(jsonPath("$.byPriority.URGENT").value(1));
    }
}

package com.allearning.backend.admin;

import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.allearning.backend.classes.entity.ClassEntity;
import com.allearning.backend.classes.entity.ClassRegistration;
import com.allearning.backend.classes.entity.ClassStatus;
import com.allearning.backend.classes.entity.ClassType;
import com.allearning.backend.classes.entity.RegistrationStatus;
import com.allearning.backend.classes.repository.ClassRegistrationRepository;
import com.allearning.backend.classes.repository.ClassRepository;
import com.allearning.backend.commerce.entity.FulfillmentStatus;
import com.allearning.backend.commerce.entity.Order;
import com.allearning.backend.commerce.entity.PaymentStatus;
import com.allearning.backend.commerce.repository.OrderRepository;
import com.allearning.backend.learning.entity.QuizAttempt;
import com.allearning.backend.learning.entity.QuizAttemptType;
import com.allearning.backend.learning.repository.QuizAttemptRepository;
import com.allearning.backend.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:adminusercontrollertestdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false"
})
public class AdminUserControllerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private FilterChainProxy springSecurityFilterChain;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private ClassRepository classRepository;

    @Autowired
    private ClassRegistrationRepository classRegistrationRepository;

    @Autowired
    private QuizAttemptRepository quizAttemptRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;

    private User primaryAdmin;
    private User secondaryAdmin;
    private User studentUser;
    private String adminToken;
    private String studentToken;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(springSecurityFilterChain)
                .build();

        // Clear in safe order
        quizAttemptRepository.deleteAll();
        classRegistrationRepository.deleteAll();
        classRepository.deleteAll();
        orderRepository.deleteAll();
        userRepository.deleteAll();

        // Seed users
        primaryAdmin = new User(
                "Primary Admin",
                "admin1@example.com",
                passwordEncoder.encode("Password123!"),
                "0771234567",
                UserRole.ADMIN,
                AccountStatus.ACTIVE
        );
        primaryAdmin.setEmailVerified(true);
        primaryAdmin = userRepository.save(primaryAdmin);

        secondaryAdmin = new User(
                "Secondary Admin",
                "admin2@example.com",
                passwordEncoder.encode("Password123!"),
                "0771234568",
                UserRole.ADMIN,
                AccountStatus.ACTIVE
        );
        secondaryAdmin.setEmailVerified(true);
        secondaryAdmin = userRepository.save(secondaryAdmin);

        studentUser = new User(
                "Jane Student",
                "student@example.com",
                passwordEncoder.encode("Password123!"),
                "0779876543",
                UserRole.STUDENT,
                AccountStatus.ACTIVE
        );
        studentUser.setEmailVerified(false);
        studentUser = userRepository.save(studentUser);

        adminToken = jwtService.generateToken(primaryAdmin);
        studentToken = jwtService.generateToken(studentUser);
    }

    // -------------------------------------------------------------------------
    // 1. Security & RBAC Checks
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("GET /api/admin/users without token returns 401")
    void getUsers_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /api/admin/users with STUDENT token returns 403")
    void getUsers_asStudent_returns403() throws Exception {
        mockMvc.perform(get("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isForbidden());
    }

    // -------------------------------------------------------------------------
    // 2. Listing & Filters
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("GET /api/admin/users returns paginated list of users")
    void getUsers_asAdmin_returnsPagedList() throws Exception {
        mockMvc.perform(get("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(3)))
                .andExpect(jsonPath("$.totalElements", is(3)));
    }

    @Test
    @DisplayName("GET /api/admin/users with search query filters by name or email")
    void getUsers_searchFilter_works() throws Exception {
        mockMvc.perform(get("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("search", "Jane"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].email", is("student@example.com")));

        mockMvc.perform(get("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("search", "admin2@example.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].fullName", is("Secondary Admin")));
    }

    @Test
    @DisplayName("GET /api/admin/users filters by role, status, and email-verified")
    void getUsers_filters_work() throws Exception {
        // Filter by role STUDENT
        mockMvc.perform(get("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("role", "STUDENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].role", is("STUDENT")));

        // Filter by emailVerified false
        mockMvc.perform(get("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("emailVerified", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].email", is("student@example.com")));
    }

    // -------------------------------------------------------------------------
    // 3. User Details
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("GET /api/admin/users/{id} returns full user detail with counts and learning activity")
    void getUserById_returnsDetails() throws Exception {
        // Create an order for student
        Order order = new Order();
        order.setUserId(studentUser.getUserId());
        order.setSubtotal(new BigDecimal("1500.00"));
        order.setDeliveryFee(BigDecimal.ZERO);
        order.setTotalAmount(new BigDecimal("1500.00"));
        order.setPaymentStatus(PaymentStatus.PAID);
        order.setFulfillmentStatus(FulfillmentStatus.DELIVERED);
        order.setExpiresAt(OffsetDateTime.now().plusHours(2));
        orderRepository.save(order);

        // Create a quiz attempt for student
        QuizAttempt attempt = new QuizAttempt();
        attempt.setUserId(studentUser.getUserId());
        attempt.setQuizId(1L);
        attempt.setAttemptType(QuizAttemptType.CHAPTER_QUIZ);
        attempt.setStartedAt(OffsetDateTime.now().minusHours(1));
        quizAttemptRepository.save(attempt);

        mockMvc.perform(get("/api/admin/users/" + studentUser.getUserId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId", is(studentUser.getUserId().intValue())))
                .andExpect(jsonPath("$.fullName", is("Jane Student")))
                .andExpect(jsonPath("$.role", is("STUDENT")))
                .andExpect(jsonPath("$.accountStatus", is("ACTIVE")))
                .andExpect(jsonPath("$.orderCount", is(1)))
                .andExpect(jsonPath("$.classRegistrationCount", is(0)))
                .andExpect(jsonPath("$.lastLearningActivityAt", notNullValue()))
                .andExpect(jsonPath("$.lastLearningActivityType", is("QUIZ_ATTEMPT")));
    }

    @Test
    @DisplayName("GET /api/admin/users/{id} returns 404 for non-existent user")
    void getUserById_notFound_returns404() throws Exception {
        mockMvc.perform(get("/api/admin/users/999999")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    // -------------------------------------------------------------------------
    // 4. Update Status & Self-Suspension Protection
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("PATCH /api/admin/users/{id}/status suspends and reactivates a user")
    void updateUserStatus_success() throws Exception {
        // Suspend student
        mockMvc.perform(patch("/api/admin/users/" + studentUser.getUserId() + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus", is("SUSPENDED")));

        // Reactivate student
        mockMvc.perform(patch("/api/admin/users/" + studentUser.getUserId() + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus", is("ACTIVE")));
    }

    @Test
    @DisplayName("PATCH /api/admin/users/{id}/status rejects DELETED status")
    void updateUserStatus_rejectsDeleted() throws Exception {
        mockMvc.perform(patch("/api/admin/users/" + studentUser.getUserId() + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELETED\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("PATCH /api/admin/users/{id}/status prevents admin from suspending themselves")
    void updateUserStatus_selfSuspension_rejected() throws Exception {
        mockMvc.perform(patch("/api/admin/users/" + primaryAdmin.getUserId() + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("cannot suspend their own account")));
    }

    // -------------------------------------------------------------------------
    // 5. Update Role & Last-Admin Protection
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("PATCH /api/admin/users/{id}/role promotes student to admin")
    void updateUserRole_promoteStudent() throws Exception {
        mockMvc.perform(patch("/api/admin/users/" + studentUser.getUserId() + "/role")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is("ADMIN")));
    }

    @Test
    @DisplayName("PATCH /api/admin/users/{id}/role prevents admin from changing their own role")
    void updateUserRole_selfRoleChange_rejected() throws Exception {
        mockMvc.perform(patch("/api/admin/users/" + primaryAdmin.getUserId() + "/role")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"STUDENT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("cannot change their own role")));
    }

    @Test
    @DisplayName("PATCH /api/admin/users/{id}/role demotes an admin when other admins exist")
    void updateUserRole_demoteAdminWhenOthersExist() throws Exception {
        mockMvc.perform(patch("/api/admin/users/" + secondaryAdmin.getUserId() + "/role")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"STUDENT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is("STUDENT")));
    }

    @Test
    @DisplayName("PATCH /api/admin/users/{id}/role prevents demoting the last remaining admin")
    void updateUserRole_lastAdminDemotion_rejected() throws Exception {
        // Demote secondaryAdmin first
        mockMvc.perform(patch("/api/admin/users/" + secondaryAdmin.getUserId() + "/role")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"STUDENT\"}"))
                .andExpect(status().isOk());

        // Now only primaryAdmin remains. Have another user (promoted student) try to demote primaryAdmin
        mockMvc.perform(patch("/api/admin/users/" + studentUser.getUserId() + "/role")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk());

        // Now student is admin, let's demote student back so only primaryAdmin is admin
        mockMvc.perform(patch("/api/admin/users/" + studentUser.getUserId() + "/role")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"STUDENT\"}"))
                .andExpect(status().isOk());

        // If secondaryAdmin (who is now STUDENT) is given an admin token, trying to demote primaryAdmin (the only admin left)
        String newStudentAdminToken = jwtService.generateToken(secondaryAdmin); // wait, let's promote secondaryAdmin back
        mockMvc.perform(patch("/api/admin/users/" + secondaryAdmin.getUserId() + "/role")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk());

        // Delete/remove secondaryAdmin or leave exactly 1 admin:
        userRepository.delete(secondaryAdmin);

        // Now only primaryAdmin exists. If we try to demote primaryAdmin from a valid admin request, it must be rejected!
        // (Even if self-change wasn't blocking, last-admin check triggers).
        // Let's create an admin temp user, generate token, try to demote primaryAdmin when secondaryAdmin was deleted:
        // adminCount == 1!
        User tempAdmin = new User(
                "Temp Admin",
                "tempadmin@example.com",
                passwordEncoder.encode("Password123!"),
                "0770000000",
                UserRole.ADMIN,
                AccountStatus.ACTIVE
        );
        tempAdmin = userRepository.save(tempAdmin);
        String tempAdminToken = jwtService.generateToken(tempAdmin);

        // Delete primaryAdmin to leave only tempAdmin? No: tempAdmin tries to demote primaryAdmin (there are 2: primaryAdmin and tempAdmin).
        // If there is only 1 admin left in DB:
        userRepository.delete(primaryAdmin);
        // Only tempAdmin is in DB (1 admin total).
        // Attempting to demote tempAdmin (if someone could call it):
        // Or if targetUser is an admin and count <= 1:
        // Let's test that directly:
        mockMvc.perform(patch("/api/admin/users/" + tempAdmin.getUserId() + "/role")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tempAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"STUDENT\"}"))
                .andExpect(status().isBadRequest());
    }

    // -------------------------------------------------------------------------
    // 6. FR-AUTH-11 Enforcement: SUSPENDED and DELETED rejection
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("FR-AUTH-11: Login is rejected with 403 for SUSPENDED user")
    void login_suspendedUser_rejected() throws Exception {
        studentUser.setAccountStatus(AccountStatus.SUSPENDED);
        userRepository.save(studentUser);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"student@example.com\",\"password\":\"Password123!\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("suspended")));
    }

    @Test
    @DisplayName("FR-AUTH-11: Login is rejected with 403 for DELETED user")
    void login_deletedUser_rejected() throws Exception {
        studentUser.setAccountStatus(AccountStatus.DELETED);
        userRepository.save(studentUser);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"student@example.com\",\"password\":\"Password123!\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("deleted")));
    }

    @Test
    @DisplayName("FR-AUTH-11: Existing JWT of SUSPENDED user is rejected with 401 on protected endpoint")
    void protectedEndpoint_suspendedToken_rejected() throws Exception {
        // Token was valid when issued
        String token = jwtService.generateToken(primaryAdmin);

        // User is suspended in DB
        primaryAdmin.setAccountStatus(AccountStatus.SUSPENDED);
        userRepository.save(primaryAdmin);

        mockMvc.perform(get("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("FR-AUTH-11: Existing JWT of DELETED user is rejected with 401 on protected endpoint")
    void protectedEndpoint_deletedToken_rejected() throws Exception {
        // Token was valid when issued
        String token = jwtService.generateToken(primaryAdmin);

        // User is deleted in DB
        primaryAdmin.setAccountStatus(AccountStatus.DELETED);
        userRepository.save(primaryAdmin);

        mockMvc.perform(get("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }
}

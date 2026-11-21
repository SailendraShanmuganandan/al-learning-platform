package com.allearning.backend.commerce;

import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.allearning.backend.catalog.service.CatalogService;
import com.allearning.backend.commerce.entity.*;
import com.allearning.backend.commerce.repository.OrderItemRepository;
import com.allearning.backend.commerce.repository.OrderRepository;
import com.allearning.backend.commerce.repository.PaymentRepository;
import com.allearning.backend.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:orderdeliverytestdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false",
        "app.order.payment-timeout-minutes=30",
        "app.delivery.flat-fee=350.00",
        "app.delivery.free-threshold=0.00",
        "app.ai.enabled=false",
        "app.ai.student-features-enabled=false"
})
class OrderDeliveryTrackingIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private FilterChainProxy springSecurityFilterChain;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderItemRepository orderItemRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private CatalogService catalogService;

    private MockMvc mockMvc;

    private User adminUser;
    private User studentUser;
    private String adminToken;
    private String studentToken;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilter(springSecurityFilterChain)
                .build();

        paymentRepository.deleteAll();
        orderItemRepository.deleteAll();
        orderRepository.deleteAll();
        userRepository.deleteAll();

        adminUser = new User("Admin Staff", "admin-delivery@example.com", "$2a$10$dummyHash", null, UserRole.ADMIN, AccountStatus.ACTIVE);
        adminUser.setEmailVerified(true);
        adminUser = userRepository.save(adminUser);
        adminToken = jwtService.generateToken(adminUser);

        studentUser = new User("Student Buyer", "student-delivery@example.com", "$2a$10$dummyHash", "0771234567", UserRole.STUDENT, AccountStatus.ACTIVE);
        studentUser.setEmailVerified(true);
        studentUser = userRepository.save(studentUser);
        studentToken = jwtService.generateToken(studentUser);
    }

    private Order createSamplePhysicalOrder() {
        Order order = new Order();
        order.setUserId(studentUser.getUserId());
        order.setPaymentStatus(PaymentStatus.PAID);
        order.setFulfillmentStatus(FulfillmentStatus.PENDING);
        order.setSubtotal(new BigDecimal("1500.00"));
        order.setDeliveryFee(new BigDecimal("350.00"));
        order.setTotalAmount(new BigDecimal("1850.00"));
        order.setExpiresAt(OffsetDateTime.now().plusHours(1));
        order.setShipRecipientName("Student Buyer");
        order.setShipPhone("0771234567");
        order.setShipAddressLine1("123 Street Rd");
        order.setShipCity("Colombo");
        order.setShipDistrict("Colombo");
        order.setShipPostalCode("00100");

        OrderItem item = new OrderItem(1L, "Sample Physical Book", "PHYSICAL_NOTE", 1, new BigDecimal("1500.00"), new BigDecimal("1500.00"));
        order.addItem(item);
        return orderRepository.save(order);
    }

    private Order createSampleDigitalOrder() {
        Order order = new Order();
        order.setUserId(studentUser.getUserId());
        order.setPaymentStatus(PaymentStatus.PENDING);
        order.setFulfillmentStatus(FulfillmentStatus.NOT_REQUIRED);
        order.setSubtotal(new BigDecimal("2000.00"));
        order.setDeliveryFee(BigDecimal.ZERO);
        order.setTotalAmount(new BigDecimal("2000.00"));
        order.setExpiresAt(OffsetDateTime.now().plusHours(1));

        OrderItem item = new OrderItem(2L, "Online Video Series", "VIDEO", 1, new BigDecimal("2000.00"), new BigDecimal("2000.00"));
        order.addItem(item);
        return orderRepository.save(order);
    }

    @Test
    @DisplayName("Physical order reflects 350 LKR delivery fee in API response")
    void testPhysicalOrderHasDeliveryFee() throws Exception {
        Order order = createSamplePhysicalOrder();

        mockMvc.perform(get("/api/orders/" + order.getOrderId())
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryFee").value(350.00))
                .andExpect(jsonPath("$.totalAmount").value(1850.00));
    }

    @Test
    @DisplayName("Digital order has 0 delivery fee in API response")
    void testDigitalOrderHasZeroDeliveryFee() throws Exception {
        Order order = createSampleDigitalOrder();

        mockMvc.perform(get("/api/orders/" + order.getOrderId())
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryFee").value(0.00));
    }

    @Test
    @DisplayName("Admin dispatch transitions to SHIPPED and stores courier info")
    void testAdminDispatchSetsCourierTracking() throws Exception {
        Order order = createSamplePhysicalOrder();
        Long orderId = order.getOrderId();

        // Step 1: PENDING -> PROCESSING
        mockMvc.perform(patch("/api/admin/orders/" + orderId + "/fulfillment-status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PROCESSING\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fulfillmentStatus", is("PROCESSING")));

        // Step 2: PROCESSING -> SHIPPED with courier details
        mockMvc.perform(patch("/api/admin/orders/" + orderId + "/fulfillment-status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SHIPPED\",\"courierName\":\"Pronto Delivery\",\"trackingNumber\":\"PRN-998877\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fulfillmentStatus", is("SHIPPED")))
                .andExpect(jsonPath("$.courierName", is("Pronto Delivery")))
                .andExpect(jsonPath("$.trackingNumber", is("PRN-998877")));

        Order updated = orderRepository.findById(orderId).orElseThrow();
        assertThat(updated.getCourierName()).isEqualTo("Pronto Delivery");
        assertThat(updated.getTrackingNumber()).isEqualTo("PRN-998877");
    }

    @Test
    @DisplayName("Student sees courier name and tracking number after dispatch")
    void testStudentSeesTrackingInfo() throws Exception {
        Order order = createSamplePhysicalOrder();
        order.setFulfillmentStatus(FulfillmentStatus.SHIPPED);
        order.setCourierName("PromptX Express");
        order.setTrackingNumber("PX-445566");
        order.setTrackingNote("PromptX Express #PX-445566");
        order = orderRepository.save(order);

        mockMvc.perform(get("/api/orders/" + order.getOrderId())
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fulfillmentStatus", is("SHIPPED")))
                .andExpect(jsonPath("$.courierName", is("PromptX Express")))
                .andExpect(jsonPath("$.trackingNumber", is("PX-445566")));
    }

    @Test
    @DisplayName("Admin order detail includes courier tracking details")
    void testAdminOrderDetailIncludesCourierTracking() throws Exception {
        Order order = createSamplePhysicalOrder();
        order.setFulfillmentStatus(FulfillmentStatus.SHIPPED);
        order.setCourierName("Certis Lanka");
        order.setTrackingNumber("CRT-12345");
        order = orderRepository.save(order);

        mockMvc.perform(get("/api/admin/orders/" + order.getOrderId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courierName", is("Certis Lanka")))
                .andExpect(jsonPath("$.trackingNumber", is("CRT-12345")));
    }
}

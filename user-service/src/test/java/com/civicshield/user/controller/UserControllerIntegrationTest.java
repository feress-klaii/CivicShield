package com.civicshield.user.controller;

import com.civicshield.user.config.SecurityConfig;
import com.civicshield.user.dto.AuthResponse;
import com.civicshield.user.dto.RegisterRequest;
import com.civicshield.user.dto.UserResponse;
import com.civicshield.user.entity.Role;
import com.civicshield.user.entity.User;
import com.civicshield.user.repository.UserRepository;
import com.civicshield.user.security.CorrelationIdFilter;
import com.civicshield.user.security.JwtAuthenticationFilter;
import com.civicshield.user.security.SecurityErrorHandler;
import com.civicshield.user.service.AuthService;
import com.civicshield.user.service.JwtService;
import com.civicshield.user.service.RoleManagementService;
import com.civicshield.user.service.UserService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AuthController.class, UserController.class})
@ImportAutoConfiguration(exclude = UserDetailsServiceAutoConfiguration.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        SecurityErrorHandler.class,
        CorrelationIdFilter.class
})
class UserControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserService userService;

    @MockBean
    private RoleManagementService roleManagementService;

    @MockBean
    private AuthService authService;

    @MockBean
    private JwtService jwtService;

    @MockBean
    private UserRepository userRepository;

    private User user;
    private UUID userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();

        user = new User();
        ReflectionTestUtils.setField(user, "id", userId);
        user.setEmail("citizen@example.com");
        user.setFirstName("Jane");
        user.setLastName("Doe");
        user.setRole(Role.CITIZEN);
        user.setEnabled(true);
    }

    @Test
    void registerReturnsCreated() throws Exception {
        UserResponse response = new UserResponse(
                userId, "citizen@example.com", "Jane", "Doe",
                Role.CITIZEN, null
        );

        when(userService.register(any(RegisterRequest.class))).thenReturn(user);
        when(userService.toUserResponse(user)).thenReturn(response);

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "citizen@example.com",
                                  "password": "StrongPass123",
                                  "firstName": "Jane",
                                  "lastName": "Doe"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("citizen@example.com"))
                .andExpect(jsonPath("$.role").value("CITIZEN"));
    }

    @Test
    void publicRegistrationIgnoresARequestedPrivilegedRole() throws Exception {
        UserResponse response = new UserResponse(
                userId, "citizen@example.com", "Jane", "Doe",
                Role.CITIZEN, null
        );
        when(userService.register(any(RegisterRequest.class))).thenReturn(user);
        when(userService.toUserResponse(user)).thenReturn(response);

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "citizen@example.com",
                                  "password": "StrongPass123",
                                  "firstName": "Jane",
                                  "lastName": "Doe",
                                  "role": "ADMIN"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CITIZEN"));
    }

    @Test
    void loginReturnsJwt() throws Exception {
        when(authService.authenticate("citizen@example.com", "StrongPass123"))
                .thenReturn(new AuthResponse(
                        "test-jwt-token", "Bearer", userId,
                        "citizen@example.com", Role.CITIZEN
                ));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "citizen@example.com",
                                  "password": "StrongPass123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("test-jwt-token"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"));
    }

    @Test
    void profileWithoutTokenReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.correlationId").exists())
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void aValidCorrelationIdIsEchoedOnce() throws Exception {
        String id = UUID.randomUUID().toString();

        mockMvc.perform(get("/api/v1/users/me").header("X-Correlation-Id", id))
                .andExpect(header().stringValues("X-Correlation-Id", id))
                .andExpect(jsonPath("$.correlationId").value(id));
    }

    @Test
    void anErrorFromTheExceptionHandlerAlsoSendsTheHeaderOnce() throws Exception {
        String id = UUID.randomUUID().toString();

        mockMvc.perform(post("/api/v1/auth/register")
                        .header("X-Correlation-Id", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("not json"))
                .andExpect(status().isBadRequest())
                .andExpect(header().stringValues("X-Correlation-Id", id))
                .andExpect(jsonPath("$.correlationId").value(id));
    }

    @Test
    void aCorrelationIdThatIsNotAUuidIsReplaced() throws Exception {
        mockMvc.perform(get("/api/v1/users/me").header("X-Correlation-Id", "not-a-uuid"))
                .andExpect(header().string("X-Correlation-Id", not("not-a-uuid")))
                .andExpect(jsonPath("$.correlationId").value(not("not-a-uuid")));
    }

    @Test
    void nullFieldsAreLeftOutOfErrorBodies() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(content().string(not(containsString("\"details\""))));
    }

    @Test
    void profileWithValidTokenReturnsUser() throws Exception {
        when(jwtService.extractUserId("valid-token")).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(jwtService.isTokenValid("valid-token", user)).thenReturn(true);

        UserResponse response = new UserResponse(
                userId, "citizen@example.com", "Jane", "Doe",
                Role.CITIZEN, null
        );

        when(userService.toUserResponse(user)).thenReturn(response);

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("citizen@example.com"))
                .andExpect(jsonPath("$.firstName").value("Jane"))
                .andExpect(jsonPath("$.role").value("CITIZEN"));
    }

    @Test
    void invalidRegistrationReturnsValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "not-an-email",
                                  "password": "StrongPass123",
                                  "firstName": "Jane",
                                  "lastName": "Doe"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.correlationId").exists());
    }

    @Test
    void duplicateEmailReturnsConflict() throws Exception {
        when(userService.register(any(RegisterRequest.class)))
                .thenThrow(new com.civicshield.user.exception.EmailAlreadyExistsException(
                        "Email already exists"
                ));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "citizen@example.com",
                                  "password": "StrongPass123",
                                  "firstName": "Jane",
                                  "lastName": "Doe"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
    }

    @Test
    void invalidTokenReturnsUnauthorized() throws Exception {
        when(jwtService.extractUserId("invalid-token"))
                .thenThrow(new IllegalArgumentException("Invalid token"));

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.correlationId").exists());
    }

    @Test
    void roleChangeWithoutTokenReturnsUnauthorized() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/v1/users/{userId}/role", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"OPERATOR\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void citizenCannotChangeAnotherUsersRole() throws Exception {
        UUID targetId = UUID.randomUUID();

        when(jwtService.extractUserId("citizen-token")).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(jwtService.isTokenValid("citizen-token", user)).thenReturn(true);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/v1/users/{userId}/role", targetId)
                        .header("Authorization", "Bearer citizen-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"OPERATOR\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        org.mockito.Mockito.verifyNoInteractions(roleManagementService);
    }

    @Test
    void administratorCanChangeAnotherUsersRole() throws Exception {
        UUID targetId = UUID.randomUUID();
        user.setRole(Role.ADMIN);

        UserResponse updatedResponse = new UserResponse(
                targetId,
                "operator@example.com",
                "Alex",
                "Operator",
                Role.OPERATOR,
                null
        );

        when(jwtService.extractUserId("admin-token")).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(jwtService.isTokenValid("admin-token", user)).thenReturn(true);

        when(roleManagementService.changeRole(
                userId, targetId, Role.OPERATOR
        )).thenReturn(updatedResponse);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/v1/users/{userId}/role", targetId)
                        .header("Authorization", "Bearer admin-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"OPERATOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("OPERATOR"))
                .andExpect(jsonPath("$.email").value("operator@example.com"));

        org.mockito.Mockito.verify(roleManagementService)
                .changeRole(userId, targetId, Role.OPERATOR);
    }

    @Test
    void administratorCanListUsersWithoutSensitiveFields() throws Exception {
        user.setRole(Role.ADMIN);
        when(jwtService.extractUserId("admin-token")).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(jwtService.isTokenValid("admin-token", user)).thenReturn(true);
        when(userService.listUsers(0, 20)).thenReturn(List.of(
                new UserResponse(userId, "citizen@example.com", "Jane", "Doe", Role.CITIZEN, null)
        ));

        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].email").value("citizen@example.com"))
                .andExpect(jsonPath("$[0].role").value("CITIZEN"))
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist());
    }

    @Test
    void citizenCannotListUsers() throws Exception {
        when(jwtService.extractUserId("citizen-token")).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(jwtService.isTokenValid("citizen-token", user)).thenReturn(true);

        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", "Bearer citizen-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        org.mockito.Mockito.verifyNoInteractions(userService);
    }
}
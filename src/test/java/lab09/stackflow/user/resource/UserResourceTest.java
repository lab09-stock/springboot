package lab09.stackflow.user.resource;

import jakarta.persistence.EntityManager;
import lab09.stackflow.auth.service.RefreshCookieFactory;
import lab09.stackflow.auth.service.RefreshTokenService;
import lab09.stackflow.exceptions.custom.InvalidRefreshTokenException;
import lab09.stackflow.user.entities.UserEntity;
import lab09.stackflow.user.repositories.UserRepository;
import lab09.stackflow.user.services.MailService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional // desfaz os dados criados ao fim de cada teste
class UserResourceTest {

    @MockitoBean
    private MailService mailService;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private RefreshTokenService refreshTokenService;
    @Autowired
    private EntityManager entityManager;

    @Test
    @WithMockUser(roles = "MANAGER")
    void shouldReturnEmptyPageWhenPageDoesNotExist() throws Exception {

        mockMvc.perform(get("/users")
                        .param("page", "10")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.empty").value(true));
    }

    @Test
    @WithMockUser(roles = "MANAGER")
    void shouldReturnFirstPage() throws Exception {
        mockMvc.perform(get("/users")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(10));
    }

    @Test
    void shouldUpdateNameAndEmail() throws Exception {
        UserEntity user = createUser();
        String newEmail = randomEmail();

        mockMvc.perform(patch("/users/me").with(tokenOf(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ana Maria\",\"email\":\"" + newEmail + "\"}"))
                .andExpect(status().isOk());

        UserEntity saved = reload(user);
        assertEquals("Ana Maria", saved.getName());
        assertEquals(newEmail, saved.getEmail());
    }

    @Test
    void shouldReturnConflictWhenEmailIsInUse() throws Exception {
        UserEntity user = createUser();
        UserEntity other = createUser();

        mockMvc.perform(patch("/users/me").with(tokenOf(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + other.getEmail() + "\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void shouldRejectInvalidProfileData() throws Exception {
        UserEntity user = createUser();

        for (String body : new String[]{"{\"name\":\"   \"}", "{\"email\":\"invalido\"}"}) {
            mockMvc.perform(patch("/users/me").with(tokenOf(user))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void shouldChangePasswordAndRevokeRefreshTokens() throws Exception {
        UserEntity user = createUser();
        String refreshToken = refreshTokenService.create(user);
        String code = requestPasswordChangeCode(user);

        mockMvc.perform(patch("/users/me/password").with(tokenOf(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\"}"))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge(RefreshCookieFactory.NAME, 0));

        assertTrue(passwordEncoder.matches("nova12345", reload(user).getPassword()));
        assertThrows(InvalidRefreshTokenException.class,
                () -> refreshTokenService.rotate(refreshToken));
    }

    @Test
    void shouldRejectWrongVerificationCode() throws Exception {
        UserEntity user = createUser();
        String code = requestPasswordChangeCode(user);
        String wrongCode = code.equals("000000") ? "000001" : "000000";

        mockMvc.perform(patch("/users/me/password").with(tokenOf(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + wrongCode + "\"}"))
                .andExpect(status().isBadRequest());

        assertTrue(passwordEncoder.matches("atual123", reload(user).getPassword()));
    }

    private String requestPasswordChangeCode(UserEntity user) throws Exception {
        mockMvc.perform(post("/users/me/password/code").with(tokenOf(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"newPassword":"nova12345","confirmNewPassword":"nova12345"}
                                """))
                .andExpect(status().isNoContent());

        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendPasswordChangeCode(eq(user.getEmail()), eq(user.getName()), code.capture(), anyLong());
        return code.getValue();
    }

    private UserEntity createUser() {
        return userRepository.saveAndFlush(new UserEntity(
                "Ana", randomEmail(), "12345678901", "83999999999",
                passwordEncoder.encode("atual123")));
    }

    private static String randomEmail() {
        return UUID.randomUUID() + "@teste.com";
    }

    private static RequestPostProcessor tokenOf(UserEntity user) {
        return jwt().jwt(token -> token
                .subject(user.getEmail())
                .claim("uid", user.getId().toString()));
    }

    // limpa o cache do JPA para ler o que realmente foi gravado
    private UserEntity reload(UserEntity user) {
        entityManager.flush();
        entityManager.clear();
        return userRepository.findById(user.getId()).orElseThrow();
    }
}

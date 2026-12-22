package lab09.stackflow.user.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class UpdateProfileRequestTest {

    private static Validator validator;

    @BeforeAll
    static void setUp() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    private static Set<String> messages(UpdateProfileRequest dto) {
        return validator.validate(dto).stream()
                .map(ConstraintViolation::getMessage)
                .collect(Collectors.toSet());
    }

    @Test
    void emailIsStrippedAndLowercased() {
        UpdateProfileRequest request = new UpdateProfileRequest("João", "  Joao@Test.COM ");
        assertThat(request.email()).isEqualTo("joao@test.com");
    }

    @Test
    void nameIsStripped() {
        UpdateProfileRequest request = new UpdateProfileRequest("  João Silva  ", null);
        assertThat(request.name()).isEqualTo("João Silva");
    }

    @Test
    void nullFieldsStayNullSoTheyAreNotUpdated() {
        UpdateProfileRequest request = new UpdateProfileRequest(null, null);
        assertThat(request.name()).isNull();
        assertThat(request.email()).isNull();
        assertThat(messages(request)).isEmpty();
    }

    @Test
    void invalidEmailIsRejected() {
        assertThat(messages(new UpdateProfileRequest(null, "isso-nao-e-email")))
                .contains("E-mail inválido");
    }

    @Test
    void blankNameIsRejectedAfterStrip() {
        assertThat(messages(new UpdateProfileRequest("   ", null)))
                .contains("O nome deve ter entre 1 e 100 caracteres");
    }

    @Test
    void nameOver100CharsIsRejected() {
        assertThat(messages(new UpdateProfileRequest("a".repeat(101), null)))
                .contains("O nome deve ter entre 1 e 100 caracteres");
    }
}
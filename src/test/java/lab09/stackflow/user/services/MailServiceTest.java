package lab09.stackflow.user.services;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class MailServiceTest {

    @Mock JavaMailSender mailSender;
    @InjectMocks MailService mailService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(mailService, "from", "no-reply@stackflow.test");
    }

    @Test
    void sendsEmailWithCodeToTheRightRecipient() {
        mailService.sendPasswordChangeCode("joao@test.com", "João", "123456", 10);

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        SimpleMailMessage message = captor.getValue();

        assertThat(message.getTo()).containsExactly("joao@test.com");
        assertThat(message.getFrom()).isEqualTo("no-reply@stackflow.test");
        assertThat(message.getSubject()).contains("código");
        assertThat(message.getText())
                .contains("João")
                .contains("123456")
                .contains("10 minutos");
    }

    @Test
    void smtpFailureBecomes503() {
        doThrow(new MailSendException("smtp down"))
                .when(mailSender).send(any(SimpleMailMessage.class));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> mailService.sendPasswordChangeCode("joao@test.com", "João", "123456", 10));

        assertThat(ex.getStatusCode().value()).isEqualTo(503);
    }
}
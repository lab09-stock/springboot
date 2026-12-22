package lab09.stackflow.user.services;

import lombok.RequiredArgsConstructor;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.Logger;


@Service
@RequiredArgsConstructor
public class MailService {

    private final JavaMailSender mailSender;
    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    @Value("${app.mail.from}")
    private String from;

    public void sendPasswordChangeCode(String to, String name, String code, long validMinutes) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject("StackFlow - código para alterar sua senha");
        message.setText("""
                Olá, %s!

                Seu código para alterar a senha é: %s

                Ele vale por %d minutos. Se não foi você, ignore este e-mail.
                """.formatted(name, code, validMinutes));
        try {
            mailSender.send(message);
        } catch (MailException e) {
            log.error("Failed to send password change email to {}", to, e);

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Não foi possível enviar o e-mail agora. Tente novamente."
            );
        }
    }
}
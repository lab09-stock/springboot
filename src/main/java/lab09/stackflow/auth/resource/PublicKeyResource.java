package lab09.stackflow.auth.resource;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.interfaces.RSAPublicKey;
import java.util.Base64;


@RestController
public class PublicKeyResource {

    private final RSAPublicKey publicKey;

    public PublicKeyResource(RSAPublicKey publicKey) {
        this.publicKey = publicKey;
    }

    // Expõe a chave PÚBLICA (PEM) para o Node
    @GetMapping(value = "/auth/public-key", produces = MediaType.TEXT_PLAIN_VALUE)
    public String publicKey() {
        String base64 = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(publicKey.getEncoded());
        return "-----BEGIN PUBLIC KEY-----\n" + base64 + "\n-----END PUBLIC KEY-----\n";
    }
}
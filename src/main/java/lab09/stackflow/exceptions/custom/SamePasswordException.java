package lab09.stackflow.exceptions.custom;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

public class SamePasswordException extends RuntimeException {
    public SamePasswordException() {
        super("A nova senha deve ser diferente da senha atual");
    }
}
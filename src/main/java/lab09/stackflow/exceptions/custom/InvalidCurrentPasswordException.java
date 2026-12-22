package lab09.stackflow.exceptions.custom;

public class InvalidCurrentPasswordException extends RuntimeException {
    public InvalidCurrentPasswordException() {
        super("Senha atual incorreta");
    }
}
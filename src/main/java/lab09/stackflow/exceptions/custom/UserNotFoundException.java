package lab09.stackflow.exceptions.custom;

import java.util.UUID;

public class UserNotFoundException extends RuntimeException {
    public UserNotFoundException(UUID id) {
        super("User with ID:" + id + "Not found");
    }
}

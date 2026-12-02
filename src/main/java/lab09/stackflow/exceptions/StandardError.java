package lab09.stackflow.exceptions;

import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

@NoArgsConstructor
@Getter
@Setter
public class StandardError implements Serializable {
    private static final Long serialVersionUID = 1L;
    private Long timestamp;
    private Integer status;
    private String error;
    private String mensage;
    private String path;

    public StandardError(Long timestamp, Integer status, String error, String mensage, String path) {
        this.timestamp = timestamp;
        this.status = status;
        this.error = error;
        this.mensage = mensage;
        this.path = path;
    }
}

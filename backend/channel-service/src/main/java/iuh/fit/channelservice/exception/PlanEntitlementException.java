package iuh.fit.channelservice.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class PlanEntitlementException extends RuntimeException {
    private final HttpStatus status;

    public PlanEntitlementException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }
}

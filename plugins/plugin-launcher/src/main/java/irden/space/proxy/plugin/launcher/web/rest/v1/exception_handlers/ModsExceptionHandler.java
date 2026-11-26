package irden.space.proxy.plugin.launcher.web.rest.v1.exception_handlers;

import irden.space.proxy.plugin.launcher.exceptions.InvalidModRequestException;
import irden.space.proxy.plugin.launcher.exceptions.ModNotFoundException;
import irden.space.proxy.plugin.launcher.exceptions.ModsUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Slf4j
public class ModsExceptionHandler {

    @ExceptionHandler(ModNotFoundException.class)
    public ResponseEntity<String> handleModNotFound(ModNotFoundException e) {
        return text(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(InvalidModRequestException.class)
    public ResponseEntity<String> handleInvalidModRequest(InvalidModRequestException e) {
        return text(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(ModsUnavailableException.class)
    public ResponseEntity<String> handleModsUnavailable(ModsUnavailableException e) {
        log.warn("Mods are unavailable: {}", e.getMessage());
        return text(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }

    private ResponseEntity<String> text(HttpStatus status, String message) {
        return ResponseEntity.status(status)
                .contentType(MediaType.TEXT_PLAIN)
                .body(message == null ? status.getReasonPhrase() : message);
    }
}

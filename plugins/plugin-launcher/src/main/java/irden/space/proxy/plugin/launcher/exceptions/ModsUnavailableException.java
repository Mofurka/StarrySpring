package irden.space.proxy.plugin.launcher.exceptions;


public class ModsUnavailableException extends RuntimeException {
    public ModsUnavailableException(String message) {
        super(message);
    }

    public ModsUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}

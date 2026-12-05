package dev.bondengine.io;

/** Input could not be turned into a valid request; message names the offending JSON path. */
public class ValidationException extends RuntimeException {
    public ValidationException(String message) { super(message); }
}

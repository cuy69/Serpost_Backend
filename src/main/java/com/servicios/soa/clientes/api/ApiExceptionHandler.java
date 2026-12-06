package com.servicios.soa.clientes.api;

import com.servicios.soa.clientes.api.dto.ApiError;
import com.servicios.soa.clientes.cobros.service.CobroException;
import com.servicios.soa.clientes.service.ClienteDuplicadoException;
import com.servicios.soa.clientes.service.ClienteNotFoundException;
import com.servicios.soa.clientes.guias.service.GuiaServiceException;
import com.servicios.soa.clientes.guias.service.GuiaNotFoundException;
import com.servicios.soa.clientes.logistica.service.LogisticaException;
import com.servicios.soa.clientes.envios.service.EnvioServiceException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException exception) {
        Map<String, String> fields = new TreeMap<>();
        for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
            fields.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }
        return response(HttpStatus.BAD_REQUEST, "Datos inválidos", fields);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiError> handleMalformedRequest(Exception exception) {
        return response(HttpStatus.BAD_REQUEST, "Datos inválidos", Map.of());
    }

    @ExceptionHandler(ClienteNotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(ClienteNotFoundException exception) {
        return response(HttpStatus.NOT_FOUND, exception.getMessage(), Map.of());
    }

    @ExceptionHandler(ClienteDuplicadoException.class)
    public ResponseEntity<ApiError> handleDuplicate(ClienteDuplicadoException exception) {
        return response(HttpStatus.CONFLICT, exception.getMessage(), Map.of());
    }

    @ExceptionHandler(GuiaServiceException.class)
    public ResponseEntity<ApiError> handleGuiaService(GuiaServiceException exception) {
        return response(exception.getStatus(), exception.getMessage(), Map.of());
    }

    @ExceptionHandler(GuiaNotFoundException.class)
    public ResponseEntity<ApiError> handleGuiaNotFound(GuiaNotFoundException exception) {
        return response(HttpStatus.NOT_FOUND, exception.getMessage(), Map.of());
    }

    @ExceptionHandler(CobroException.class)
    public ResponseEntity<ApiError> handleCobro(CobroException exception) {
        return response(exception.getStatus(), exception.getMessage(), Map.of());
    }

    @ExceptionHandler(EnvioServiceException.class)
    public ResponseEntity<ApiError> handleEnvio(EnvioServiceException exception) {
        return response(exception.getStatus(), exception.getMessage(), Map.of());
    }

    @ExceptionHandler(LogisticaException.class)
    public ResponseEntity<ApiError> handleLogistica(LogisticaException exception) {
        return response(exception.getStatus(), exception.getMessage(), Map.of());
    }

    @ExceptionHandler(DataAccessResourceFailureException.class)
    public ResponseEntity<ApiError> handleServiceUnavailable(DataAccessResourceFailureException exception) {
        return response(HttpStatus.SERVICE_UNAVAILABLE, "Servicio no disponible", Map.of());
    }

    private ResponseEntity<ApiError> response(HttpStatus status, String message, Map<String, String> fields) {
        ApiError body = new ApiError(Instant.now(), status.value(), status.getReasonPhrase(), message, fields);
        return ResponseEntity.status(status).body(body);
    }
}

package in.tjm;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

record ApiError(int status,String code,String message){}

final class ApiErrorWriter {
  static void write(HttpServletResponse response,int status,String code,String message) throws IOException {
    response.setStatus(status);
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response.getWriter().write("{\"status\":"+status+",\"code\":\""+escape(code)+"\",\"message\":\""+escape(message)+"\"}");
  }
  private static String escape(String value){ return value.replace("\\","\\\\").replace("\"","\\\"").replace("\r","\\r").replace("\n","\\n"); }
  private ApiErrorWriter(){}
}

@RestControllerAdvice
class ApiExceptionHandler {
  private static final Logger log=LoggerFactory.getLogger(ApiExceptionHandler.class);

  @ExceptionHandler(ResponseStatusException.class)
  ResponseEntity<ApiError> status(ResponseStatusException e){
    HttpStatusCode status=e.getStatusCode();
    return response(status,statusCode(status),e.getReason()==null?"The request could not be completed.":e.getReason());
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ApiError> validation(MethodArgumentNotValidException e){
    String message=e.getBindingResult().getFieldErrors().stream().findFirst().map(error->error.getDefaultMessage()).orElse("Check the submitted fields.");
    return response(HttpStatus.BAD_REQUEST,"VALIDATION_ERROR",message);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ApiError> invalidBody(HttpMessageNotReadableException e){
    return response(HttpStatus.BAD_REQUEST,"INVALID_REQUEST_BODY","The request body is missing or contains invalid JSON.");
  }

  @ExceptionHandler(DuplicateKeyException.class)
  ResponseEntity<ApiError> duplicate(DuplicateKeyException e){
    return response(HttpStatus.CONFLICT,"ALREADY_EXISTS","A record with these details already exists.");
  }

  @ExceptionHandler(AccessDeniedException.class)
  ResponseEntity<ApiError> denied(AccessDeniedException e){
    return response(HttpStatus.FORBIDDEN,"FORBIDDEN","You do not have permission to perform this action.");
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ResponseEntity<ApiError> badArgument(IllegalArgumentException e){
    return response(HttpStatus.BAD_REQUEST,"INVALID_ARGUMENT",e.getMessage()==null?"Check the submitted values.":e.getMessage());
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ApiError> unexpected(Exception e){
    log.error("Unhandled API error",e);
    return response(HttpStatus.INTERNAL_SERVER_ERROR,"INTERNAL_ERROR","We couldn't complete that request. Please try again later.");
  }

  private ResponseEntity<ApiError> response(HttpStatusCode status,String code,String message){
    return ResponseEntity.status(status).body(new ApiError(status.value(),code,message));
  }
  private String statusCode(HttpStatusCode status){
    HttpStatus resolved=HttpStatus.resolve(status.value());
    return resolved==null?"HTTP_ERROR":resolved.name();
  }
}

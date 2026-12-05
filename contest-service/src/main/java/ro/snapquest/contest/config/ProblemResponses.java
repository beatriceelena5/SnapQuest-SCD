package ro.snapquest.contest.config;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import ro.snapquest.contest.generated.dto.ProblemResponse;
import tools.jackson.databind.ObjectMapper;

@Component
public class ProblemResponses {
    private final ObjectMapper objectMapper;

    public ProblemResponses(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public static ProblemResponse body(HttpStatus status, String detail) {
        return new ProblemResponse().type(URI.create("about:blank"))
                .title(status.getReasonPhrase()).status(status.value()).detail(detail);
    }

    public void write(HttpServletResponse response, HttpStatus status, String detail) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setHeader("Cache-Control", "no-store");
        objectMapper.writeValue(response.getOutputStream(), body(status, detail));
    }
}

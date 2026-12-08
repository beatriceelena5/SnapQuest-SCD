package ro.snapquest.contest.config;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.TransformedResource;

@Configuration
public class OpenApiResourceConfiguration implements WebMvcConfigurer {
    private final String issuer;

    public OpenApiResourceConfiguration(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer) {
        this.issuer = issuer;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/openapi/**").addResourceLocations("classpath:/static/openapi/")
                .setCachePeriod(0).resourceChain(false).addTransformer((request, resource, chain) -> {
                    Resource original = chain.transform(request, resource);
                    if (!"contest-api.yaml".equals(original.getFilename())) {
                        return original;
                    }
                    try (InputStream input = original.getInputStream()) {
                        String yaml = new String(input.readAllBytes(), StandardCharsets.UTF_8)
                                .replace("https://keycloak.invalid/realms/snapquest", issuer);
                        return new TransformedResource(original, yaml.getBytes(StandardCharsets.UTF_8));
                    }
                });
    }
}

package cn.mockround.common;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class ApiDocumentation {
    @Bean
    OpenAPI definition() {
        return new OpenAPI().info(new Info().title("MockRound 模拟面试接口").version("0.1.0")
                        .description("在登录接口获取 token 后，可在授权设置中填写该值。"))
                .components(new Components().addSecuritySchemes("Bearer",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("Bearer"));
    }

    @Bean
    OpenApiCustomizer publicEndpoints() {
        return api -> List.of("/api/auth/login", "/api/auth/register", "/api/health", "/api/catalog")
                .forEach(path -> {
                    var endpoints = api.getPaths().get(path);
                    if (endpoints != null) endpoints.readOperations().forEach(op -> op.setSecurity(List.of()));
                });
    }
}

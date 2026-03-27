package com.example.demo.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.LocalDate;

@RestController
@RequestMapping("/register")
public class RegistrationController {

    private final WebClient authWebClient;
    private final WebClient userWebClient;

    public RegistrationController(WebClient.Builder webClientBuilder) {
        this.authWebClient = webClientBuilder.baseUrl("http://auth-service:8081").build();
        this.userWebClient = webClientBuilder.baseUrl("http://user-service:8082").build();
    }

    @PostMapping
    public Mono<ResponseEntity<String>> register(@RequestBody GatewayRegisterDto request) {
        return authWebClient.post()
                .uri("/auth/register") // Идем в твой Auth Service
                .bodyValue(request)
                .retrieve()
                .bodyToMono(AuthResponse.class)
                .flatMap(authResponse -> {
                    UserProfileDto profileDto = new UserProfileDto(
                            authResponse.userId(), request.name(), request.surname(), request.email(), request.birthday()
                    );

                    return userWebClient.post()
                            .uri("/users")
                            .bodyValue(profileDto)
                            .retrieve()
                            .bodyToMono(Void.class)
                            .thenReturn(ResponseEntity.status(HttpStatus.CREATED).body("Пользователь успешно зарегистрирован!"))

                            .onErrorResume(error -> rollbackAuth(authResponse.userId())
                                    .then(Mono.just(ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                                            .body("Ошибка при сохранении профиля. Данные в Keycloak откатаны."))));
                })
                .onErrorResume(error -> Mono.just(ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body("Ошибка регистрации в Auth Service: " + error.getMessage())));
    }

    private Mono<Void> rollbackAuth(String userId) {
        return authWebClient.delete()
                .uri("/auth/" + userId)
                .retrieve()
                .bodyToMono(Void.class)
                .doOnError(e -> System.err.println("CRITICAL: Failed to rollback auth for user " + userId))
                .onErrorResume(e -> Mono.empty());
    }
}

record GatewayRegisterDto(String username, String email, String password, String name, String surname, LocalDate birthday) {}
record AuthResponse(String userId) {}
record UserProfileDto(String userId, String name, String surname, String email, LocalDate birthday) {}

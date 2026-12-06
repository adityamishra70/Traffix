package in.aditya.project.traffix.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
// The gateway fronts tenant APIs, so proxied traffic is not authenticated here.
// Each tenant API enforces its own auth; the gateway applies route policies only.
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception{
        http.authorizeHttpRequests( authorize -> authorize
                .anyRequest().permitAll()
        ).csrf(csrf -> csrf.disable());

        return http.build();
    }
}

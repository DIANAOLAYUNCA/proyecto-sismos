package pe.edu.cssp.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   DaoAuthenticationProvider authenticationProvider,
                                                   SessionRegistry sessionRegistry) throws Exception {
        http
                .authenticationProvider(authenticationProvider)
                .authorizeHttpRequests(autorizacion -> {
                    autorizacion.requestMatchers("/login", "/css/**", "/error").permitAll();
                    autorizacion.requestMatchers("/inicio").authenticated();

                    // Permisos por módulo según la tabla Rol_Modulo_Permiso. ADMIN siempre puede.
                    autorizacion.requestMatchers("/usuarios/nuevo").hasAnyAuthority(permiso("USUARIO", "CREAR"));
                    autorizacion.requestMatchers("/usuarios/*/editar", "/usuarios/*/estado")
                            .hasAnyAuthority(permiso("USUARIO", "ACTUALIZAR"));
                    autorizacion.requestMatchers(HttpMethod.POST, "/usuarios").hasAnyAuthority(permiso("USUARIO", "CREAR"));
                    autorizacion.requestMatchers("/usuarios/**").hasAnyAuthority(permiso("USUARIO", "LEER"));

                    autorizacion.requestMatchers(HttpMethod.POST, "/importacion/**")
                            .hasAnyAuthority(permiso("IMPORTACION", "CREAR"));
                    autorizacion.requestMatchers("/importacion/**").hasAnyAuthority(permiso("IMPORTACION", "LEER"));

                    modulo(autorizacion, "EVENTO", "/eventos");
                    modulo(autorizacion, "ESTACION", "/estaciones");
                    modulo(autorizacion, "REPORTE", "/reportes-dano");
                    modulo(autorizacion, "SEGUIMIENTO", "/seguimientos");
                    autorizacion.requestMatchers("/", "/dashboard", "/reportes")
                            .hasAnyAuthority(permiso("DASHBOARD", "LEER"));

                    // Catálogos (ubicaciones, distritos, tipos y niveles): todos consultan, solo ADMIN modifica.
                    autorizacion.requestMatchers("/*/nuevo", "/*/*/editar", "/*/*/eliminar").hasRole("ADMIN");
                    autorizacion.requestMatchers(HttpMethod.POST, "/**").hasRole("ADMIN");
                    autorizacion.anyRequest().authenticated();
                })
                .sessionManagement(sesion -> sesion
                        .maximumSessions(-1)
                        .sessionRegistry(sessionRegistry)
                        .expiredUrl("/login?expirada"))
                .formLogin(login -> login
                        .loginPage("/login")
                        .defaultSuccessUrl("/inicio", true)
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .permitAll());
        return http.build();
    }

    private static String[] permiso(String modulo, String accion) {
        return new String[] {"ROLE_ADMIN", modulo + "_" + accion};
    }

    /** Alta, edición, baja y consulta de un módulo, cada una con su permiso. */
    private static void modulo(AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry reglas,
                               String modulo, String ruta) {
        reglas.requestMatchers(ruta + "/nuevo").hasAnyAuthority(permiso(modulo, "CREAR"));
        reglas.requestMatchers(ruta + "/*/editar", ruta + "/*/reactivar").hasAnyAuthority(permiso(modulo, "ACTUALIZAR"));
        reglas.requestMatchers(ruta + "/*/eliminar").hasAnyAuthority(permiso(modulo, "ELIMINAR"));
        reglas.requestMatchers(HttpMethod.POST, ruta).hasAnyAuthority(permiso(modulo, "CREAR"));
        reglas.requestMatchers(HttpMethod.GET, ruta, ruta + "/**").hasAnyAuthority(permiso(modulo, "LEER"));
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public DaoAuthenticationProvider authenticationProvider(UsuarioDetailsService usuarioDetailsService,
                                                            PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(usuarioDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }
}
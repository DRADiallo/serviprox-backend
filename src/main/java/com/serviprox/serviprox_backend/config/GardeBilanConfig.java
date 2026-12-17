package com.serviprox.serviprox_backend.config;

import com.serviprox.serviprox_backend.service.PrealableBilanService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Branche le garde-fou « une mission avant le bilan » (GardeBilan) sur les chemins des commandes. */
@Configuration
@RequiredArgsConstructor
public class GardeBilanConfig implements WebMvcConfigurer {

    private final PrealableBilanService prealableBilanService;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new GardeBilan(prealableBilanService))
                .addPathPatterns(
                        "/api/commande/*/avancer",
                        "/api/commande/*/fixer-prix",
                        "/api/commande/*/statut");
    }
}
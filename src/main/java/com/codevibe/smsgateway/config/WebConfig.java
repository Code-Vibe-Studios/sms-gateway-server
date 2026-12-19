package com.codevibe.smsgateway.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    /** The admin page is static; it asks for the admin token and calls /v1/admin/*. */
    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/admin").setViewName("redirect:/admin/index.html");
        registry.addViewController("/admin/").setViewName("redirect:/admin/index.html");
    }
}

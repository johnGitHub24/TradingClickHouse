package com.trading.clickhouse.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 【職責】同埠 Demo 靜態目錄 URL → index.html。
 * 【禁止】自訂 ResourceHandlers 覆蓋 /blueprint/**／/manual/**（會蓋掉 classpath:/static/）。
 */
@Configuration
public class DemoStaticConfig implements WebMvcConfigurer {

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addRedirectViewController("/blueprint", "/blueprint/index.html");
        registry.addRedirectViewController("/blueprint/", "/blueprint/index.html");
        registry.addRedirectViewController("/manual", "/manual/%E6%93%8D%E4%BD%9C%E6%89%8B%E5%86%8A.html");
        registry.addRedirectViewController("/manual/", "/manual/%E6%93%8D%E4%BD%9C%E6%89%8B%E5%86%8A.html");
    }
}

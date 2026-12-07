package com.opc.server.config;

import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Uses Tomcat's NIO2 connector instead of the legacy NIO connector.
 *
 * <p>On some Windows/JDK installations the NIO selector bootstrap fails with
 * {@code Unable to establish loopback connection}. NIO2 uses the asynchronous
 * channel implementation and avoids that startup path while preserving the same
 * Servlet stack and blocking application code.
 */
@Configuration
public class TomcatProtocolConfig {

    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> tomcatNio2ProtocolCustomizer() {
        return factory -> factory.setProtocol(
                "org.apache.coyote.http11.Http11Nio2Protocol");
    }
}
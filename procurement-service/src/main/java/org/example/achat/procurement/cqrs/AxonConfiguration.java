package org.example.achat.procurement.cqrs;

import org.axonframework.config.ConfigurerModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Axon wiring for the procurement CQRS model.
 *
 * <p>Subscribing event processors are used on purpose: the invoice query model lives in the
 * same MySQL database as the command side, so projecting synchronously gives read-your-writes
 * consistency and preserves the existing REST contract (the POST response and an immediate
 * GET both see the new state). With Axon Server enabled in Docker, subscribing processors
 * are still invoked in the publishing thread, so the behaviour is identical.</p>
 */
@Configuration
public class AxonConfiguration {

    @Bean
    public ConfigurerModule subscribingEventProcessors() {
        return configurer -> configurer.eventProcessing()
                .usingSubscribingEventProcessors();
    }
}

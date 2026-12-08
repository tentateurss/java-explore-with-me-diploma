package ru.practicum.main.config;

import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ru.practicum.stats.client.CollectorClient;
import ru.practicum.main.client.RequestEventClient;
import ru.practicum.main.client.RequestUserClient;

@Configuration
@EnableFeignClients(clients = {RequestUserClient.class, RequestEventClient.class})
public class RequestFeignConfiguration {

    @Bean
    public CollectorClient collectorClient() {
        return new CollectorClient();
    }
}
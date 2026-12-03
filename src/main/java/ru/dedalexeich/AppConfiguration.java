package ru.dedalexeich;

import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Scope;
import ru.dedalexeich.net.ApiHttpClient;
import ru.dedalexeich.net.IHttpGetter;
import ru.dedalexeich.polling.PollingService;
import ru.dedalexeich.polling.PollingSettings;
import ru.dedalexeich.source.IDataSource;
import ru.dedalexeich.storage.IDataStorage;
import ru.dedalexeich.utils.ApiKeys;

import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PollingSettings.class)
public class AppConfiguration {
    @Bean(destroyMethod = "close")
    HttpClient httpClient() {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Bean
    IHttpGetter httpGetter(HttpClient client) {
        return new ApiHttpClient(client);
    }

    @Bean
    @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
    ScheduledExecutorService pollingExecutor(PollingSettings settings) {
        ScheduledThreadPoolExecutor pool = new ScheduledThreadPoolExecutor(settings.n(),
                Thread.ofPlatform().name("poll-", 0).factory());
        pool.setRemoveOnCancelPolicy(true);
        pool.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        return pool;
    }

    @Bean
    ApiKeys apiKeys() throws IOException {
        return new ApiKeys(Path.of(".env"));
    }

    @Bean
    PollingService pollingService(Map<String, IDataSource> sources, Map<String, IDataStorage> storages) {
        return new PollingService(sources, storages);
    }
}

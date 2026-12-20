package ma.fiq.common;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Locale;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.client.ServiceClients;
import ma.fiq.common.error.ErrorWriter;
import ma.fiq.common.error.GlobalExceptionHandler;
import ma.fiq.common.events.Inbox;
import ma.fiq.common.events.Outbox;
import ma.fiq.common.security.InternalTokens;
import ma.fiq.common.security.ServiceSecurity;
import ma.fiq.common.web.Correlation;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.i18n.AcceptHeaderLocaleResolver;
import tools.jackson.databind.json.JsonMapper;

@AutoConfiguration(
    beforeName = {"org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration"},
    afterName = {"org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration", "org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration",
        "org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration", "org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration",
        "org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration"})
@Import({ServiceSecurity.class, GlobalExceptionHandler.class})
public class FiqCommon {
    public static final List<Locale> LOCALES = List.of(Locale.ENGLISH, Locale.FRENCH, Locale.forLanguageTag("ar"), Locale.forLanguageTag("ary"));

    /** Standard Arabic and Moroccan Darija: both are written from right to left and share their dates. */
    public static boolean arabic(Locale locale) {
        return locale.getLanguage().equals("ar") || locale.getLanguage().equals("ary");
    }

    @Bean
    LocaleResolver localeResolver() {
        var resolver = new AcceptHeaderLocaleResolver();
        resolver.setSupportedLocales(LOCALES);
        resolver.setDefaultLocale(Locale.ENGLISH);
        return resolver;
    }

    @Bean
    MessageSource messageSource() {
        var source = new ResourceBundleMessageSource();
        source.setBasenames("i18n/errors", "i18n/messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    @Bean
    ErrorWriter errorWriter(MessageSource messageSource, JsonMapper json) {
        return new ErrorWriter(messageSource, json);
    }

    @Bean
    FilterRegistrationBean<Correlation> correlationFilter() {
        var bean = new FilterRegistrationBean<>(new Correlation());
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return bean;
    }

    @Bean
    InternalTokens internalTokens(@Value("${fiq.internal-secret}") String secret) {
        return new InternalTokens(secret);
    }

    @Bean
    CircuitBreakerRegistry circuitBreakerRegistry(MeterRegistry metrics) {
        var registry = CircuitBreakerRegistry.ofDefaults();
        TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(registry).bindTo(metrics);
        return registry;
    }

    @Bean
    ServiceClients serviceClients(RestClient.Builder builder, InternalTokens tokens, CircuitBreakerRegistry breakers, @Value("${spring.application.name}") String name) {
        return new ServiceClients(builder, tokens, breakers, name);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    @ConditionalOnClass({RabbitTemplate.class, JdbcClient.class})
    @ConditionalOnBean({RabbitTemplate.class, JdbcClient.class})
    static class EventsConfig {
        @Bean
        Outbox outbox(JdbcClient jdbc, RabbitTemplate rabbit, JsonMapper json, @Value("${spring.application.name}") String name) {
            return new Outbox(jdbc, rabbit, json, name);
        }

        @Bean
        Inbox inbox(JdbcClient jdbc, TransactionTemplate tx, JsonMapper json) {
            return new Inbox(jdbc, tx, json);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(StringRedisTemplate.class)
    @ConditionalOnBean(StringRedisTemplate.class)
    static class CacheConfig {
        @Bean
        JsonCache jsonCache(StringRedisTemplate redis, JsonMapper json, MeterRegistry metrics, @Value("${spring.application.name}") String name) {
            return new JsonCache(redis, json, metrics, name);
        }
    }
}

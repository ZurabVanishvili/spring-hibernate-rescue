package io.github.zurabvanishvili.rescue.support;

import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import javax.sql.DataSource;

/**
 * Wraps the application's DataSource with datasource-proxy so tests can count the SQL a request really executes.
 */
@TestConfiguration(proxyBeanMethods = false)
public class SqlCaptureConfig {

    private static final SqlCapture CAPTURE = new SqlCapture();

    @Bean
    SqlCapture sqlCapture() {
        return CAPTURE;
    }

    @Bean
    static BeanPostProcessor sqlCaptureDataSourceWrapper() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof DataSource dataSource && !(bean instanceof net.ttddyy.dsproxy.support.ProxyDataSource)) {
                    return ProxyDataSourceBuilder.create(dataSource).name("capture").listener(CAPTURE).build();
                }
                return bean;
            }
        };
    }
}

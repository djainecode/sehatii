package com.sehatii.shared.internal;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Asynchronous event listeners (S7-04 A; module map 1.2, section 4): a listener marked {@code @Async}, as
 * {@code @ApplicationModuleListener} is, runs on Spring Boot's application task executor, after the publishing
 * transaction commits, so the request that published the event doesn't wait for it (for example, NT-14's email
 * after a registration). Declared here so it never depends on another library turning it on.
 */
@Configuration(proxyBeanMethods = false)
@EnableAsync
class AsyncConfiguration {
}

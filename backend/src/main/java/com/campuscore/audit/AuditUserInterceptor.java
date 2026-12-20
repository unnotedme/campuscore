package com.campuscore.audit;

import com.campuscore.common.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * AUD-LOG-02: connections are tagged with the signed-in user when they are taken from the pool. When a request
 * runs inside a transaction that was opened before sign-in was known (an outer transaction, as in the API tests),
 * tag that transaction's connection again once the user is known.
 */
@Configuration
public class AuditUserInterceptor implements HandlerInterceptor, WebMvcConfigurer {
    private final CurrentUser currentUser;
    private final JdbcClient jdbc;

    public AuditUserInterceptor(CurrentUser currentUser, JdbcClient jdbc) {
        this.currentUser = currentUser;
        this.jdbc = jdbc;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            Long user = currentUser.idOrNull();
            jdbc.sql("SELECT set_config('campuscore.user_id', ?, false)").param(user == null ? "" : user.toString())
                    .query(String.class).single();
        }
        return true;
    }
}

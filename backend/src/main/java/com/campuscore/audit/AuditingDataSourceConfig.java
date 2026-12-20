package com.campuscore.audit;

import com.campuscore.common.CurrentUser;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * AUD-LOG-02: every connection handed to the application carries the signed-in user's id in the
 * session setting campuscore.user_id, which the audit_row() trigger records as changed_by.
 */
@Configuration
public class AuditingDataSourceConfig {

    @Bean
    static BeanPostProcessor auditingDataSourcePostProcessor(ObjectProvider<CurrentUser> currentUser) {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                if (bean instanceof DataSource ds && !(bean instanceof AuditingDataSource) && name.equals("dataSource")) {
                    return new AuditingDataSource(ds, currentUser);
                }
                return bean;
            }
        };
    }

    static final class AuditingDataSource extends DelegatingDataSource {
        private final ObjectProvider<CurrentUser> currentUser;

        AuditingDataSource(DataSource target, ObjectProvider<CurrentUser> currentUser) {
            super(target);
            this.currentUser = currentUser;
        }

        @Override
        public Connection getConnection() throws SQLException {
            return tag(super.getConnection());
        }

        @Override
        public Connection getConnection(String username, String password) throws SQLException {
            return tag(super.getConnection(username, password));
        }

        private Connection tag(Connection c) throws SQLException {
            Long user = null;
            try { user = currentUser.getObject().idOrNull(); } catch (RuntimeException ignored) { /* startup, no context */ }
            try (PreparedStatement ps = c.prepareStatement("SELECT set_config('campuscore.user_id', ?, false)")) {
                ps.setString(1, user == null ? "" : user.toString());
                ps.execute();
            }
            return c;
        }
    }
}

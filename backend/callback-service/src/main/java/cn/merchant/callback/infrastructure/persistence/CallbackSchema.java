package cn.merchant.callback.infrastructure.persistence;

import cn.merchant.callback.infrastructure.persistence.mapper.PilotMapper;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component("callbackSchema")
@Profile({"production","local"})
@DependsOnDatabaseInitialization
class CallbackSchema implements InitializingBean {
    private final PilotMapper mapper;

    CallbackSchema(PilotMapper mapper) { this.mapper = mapper; }

    @Override public void afterPropertiesSet() { mapper.verifySchema(); }
}

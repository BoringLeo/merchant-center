package cn.merchant.callback.infrastructure.persistence;

import cn.merchant.callback.domain.gateway.PilotDatabase;
import cn.merchant.callback.infrastructure.persistence.mapper.PilotMapper;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.stereotype.Repository;

@Repository
public class MySqlPilotDatabase implements PilotDatabase {
    private final DataSource source;
    private final PilotMapper mapper;

    public MySqlPilotDatabase(DataSource source, PilotMapper mapper) {
        this.source = source;
        this.mapper = mapper;
    }

    @Override public String mysqlCatalog(boolean requireAutoCommit) {
        // 基线采集必须检查事务实际使用的连接。群码命令则需要每次写入都独立提交。
        var connection = DataSourceUtils.getConnection(source);
        try {
            if (!"MySQL".equals(connection.getMetaData().getDatabaseProductName())) return null;
            if (requireAutoCommit && !connection.getAutoCommit()) return null;
            return connection.getCatalog();
        } catch (SQLException failure) {
            throw new IllegalStateException("无法核对试点数据库", failure);
        } finally {
            DataSourceUtils.releaseConnection(connection, source);
        }
    }

    @Override public boolean containsDemoData() {
        return mapper.demoPromoters() > 0 || mapper.demoChannels() > 0;
    }
}

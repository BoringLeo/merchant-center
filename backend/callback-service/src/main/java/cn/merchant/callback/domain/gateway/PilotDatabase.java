package cn.merchant.callback.domain.gateway;

public interface PilotDatabase {
    String mysqlCatalog(boolean requireAutoCommit);
    boolean containsDemoData();
}

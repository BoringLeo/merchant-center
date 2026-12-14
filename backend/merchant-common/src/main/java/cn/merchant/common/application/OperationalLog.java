package cn.merchant.common.application;

public interface OperationalLog {
    void append(String service, String event, String level, String trace, String entity, String detail);
}

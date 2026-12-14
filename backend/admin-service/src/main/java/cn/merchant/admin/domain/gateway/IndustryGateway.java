package cn.merchant.admin.domain.gateway;

import cn.merchant.admin.domain.Industry;
import java.util.List;
import java.util.Optional;

public interface IndustryGateway {
    boolean supportsDeletion();
    List<Industry> visible();
    Optional<Industry> find(String code);
    Optional<Industry> lock(String code);
    List<Industry> lockVisible();
    void create(String code, Industry.Settings settings);
    void rename(String code, String replacement);
    void updateMetadata(String code, String name, boolean enabled);
    boolean update(String code, Industry.Settings settings, int version);
    void setDefaults(String code, Industry.WelcomeDefaults defaults, int version);
    void project(String code, String pitch, List<String> people);
    void markDeleted(String code);
    void bumpVersion(String code);
}

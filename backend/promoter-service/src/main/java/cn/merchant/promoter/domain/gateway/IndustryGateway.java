package cn.merchant.promoter.domain.gateway;

import cn.merchant.promoter.domain.Industry;
import cn.merchant.promoter.domain.Welcome;
import java.util.List;
import java.util.Optional;

public interface IndustryGateway {
    List<Industry> list();
    Optional<Industry> find(String code);
    Optional<Industry> lock(String code);
    void advance(String code);
    Optional<Welcome.Rule> staffOverride(String code, String staff);
    Optional<Welcome.Rule> staffDefault(String staff);
}

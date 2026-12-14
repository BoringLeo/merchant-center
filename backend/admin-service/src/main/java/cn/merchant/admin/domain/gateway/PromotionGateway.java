package cn.merchant.admin.domain.gateway;

import cn.merchant.admin.domain.Promotion;
import java.util.List;
import java.util.Optional;

public interface PromotionGateway {
    boolean installed();
    List<String> staff(String code);
    List<Promotion> list();
    Optional<Promotion> find(long id);
    Long lockDefault(String code);
    long create(String code, String pitch, List<String> people, boolean first);
    void update(long id, String pitch, List<String> people);
    void changeDefault(String code, long id);
    boolean hasAlternatives(String code, long id);
    void markDeleted(long id);
}

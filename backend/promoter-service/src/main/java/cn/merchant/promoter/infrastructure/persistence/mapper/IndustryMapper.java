package cn.merchant.promoter.infrastructure.persistence.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface IndustryMapper {
    record IndustryRow(String code, String name, String pitch, int version, int enabled, String deletedCode,
                       String staffIds, String groupId, String welcomeText, String image, Long promotionId) {}
    record RuleRow(String staffId, Integer enabled, String partsJson) {}

    int promotionTableCount();
    List<IndustryRow> list(@Param("promotions") boolean promotions);
    IndustryRow find(@Param("code") String code, @Param("promotions") boolean promotions);
    record ContextRow(long promoterNo, int enabled, Long industryNo, Integer version, Integer available,
                      Long promotionId, String previousKey, String staffId) {}
    List<ContextRow> context(@Param("id") String id, @Param("code") String code, @Param("request") String request);
    List<RuleRow> activeStaff(@Param("code") String code, @Param("staff") List<String> staff);
}

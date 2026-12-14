package cn.merchant.promoter.infrastructure.persistence.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface IndustryMapper {
    record IndustryRow(String code, String name, String pitch, int version, int enabled, String deletedCode,
                       String staffIds, String groupId, long sequence, String welcomeText, String image, Long promotionId) {}
    record RuleRow(int enabled, String partsJson) {}

    int promotionTableCount();
    List<IndustryRow> list(@Param("promotions") boolean promotions);
    IndustryRow find(@Param("code") String code, @Param("promotions") boolean promotions);
    String lock(@Param("code") String code);
    void advance(@Param("code") String code);
    RuleRow staffOverride(@Param("code") String code, @Param("staff") byte[] staff);
    RuleRow staffDefault(@Param("staff") byte[] staff);
}
